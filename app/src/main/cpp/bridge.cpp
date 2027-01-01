#include <jni.h>
#include "vulkan_buffer_evidence.h"
#include <llama.h>
#include <mutex>
#include <chrono>
#include <cstdint>
#include <cstdio>
#include <cstring>
#include <cstdlib>
#include <exception>
#ifdef __ANDROID__
#include <android/log.h>
#endif

namespace {
void fail(JNIEnv *env, const char *message);

// Capture bounded loader diagnostics on the calling thread; never capture prompts.
struct LoadDiagnostics {
    char details[1024] = {};
    size_t length = 0;
    std::uint64_t vulkan_weight_bytes = 0;
    void add(const char *text) noexcept {
        if (!text) return;
        for (const unsigned char *p = reinterpret_cast<const unsigned char *>(text);
             *p && length + 1 < sizeof(details); ++p) {
            details[length++] = (*p >= 32 && *p <= 126) || *p == '\n' ? static_cast<char>(*p) : ' ';
        }
        details[length] = '\0';
    }
    void report(JNIEnv *env, const char *summary) const {
        char message[1200];
        std::snprintf(message, sizeof(message), "%s%s%s", summary, length ? ": " : "", details);
        fail(env, message);
    }
};
thread_local LoadDiagnostics *active_diagnostics = nullptr;
class CaptureLoadErrors {
    LoadDiagnostics *previous;
public:
    explicit CaptureLoadErrors(LoadDiagnostics &diagnostics) : previous(active_diagnostics) {
        active_diagnostics = &diagnostics;
    }
    ~CaptureLoadErrors() { active_diagnostics = previous; }
};
void native_log(enum ggml_log_level level, const char *text, void *) {
    if (!text) return;
    // b8185 emits one model-buffer size line per allocated backend buffer.
    // Count only positive Vulkan device buffers, not Vulkan_Host staging RAM.
    // Do not collect arbitrary info logs or generation/prompt text.
    if (level == GGML_LOG_LEVEL_INFO && active_diagnostics) {
        const auto bytes = vulkan_weight_buffer_bytes(text);
        constexpr std::uint64_t max_bytes = 1ULL << 40;
        if (bytes && active_diagnostics->vulkan_weight_bytes <= max_bytes - bytes)
            active_diagnostics->vulkan_weight_bytes += bytes;
        return;
    }
    if (level != GGML_LOG_LEVEL_ERROR) return;
    if (active_diagnostics) active_diagnostics->add(text);
#ifdef __ANDROID__
    __android_log_write(ANDROID_LOG_ERROR, "LocalAI", text);
#else
    std::fputs(text, stderr);
#endif
}
}

