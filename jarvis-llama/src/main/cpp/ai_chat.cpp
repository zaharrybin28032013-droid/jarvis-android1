#include <android/log.h>
#include <jni.h>
#include <iomanip>
#include <cmath>
#include <string>
#include <unistd.h>
#include <sampling.h>

#include "logging.h"
#include "chat.h"
#include "common.h"
#include "llama.h"

template<class T>
static std::string join(const std::vector<T> &values, const std::string &delim) {
    std::ostringstream str;
    for (size_t i = 0; i < values.size(); i++) {
        str << values[i];
        if (i < values.size() - 1) { str << delim; }
    }
    return str.str();
}

/**
 * LLama resources: context, model, batch and sampler
 */
constexpr int   N_THREADS_MIN           = 2;
constexpr int   N_THREADS_MAX           = 4;
constexpr int   N_THREADS_HEADROOM      = 2;

constexpr int   DEFAULT_CONTEXT_SIZE    = 2048;
constexpr int   OVERFLOW_HEADROOM       = 4;
constexpr int   BATCH_SIZE              = 64;
constexpr float DEFAULT_SAMPLER_TEMP    = 0.3f;

static llama_model                      * g_model;
static llama_context                    * g_context;
static common_batch                       g_batch;
static common_chat_templates_ptr          g_chat_templates;
static common_sampler                   * g_sampler;
static std::string g_last_model_error;

static bool cpu_backend_registered() {
    for (size_t i = 0; i < ggml_backend_reg_count(); ++i) {
        auto *reg = ggml_backend_reg_get(i);
        if (reg && std::string(ggml_backend_reg_name(reg)) == "CPU") {
            return true;
        }
    }
    return false;
}

static void aichat_log_callback(enum ggml_log_level level, const char * text, void * user) {
    if (level == GGML_LOG_LEVEL_ERROR && text) {
        g_last_model_error.append(text);
        if (g_last_model_error.size() > 4096) {
            g_last_model_error.erase(0, g_last_model_error.size() - 4096);
        }
    }
    aichat_android_log_callback(level, text, user);
}

extern "C"
JNIEXPORT void JNICALL
Java_com_arm_aichat_internal_InferenceEngineImpl_init(JNIEnv * /*env*/, jobject /*unused*/, jstring /*nativeLibDir*/) {
    // CPU is built as a regular linked backend (GGML_BACKEND_DL=OFF), so no
    // filesystem scanning or dlopen of optional CPU plugin variants is needed.
    llama_log_set(aichat_log_callback, nullptr);
    llama_backend_init();

    const bool cpu_loaded = cpu_backend_registered();
    LOGi("Static backend initialization complete. CPU backend registered: %s; registrations: %zu",
         cpu_loaded ? "yes" : "no", ggml_backend_reg_count());
    if (!cpu_loaded) {
        LOGe("CPU backend was not registered in this native build.");
    }
}

extern "C"
JNIEXPORT jint JNICALL
Java_com_arm_aichat_internal_InferenceEngineImpl_load(JNIEnv *env, jobject, jstring jmodel_path) {
    g_last_model_error.clear();
    if (!cpu_backend_registered()) {
        g_last_model_error = "CPU-бэкенд llama.cpp не зарегистрирован. Проверьте состав и линковку native-библиотек APK.";
        LOGe("%s", g_last_model_error.c_str());
        return 1;
    }

    llama_model_params model_params = llama_model_default_params();
    const auto *model_path = env->GetStringUTFChars(jmodel_path, nullptr);
    LOGd("%s: Loading model from: \\n%s\\n", __func__, model_path);

    auto *model = llama_model_load_from_file(model_path, model_params);
    env->ReleaseStringUTFChars(jmodel_path, model_path);
    if (!model) {
        if (g_last_model_error.empty()) g_last_model_error = "llama_model_load_from_file вернул пустую модель; проверь формат GGUF и доступную память.";
        return 1;
    }
    g_model = model;
    return 0;
}

extern "C"
JNIEXPORT jstring JNICALL
Java_com_arm_aichat_internal_InferenceEngineImpl_lastModelError(JNIEnv *env, jobject /*unused*/) {
    return env->NewStringUTF(g_last_model_error.c_str());
}

static llama_context *init_context(llama_model *model, const int n_ctx = DEFAULT_CONTEXT_SIZE) {
    if (!model) {
        LOGe("%s: model cannot be null", __func__);
        return nullptr;
    }

    const int n_threads = std::max(N_THREADS_MIN, std::min(N_THREADS_MAX,
                                                     (int) sysconf(_SC_NPROCESSORS_ONLN) -
                                                     N_THREADS_HEADROOM));
    LOGi("%s: Using %d threads", __func__, n_threads);

    llama_context_params ctx_params = llama_context_default_params();
    const int trained_context_size = llama_model_n_ctx_train(model);
    if (n_ctx > trained_context_size) {
        LOGw("%s: Model was trained with only %d context size! Enforcing %d context size...",
             __func__, trained_context_size, n_ctx);
    }
    ctx_params.n_ctx = n_ctx;
    ctx_params.n_batch = BATCH_SIZE;
    ctx_params.n_ubatch = BATCH_SIZE;
    ctx_params.n_threads = n_threads;
    ctx_params.n_threads_batch = n_threads;
    auto *context = llama_init_from_model(g_model, ctx_params);
    if (context == nullptr) {
        LOGe("%s: llama_init_from_model() returned null)", __func__);
    }
    return context;
}

static common_sampler *new_sampler(float temp) {
    common_params_sampling sparams;
    sparams.temp = temp;
    return common_sampler_init(g_model, sparams);
}

extern "C"
JNIEXPORT jint JNICALL
Java_com_arm_aichat_internal_InferenceEngineImpl_prepare(JNIEnv * /*env*/, jobject /*unused*/) {
    auto *context = init_context(g_model);
    if (!context) { return 1; }
    g_context = context;
    g_batch = common_batch(context);
    g_chat_templates = common_chat_templates_init(g_model, "");
    g_sampler = new_sampler(DEFAULT_SAMPLER_TEMP);
    return 0;
}
