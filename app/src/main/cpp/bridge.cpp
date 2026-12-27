#include <jni.h>
#include <llama.h>
#include <mutex>
#include <cstdint>

static std::once_flag backend_once;
extern "C" JNIEXPORT jlong JNICALL
Java_com_localai_workspace_NativeModel_open(JNIEnv *env, jobject, jstring path) {
    if (!path) return 0;
    std::call_once(backend_once, [] { llama_backend_init(); });
    const char *name = env->GetStringUTFChars(path, nullptr);
    if (!name) return 0;
    auto params = llama_model_default_params();
    params.use_mmap = true;
    params.use_mlock = false;
    params.n_gpu_layers = 0;
    auto *model = llama_model_load_from_file(name, params);
    env->ReleaseStringUTFChars(path, name);
    return reinterpret_cast<jlong>(model);
}
extern "C" JNIEXPORT void JNICALL
Java_com_localai_workspace_NativeModel_release(JNIEnv *, jobject, jlong handle) {
    if (handle) llama_model_free(reinterpret_cast<llama_model *>(handle));
}

extern "C" JNIEXPORT jlong JNICALL
Java_com_localai_workspace_NativeModel_createContext(JNIEnv *, jobject, jlong handle, jint tokens, jint threads) {
    if (!handle || tokens < 256 || tokens > 32768 || threads < 1 || threads > 8) return 0;
    auto params = llama_context_default_params();
    params.n_ctx = static_cast<uint32_t>(tokens);
    params.n_batch = static_cast<uint32_t>(tokens < 128 ? tokens : 128);
    params.n_ubatch = params.n_batch;
    params.n_seq_max = 1;
    params.n_threads = threads;
    params.n_threads_batch = threads;
    return reinterpret_cast<jlong>(llama_init_from_model(reinterpret_cast<llama_model *>(handle), params));
}
extern "C" JNIEXPORT void JNICALL
Java_com_localai_workspace_NativeModel_freeContext(JNIEnv *, jobject, jlong context) {
    if (context) llama_free(reinterpret_cast<llama_context *>(context));
}
