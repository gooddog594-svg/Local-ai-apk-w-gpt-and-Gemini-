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
