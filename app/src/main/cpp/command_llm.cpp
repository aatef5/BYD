#include <jni.h>
#include <algorithm>
#include <mutex>
#include <string>
#include <vector>
#include "llama.h"

static std::mutex engine_mutex;

// Use standard UTF-8 through Java byte[]: JNI's modified UTF-8 is not valid for all model output.
static std::string utf8(JNIEnv *env, jstring value) {
    jclass cls = env->FindClass("java/lang/String");
    jmethodID method = env->GetMethodID(cls, "getBytes", "(Ljava/lang/String;)[B");
    jstring encoding = env->NewStringUTF("UTF-8");
    auto bytes = (jbyteArray) env->CallObjectMethod(value, method, encoding);
    std::string result(env->GetArrayLength(bytes), '\0');
    env->GetByteArrayRegion(bytes, 0, result.size(), reinterpret_cast<jbyte *>(result.data()));
    env->DeleteLocalRef(bytes);
    env->DeleteLocalRef(encoding);
    env->DeleteLocalRef(cls);
    return result;
}

static jstring java_string(JNIEnv *env, const std::string &value) {
    auto bytes = env->NewByteArray(value.size());
    env->SetByteArrayRegion(bytes, 0, value.size(), reinterpret_cast<const jbyte *>(value.data()));
    jclass cls = env->FindClass("java/lang/String");
    jmethodID ctor = env->GetMethodID(cls, "<init>", "([BLjava/lang/String;)V");
    jstring encoding = env->NewStringUTF("UTF-8");
    auto result = (jstring) env->NewObject(cls, ctor, bytes, encoding);
    env->DeleteLocalRef(bytes);
    env->DeleteLocalRef(encoding);
    env->DeleteLocalRef(cls);
    return result;
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_bydassistantng_offline_LocalLlm_complete(JNIEnv *env, jobject, jstring modelPath, jstring prompt) {
    std::lock_guard<std::mutex> guard(engine_mutex);
    static std::once_flag initialized;
    std::call_once(initialized, [] { llama_backend_init(); });
    const std::string path = utf8(env, modelPath);
    const std::string text = utf8(env, prompt);
    auto model_params = llama_model_default_params();
    model_params.n_gpu_layers = 0;
    llama_model *model = llama_model_load_from_file(path.c_str(), model_params);
    if (!model) return java_string(env, "Could not load the local GGUF model. Check the model file and available memory.");
    auto params = llama_context_default_params();
    params.n_ctx = 2048;
    params.n_batch = 512;
    params.n_threads = 4;
    params.n_threads_batch = 4;
    auto ctx = llama_init_from_model(model, params);
    if (!ctx) {
        llama_model_free(model);
        return java_string(env, "Not enough memory to start the local model.");
    }
    const auto vocab = llama_model_get_vocab(model);
    int count = -llama_tokenize(vocab, text.c_str(), text.size(), nullptr, 0, true, true);
    std::vector<llama_token> tokens(std::max(count, 1));
    count = llama_tokenize(vocab, text.c_str(), text.size(), tokens.data(), tokens.size(), true, true);
    std::string answer;
    if (count <= 0 || count > 1500) {
        answer = "Please use a shorter message.";
    } else {
        bool failed = false;
        for (int i = 0; i < count; i += 512) {
            auto batch = llama_batch_get_one(tokens.data() + i, std::min(512, count - i));
            if (llama_decode(ctx, batch) != 0) { failed = true; break; }
        }
        auto sampler = llama_sampler_init_greedy();
        for (int i = 0; !failed && i < 160; ++i) {
            llama_token token = llama_sampler_sample(sampler, ctx, -1);
            if (llama_vocab_is_eog(vocab, token)) break;
            char piece[256];
            int n = llama_token_to_piece(vocab, token, piece, sizeof(piece), 0, false);
            if (n > 0) answer.append(piece, n);
            else if (n < 0) {
                std::vector<char> large(-n);
                n = llama_token_to_piece(vocab, token, large.data(), large.size(), 0, false);
                if (n > 0) answer.append(large.data(), n);
            }
            auto batch = llama_batch_get_one(&token, 1);
            if (llama_decode(ctx, batch) != 0) failed = true;
        }
        llama_sampler_free(sampler);
        if (failed) answer = "The local model could not finish this answer.";
    }
    llama_free(ctx);
    llama_model_free(model);
    return java_string(env, answer);
}