static std::once_flag backend_once;
static jlong open_model(JNIEnv *env, jstring path, jint gpu_layers, jlongArray allocation = nullptr) {
    if (!path) {
        fail(env, "Model path missing");
        return 0;
    }
    LoadDiagnostics diagnostics;
    CaptureLoadErrors capture(diagnostics);
    try {
        std::call_once(backend_once, [] {
            llama_log_set(native_log, nullptr);
            llama_backend_init();
        });
    } catch (const std::exception &error) {
        diagnostics.add(error.what());
        diagnostics.report(env, "Cannot initialize native engine");
        return 0;
    } catch (...) {
        diagnostics.report(env, "Cannot initialize native engine");
        return 0;
    }
    // Only consider GPU offload after the backend is initialized. The
    // bundled build currently supports Vulkan as its sole GPU backend.
    if (gpu_layers > 0) {
        try {
            if (!llama_supports_gpu_offload()) {
                diagnostics.report(env, "GPU offload unavailable");
                return 0;
            }
        } catch (const std::exception &error) {
            diagnostics.add(error.what());
            diagnostics.report(env, "Cannot query GPU backend");
            return 0;
        } catch (...) {
            diagnostics.report(env, "Cannot query GPU backend");
            return 0;
        }
    }
    const char *name = env->GetStringUTFChars(path, nullptr);
    if (!name) return 0;
    auto params = llama_model_default_params();
    params.use_mmap = true;
    params.use_mlock = false;
    params.n_gpu_layers = gpu_layers;
    // Explicitly exclude GPU devices in CPU mode, even in Vulkan-enabled builds.
    if (gpu_layers == 0) {
        params.split_mode = LLAMA_SPLIT_MODE_NONE;
        params.main_gpu = -1;
    }
    llama_model *model = nullptr;
    try {
        model = llama_model_load_from_file(name, params);
    } catch (const std::exception &error) {
        diagnostics.add(error.what());
    } catch (...) {
        diagnostics.add("Unexpected C++ loader exception");
    }
    env->ReleaseStringUTFChars(path, name);
    if (model && gpu_layers > 0 && !diagnostics.vulkan_weight_bytes) {
        llama_model_free(model);
        diagnostics.report(env, "Vulkan model-buffer allocation was not confirmed; CPU fallback required");
        return 0;
    }
    if (!model) diagnostics.report(env, "Cannot load GGUF with llama.cpp b8185");
    if (model && allocation) {
        const jlong bytes = static_cast<jlong>(diagnostics.vulkan_weight_bytes);
        env->SetLongArrayRegion(allocation, 0, 1, &bytes);
        if (env->ExceptionCheck()) { llama_model_free(model); return 0; }
    }
    return reinterpret_cast<jlong>(model);
}
extern "C" JNIEXPORT jlong JNICALL
Java_com_localai_workspace_NativeModel_open(JNIEnv *env, jobject, jstring path) {
    return open_model(env, path, 0);
}
extern "C" JNIEXPORT jlong JNICALL
Java_com_localai_workspace_NativeModel_openAccelerated(JNIEnv *env, jobject, jstring path, jint layers) {
    if (layers < 1 || layers > 1024) {
        fail(env, "Invalid GPU layer count (expected 1-1024)");
        return 0;
    }
    return open_model(env, path, layers);
}
extern "C" JNIEXPORT jlong JNICALL
Java_com_localai_workspace_NativeModel_openAcceleratedMeasured(JNIEnv *env, jobject, jstring path, jint layers, jlongArray allocation) {
    if (layers < 1 || layers > 1024) {
        fail(env, "Invalid GPU layer count (expected 1-1024)");
        return 0;
    }
    if (!allocation || env->GetArrayLength(allocation) != 1) {
        fail(env, "Invalid GPU allocation metrics buffer");
        return 0;
    }
    const jlong zero = 0;
    env->SetLongArrayRegion(allocation, 0, 1, &zero);
    if (env->ExceptionCheck()) return 0;
    return open_model(env, path, layers, allocation);
}
extern "C" JNIEXPORT void JNICALL
Java_com_localai_workspace_NativeModel_release(JNIEnv *, jobject, jlong handle) {
    if (handle) llama_model_free(reinterpret_cast<llama_model *>(handle));
}

// Use full-layer FP16 KV geometry with a 2x allowance for known model families.
 // Unknown or ambiguous architecture returns zero so the Kotlin planner uses its conservative fallback.
extern "C" JNIEXPORT jlongArray JNICALL
Java_com_localai_workspace_NativeModel_modelMemoryShape(JNIEnv *env, jobject, jlong handle) {
    if (!handle) return nullptr;
    auto *model = reinterpret_cast<llama_model *>(handle);
    jlong result[2] = {llama_model_n_ctx_train(model), 0};
    char arch[64] = {};
    const int n = llama_model_meta_val_str(model, "general.architecture", arch, sizeof(arch));
    if (n > 0 && n < static_cast<int>(sizeof(arch)) &&
        (std::strcmp(arch, "llama") == 0 || std::strcmp(arch, "qwen2") == 0 ||
         std::strcmp(arch, "qwen3") == 0 || std::strcmp(arch, "qwen35") == 0 || std::strcmp(arch, "qwen3next") == 0)) {
        auto meta = [&](const char *suffix) -> long {
            char key[128] = {}, value[64] = {};
            std::snprintf(key, sizeof(key), "%s.%s", arch, suffix);
            const int len = llama_model_meta_val_str(model, key, value, sizeof(value));
            if (len <= 0 || len >= static_cast<int>(sizeof(value))) return 0;
            char *end = nullptr;
            const long v = std::strtol(value, &end, 10);
            return end && *end == '\0' && v > 0 && v <= 65536 ? v : 0;
        };
        const long layers = llama_model_n_layer(model);
        const long heads = llama_model_n_head(model);
        const long embedding = llama_model_n_embd(model);
        long kv = meta("attention.head_count_kv");
        if (!kv) kv = llama_model_n_head_kv(model);
        long key = meta("attention.key_length"), value = meta("attention.value_length");
        const bool hybrid = llama_model_is_hybrid(model) || llama_model_is_recurrent(model);
        if (!hybrid && heads > 0 && embedding > 0 && embedding % heads == 0) {
            if (!key) key = embedding / heads;
            if (!value) value = embedding / heads;
        }
        if (layers > 0 && layers <= 1024 && kv > 0 && kv <= 256 && key > 0 && key <= 4096 && value > 0 && value <= 4096) {
            const jlong estimate = static_cast<jlong>(layers) * kv * (key + value) * 4;
            result[1] = estimate < 32768 ? 32768 : estimate;
        }
    }
    jlongArray output = env->NewLongArray(2);
    if (output) env->SetLongArrayRegion(output, 0, 2, result);
    return output;
}

extern "C" JNIEXPORT jlong JNICALL
Java_com_localai_workspace_NativeModel_createContext(JNIEnv *env, jobject, jlong handle, jint tokens, jint threads) {
    if (!handle || tokens < 256 || tokens > 32768 || threads < 1 || threads > 8) return 0;
    auto params = llama_context_default_params();
    params.n_ctx = static_cast<uint32_t>(tokens);
    params.n_batch = static_cast<uint32_t>(tokens < 128 ? tokens : 128);
    // Smaller physical microbatches reduce peak temporary compute buffers on mobile.
    // Keep the logical batch unchanged so prompt processing remains compatible.
    const uint32_t microbatch_cap = tokens <= 2048 ? 32u : 64u;
    params.n_ubatch = params.n_batch < microbatch_cap ? params.n_batch : microbatch_cap;
    params.n_seq_max = 1;
    params.n_threads = threads;
    params.n_threads_batch = threads;
    LoadDiagnostics diagnostics;
    CaptureLoadErrors capture(diagnostics);
    llama_context *ctx = nullptr;
    try {
        ctx = llama_init_from_model(reinterpret_cast<llama_model *>(handle), params);
    } catch (const std::exception &error) {
        diagnostics.add(error.what());
    } catch (...) {
        diagnostics.add("Unexpected C++ context exception");
    }
    if (!ctx) diagnostics.report(env, "Unable to allocate inference context");
    return reinterpret_cast<jlong>(ctx);
}
// Change CPU decode and batch worker limits without reallocating model or context.
extern "C" JNIEXPORT jint JNICALL
Java_com_localai_workspace_NativeModel_setContextThreads(JNIEnv *env, jobject, jlong context, jint threads) {
    if (!context || threads < 1 || threads > 8) {
        fail(env, "Invalid inference thread limit");
        return 0;
    }
    try {
        auto *ctx = reinterpret_cast<llama_context *>(context);
        llama_set_n_threads(ctx, threads, threads);
        return llama_n_threads(ctx) == threads && llama_n_threads_batch(ctx) == threads ? threads : 0;
    } catch (const std::exception &error) {
        fail(env, error.what());
    } catch (...) {
        fail(env, "Native thread update failed");
    }
    return 0;
}

extern "C" JNIEXPORT void JNICALL
Java_com_localai_workspace_NativeModel_freeContext(JNIEnv *, jobject, jlong context) {
    if (context) llama_free(reinterpret_cast<llama_context *>(context));
}

#include <algorithm>
#include <memory>
#include <stdexcept>
#include <string>
#include <vector>

namespace {
void fail(JNIEnv *env, const char *message) {
    if (!env->ExceptionCheck()) {
        auto cls = env->FindClass("java/lang/IllegalStateException");
        if (cls) env->ThrowNew(cls, message);
    }
}

struct GenerationCancelled : std::exception {
    const char *what() const noexcept override { return "Generation cancelled"; }
};

// Called only on the Java thread owning this JNIEnv. runInterruptible interrupts
// that thread on cancellation. Poll between prompt batches and sampled tokens.
class InterruptCheck {
    JNIEnv *env;
    jobject thread;
    jmethodID interrupted;
public:
    explicit InterruptCheck(JNIEnv *e) : env(e), thread(nullptr), interrupted(nullptr) {
        auto cls = env->FindClass("java/lang/Thread");
        if (!cls) throw std::runtime_error("Cannot find worker thread");
        auto current = env->GetStaticMethodID(cls, "currentThread", "()Ljava/lang/Thread;");
        interrupted = env->GetMethodID(cls, "isInterrupted", "()Z");
        if (!current || !interrupted) throw std::runtime_error("Cannot observe worker cancellation");
        thread = env->CallStaticObjectMethod(cls, current);
        env->DeleteLocalRef(cls);
        if (!thread || env->ExceptionCheck()) throw std::runtime_error("Cannot obtain worker thread");
    }
    ~InterruptCheck() { env->DeleteLocalRef(thread); }
    void check() const {
        const bool cancelled = env->CallBooleanMethod(thread, interrupted);
        if (env->ExceptionCheck()) throw std::runtime_error("Cannot observe worker cancellation");
        if (cancelled) throw GenerationCancelled();
    }
};
}

extern "C" JNIEXPORT jbyteArray JNICALL
Java_com_localai_workspace_NativeModel_generateNative(
    JNIEnv *env, jobject, jlong modelHandle, jlong contextHandle,
    jintArray roleArray, jobjectArray bodyArray, jint maxOutput, jint contextLimit, jlongArray metrics, jobject observer) {
    try {
        if (!modelHandle || !contextHandle || !roleArray || !bodyArray ||
            maxOutput < 1 || maxOutput > 2048 || contextLimit < 256 || contextLimit > 32768)
            throw std::runtime_error("Invalid generation request");
        const auto count = env->GetArrayLength(bodyArray);
        if (count < 1 || count > 256 || env->GetArrayLength(roleArray) != count)
            throw std::runtime_error("Invalid conversation history");
        if (!metrics || (env->GetArrayLength(metrics) != 6 && env->GetArrayLength(metrics) != 7)) throw std::runtime_error("Invalid metrics buffer");
        using Clock = std::chrono::steady_clock;
        const auto started = Clock::now();
        auto micros = [](auto a, auto b) -> jlong { return std::chrono::duration_cast<std::chrono::microseconds>(b-a).count(); };
        InterruptCheck interrupt(env);
        interrupt.check();
        jmethodID partialMethod = nullptr;
        if (observer) {
            auto observerClass = env->GetObjectClass(observer);
            if (!observerClass) return nullptr;
            partialMethod = env->GetMethodID(observerClass, "onPartial", "([BI)V");
            env->DeleteLocalRef(observerClass);
            if (!partialMethod || env->ExceptionCheck()) return nullptr;
        }
        auto *model = reinterpret_cast<llama_model *>(modelHandle);
        auto *ctx = reinterpret_cast<llama_context *>(contextHandle);
        if (llama_model_has_encoder(model) || !llama_model_has_decoder(model))
            throw std::runtime_error("This model architecture is not supported for chat");
        const char *chatTemplate = llama_model_chat_template(model, nullptr);
        if (!chatTemplate)
            throw std::runtime_error("Model has no chat template; import a compatible instruct GGUF");
        // The simple template formatter is not a full Jinja interpreter.
        // Qwen3.5 text chat uses an empty thinking block for direct answers.
        char architecture[64] = {};
        llama_model_meta_val_str(model, "general.architecture", architecture, sizeof(architecture));
        const bool qwen35 = std::strcmp(architecture, "qwen35") == 0 ||
                            std::strcmp(architecture, "qwen35moe") == 0;
        const bool qwen35TextTemplate = qwen35 &&
                std::strstr(chatTemplate, "<|im_start|>") &&
                std::strstr(chatTemplate, "<|im_end|>") &&
                std::strstr(chatTemplate, "<think>");
        const char *format = qwen35TextTemplate ? "chatml" : chatTemplate;
        const auto *vocab = llama_model_get_vocab(model);
        std::vector<jint> roles(count);
        env->GetIntArrayRegion(roleArray, 0, count, roles.data());
        if (env->ExceptionCheck()) return nullptr;
        std::vector<std::string> bodies(count);
        std::vector<llama_chat_message> messages;
        messages.reserve(count);
        size_t totalBytes = 0;
        const char *names[] = {"system", "user", "assistant"};
        for (jsize i = 0; i < count; ++i) {
            if (roles[i] < 0 || roles[i] > 2) throw std::runtime_error("Invalid message role");
            auto bytes = static_cast<jbyteArray>(env->GetObjectArrayElement(bodyArray, i));
            if (!bytes) throw std::runtime_error("Missing message content");
            auto size = env->GetArrayLength(bytes);
            totalBytes += size;
            if (totalBytes > 262144) {
                env->DeleteLocalRef(bytes);
                throw std::runtime_error("Conversation exceeds local input limit");
            }
            bodies[i].resize(size);
            if (size) env->GetByteArrayRegion(bytes, 0, size, reinterpret_cast<jbyte *>(bodies[i].data()));
            env->DeleteLocalRef(bytes);
            if (env->ExceptionCheck()) return nullptr;
            if (bodies[i].find('\0') != std::string::npos)
                throw std::runtime_error("Message contains an unsupported null character");
            messages.push_back({names[roles[i]], bodies[i].c_str()});
        }
        if (roles.back() != 1) throw std::runtime_error("Last message must be from the user");
        const auto capacity = std::min<int>(contextLimit, llama_n_ctx(ctx));
        const auto promptLimit = capacity - maxOutput;
        std::vector<llama_token> tokens;
        const auto initialMessages = messages.size();
        // Drop oldest turns until the *actual tokenized template* plus output fits.
        // A leading system message (when present) is retained.
        while (true) {
            interrupt.check();
            auto needed = llama_chat_apply_template(format, messages.data(), messages.size(), true, nullptr, 0);
            if (needed <= 0 || needed > 1048576)
                throw std::runtime_error("Unsupported or oversized model chat template");
            std::vector<char> prompt(needed + 1);
            auto size = llama_chat_apply_template(format, messages.data(), messages.size(), true, prompt.data(), prompt.size());
            if (size < 0 || size > needed) throw std::runtime_error("Unable to format model chat");
            std::string formatted(prompt.data(), size);
            if (qwen35TextTemplate) formatted += "<think>\n\n</think>\n\n";
            auto tokenCount = llama_tokenize(vocab, formatted.data(), formatted.size(), nullptr, 0, true, true);
            if (tokenCount >= 0) throw std::runtime_error("Unable to tokenize conversation");
            if (-static_cast<int64_t>(tokenCount) <= promptLimit) {
                tokens.resize(-tokenCount);
                auto actual = llama_tokenize(vocab, formatted.data(), formatted.size(), tokens.data(), tokens.size(), true, true);
                if (actual <= 0 || actual > static_cast<int>(tokens.size()))
                    throw std::runtime_error("Unable to tokenize conversation");
                tokens.resize(actual);
                break;
            }
            auto first = messages.begin();
            if (std::string(first->role) == "system") ++first;
            if (first == messages.end()) throw std::runtime_error("No user message in model context");
            auto next = first + 1;
            while (next != messages.end() && std::string(next->role) != "user") ++next;
            if (next == messages.end()) throw std::runtime_error("Message is too long for this model context");
            messages.erase(first, next);
        }
        auto memory = llama_get_memory(ctx);
        if (!memory) throw std::runtime_error("Model context has no generation memory");
        llama_memory_clear(memory, true);
        auto sampler = std::unique_ptr<llama_sampler, decltype(&llama_sampler_free)>(
            llama_sampler_chain_init(llama_sampler_chain_default_params()), llama_sampler_free);
        if (!sampler) throw std::runtime_error("Cannot allocate model sampler");
        auto addSampler = [&](llama_sampler *part) {
            if (!part) throw std::runtime_error("Cannot allocate sampling stage");
            llama_sampler_chain_add(sampler.get(), part);
        };
        addSampler(llama_sampler_init_top_k(40));
        addSampler(llama_sampler_init_temp(0.7f));
        addSampler(llama_sampler_init_dist(LLAMA_DEFAULT_SEED));
        const size_t batchSize = std::min<uint32_t>(llama_n_batch(ctx), 128);
        if (!batchSize) throw std::runtime_error("Invalid model batch size");
        const auto prefillStart = Clock::now();
        for (size_t offset = 0; offset < tokens.size(); offset += batchSize) {
            interrupt.check();
            auto n = std::min(batchSize, tokens.size() - offset);
            if (llama_decode(ctx, llama_batch_get_one(tokens.data() + offset, n)) != 0)
                throw std::runtime_error("Prompt evaluation failed");
        }
        const auto prefillEnd = Clock::now();
        jlong firstToken = -1;
        jlong generated = 0;
        std::string output;
        for (int i = 0; i < maxOutput; ++i) {
            interrupt.check();
            auto token = llama_sampler_sample(sampler.get(), ctx, -1);
            if (llama_vocab_is_eog(vocab, token)) break;
            std::vector<char> piece(256);
            auto size = llama_token_to_piece(vocab, token, piece.data(), piece.size(), 0, false);
            if (size < 0 && size > -65536) {
                piece.resize(-size);
                size = llama_token_to_piece(vocab, token, piece.data(), piece.size(), 0, false);
            }
            if (size < 0 || size > static_cast<int>(piece.size()))
                throw std::runtime_error("Failed to decode output token");
            if (firstToken < 0) firstToken = micros(started, Clock::now());
            ++generated;
            output.append(piece.data(), size);
            if (output.size() > 262144) throw std::runtime_error("Model output exceeds size limit");
            // One early checkpoint and then every 32 generated tokens. Only cumulative
            // bytes from this request are supplied; no JNI reference is retained.
            if (partialMethod && (generated == 8 || generated % 32 == 0) && !output.empty()) {
                auto snapshot = env->NewByteArray(output.size());
                if (!snapshot) return nullptr;
                env->SetByteArrayRegion(snapshot, 0, output.size(), reinterpret_cast<const jbyte *>(output.data()));
                if (!env->ExceptionCheck()) env->CallVoidMethod(observer, partialMethod, snapshot, static_cast<jint>(generated));
                env->DeleteLocalRef(snapshot);
                if (env->ExceptionCheck()) return nullptr;
            }
            if (i + 1 < maxOutput && llama_decode(ctx, llama_batch_get_one(&token, 1)) != 0)
                throw std::runtime_error("Token generation failed");
        }
        interrupt.check();
        const jlong values[] = {static_cast<jlong>(tokens.size()), generated, capacity, micros(prefillStart, prefillEnd), micros(prefillEnd, Clock::now()), firstToken, static_cast<jlong>(initialMessages - messages.size())};
        env->SetLongArrayRegion(metrics, 0, env->GetArrayLength(metrics), values);
        if (env->ExceptionCheck()) return nullptr;
        auto result = env->NewByteArray(output.size());
        if (result && !output.empty())
            env->SetByteArrayRegion(result, 0, output.size(), reinterpret_cast<const jbyte *>(output.data()));
        return result;
    } catch (const GenerationCancelled &error) {
        // Interrupts are observed only between complete decode calls.
        // The next request clears model token memory before evaluating.
        if (!env->ExceptionCheck()) {
            auto cls = env->FindClass("java/lang/InterruptedException");
            if (cls) env->ThrowNew(cls, error.what());
        }
        return nullptr;
    } catch (const std::exception &error) {
        fail(env, error.what());
        return nullptr;
    } catch (...) {
        fail(env, "Native generation failed");
        return nullptr;
    }
}
