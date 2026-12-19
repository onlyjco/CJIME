#include <jni.h>
#include <android/log.h>
#include <onnxruntime_c_api.h>
#include "onnx_env.h"
#include "librime_jni/jni_text.h"
#include <limits>
#include <string>
#include <vector>
#include <cstring>
#include <algorithm>
#include <mutex>
#include <cmath>

#define LOG_TAG "HandwritingJNI"
#define LOGI(...) __android_log_print(ANDROID_LOG_INFO, LOG_TAG, __VA_ARGS__)
#define LOGE(...) __android_log_print(ANDROID_LOG_ERROR, LOG_TAG, __VA_ARGS__)
#define LOGD(...) __android_log_print(ANDROID_LOG_DEBUG, LOG_TAG, __VA_ARGS__)

// 每次推理的输出维度/候选数日志默认关闭（叠写一笔触发多次推理，正常时纯刷屏）；
// 需要排查时在 CMakeLists 的目标上加 -DXIME_HW_VERBOSE 重新编译即可打开
// #define XIME_HW_VERBOSE

static OrtSession* g_hw_session = nullptr;
static OrtAllocator* g_hw_allocator = nullptr;
static std::mutex g_hw_mutex;

static char g_hw_input_name[256] = {0};
static char g_hw_mask_name[256] = {0};
static char g_hw_output_name[256] = {0};
static size_t g_hw_input_count = 0;
static ONNXTensorElementDataType g_hw_mask_type = ONNX_TENSOR_ELEMENT_DATA_TYPE_UNDEFINED;

static constexpr int FIXED_LEN = 200;
static constexpr int FEAT_DIM = 5;

static bool QueryIONames() {
    g_hw_input_name[0] = '\0';
    g_hw_mask_name[0] = '\0';
    g_hw_output_name[0] = '\0';
    g_hw_input_count = 0;
    g_hw_mask_type = ONNX_TENSOR_ELEMENT_DATA_TYPE_UNDEFINED;

    const OrtApi* api = OnnxGetApi();
    if (!api || !g_hw_session || !g_hw_allocator) return false;

    OrtStatus* status = nullptr;
    OrtAllocator* allocator = g_hw_allocator;

    size_t input_count = 0;
    status = api->SessionGetInputCount(g_hw_session, &input_count);
    if (status || (input_count != 1 && input_count != 2)) {
        LOGE("Invalid handwriting input count: %zu (%s)",
             input_count, status ? api->GetErrorMessage(status) : "expected 1 or 2");
        if (status) api->ReleaseStatus(status);
        return false;
    }
    LOGD("Input count: %zu", input_count);

    for (size_t i = 0; i < input_count; i++) {
        char* name = nullptr;
        status = api->SessionGetInputName(g_hw_session, i, allocator, &name);
        if (status || !name || name[0] == '\0') {
            LOGE("Failed to get input %zu name: %s", i, status ? api->GetErrorMessage(status) : "empty");
            if (status) api->ReleaseStatus(status);
            if (name) api->AllocatorFree(allocator, name);
            return false;
        }
        LOGD("Input %zu name: %s", i, name);

        OrtTypeInfo* type_info = nullptr;
        status = api->SessionGetInputTypeInfo(g_hw_session, i, &type_info);
        if (status || !type_info) {
            LOGE("Failed to get input %zu type info: %s", i, status ? api->GetErrorMessage(status) : "null");
            if (status) api->ReleaseStatus(status);
            api->AllocatorFree(allocator, name);
            return false;
        }

        const OrtTensorTypeAndShapeInfo* tensor_info = nullptr;
        status = api->CastTypeInfoToTensorInfo(type_info, &tensor_info);
        ONNXTensorElementDataType elem_type = ONNX_TENSOR_ELEMENT_DATA_TYPE_UNDEFINED;
        if (!status && tensor_info) {
            status = api->GetTensorElementType(tensor_info, &elem_type);
        }
        const bool ok_type = !status && tensor_info != nullptr;
        if (status) {
            LOGE("Failed to inspect input %zu type: %s", i, api->GetErrorMessage(status));
            api->ReleaseStatus(status);
        }

        api->ReleaseTypeInfo(type_info);
        if (!ok_type) {
            api->AllocatorFree(allocator, name);
            return false;
        }

        if (i == 0) {
            if (elem_type != ONNX_TENSOR_ELEMENT_DATA_TYPE_FLOAT) {
                LOGE("Handwriting data input must be FLOAT");
                api->AllocatorFree(allocator, name);
                return false;
            }
            strncpy(g_hw_input_name, name, sizeof(g_hw_input_name) - 1);
            g_hw_input_name[sizeof(g_hw_input_name) - 1] = '\0';
            LOGI("Found data input: %s", g_hw_input_name);
        } else {
            if (elem_type != ONNX_TENSOR_ELEMENT_DATA_TYPE_BOOL &&
                elem_type != ONNX_TENSOR_ELEMENT_DATA_TYPE_FLOAT) {
                LOGE("Unsupported handwriting mask input type: %d", static_cast<int>(elem_type));
                api->AllocatorFree(allocator, name);
                return false;
            }
            strncpy(g_hw_mask_name, name, sizeof(g_hw_mask_name) - 1);
            g_hw_mask_name[sizeof(g_hw_mask_name) - 1] = '\0';
            g_hw_mask_type = elem_type;
            LOGI("Found mask input: %s (type=%d)", g_hw_mask_name, static_cast<int>(elem_type));
        }

        api->AllocatorFree(allocator, name);
    }

    size_t output_count = 0;
    status = api->SessionGetOutputCount(g_hw_session, &output_count);
    if (status || output_count == 0) {
        LOGE("Failed to get output count: %s", status ? api->GetErrorMessage(status) : "zero");
        if (status) api->ReleaseStatus(status);
        return false;
    }
    LOGD("Output count: %zu", output_count);

    char* out_name = nullptr;
    status = api->SessionGetOutputName(g_hw_session, 0, allocator, &out_name);
    if (status || !out_name || out_name[0] == '\0') {
        LOGE("Failed to get output 0 name: %s", status ? api->GetErrorMessage(status) : "empty");
        if (status) api->ReleaseStatus(status);
        if (out_name) api->AllocatorFree(allocator, out_name);
        return false;
    }
    strncpy(g_hw_output_name, out_name, sizeof(g_hw_output_name) - 1);
    g_hw_output_name[sizeof(g_hw_output_name) - 1] = '\0';
    api->AllocatorFree(allocator, out_name);

    g_hw_input_count = input_count;
    LOGI("QueryIONames done: count=%zu, input='%s', mask='%s', output='%s'",
         g_hw_input_count, g_hw_input_name, g_hw_mask_name, g_hw_output_name);
    return g_hw_input_name[0] != '\0' && g_hw_output_name[0] != '\0' &&
        (g_hw_input_count == 1 || g_hw_mask_name[0] != '\0');
}

extern "C"
JNIEXPORT jboolean JNICALL
Java_com_kingzcheung_xime_handwriting_HandwritingNativeEngine_nativeInitialize(
    JNIEnv* env, jobject thiz, jstring model_path) {

    std::lock_guard<std::mutex> lock(g_hw_mutex);

    const OrtApi* api = OnnxGetApi();
    if (!api) {
        LOGE("ONNX Runtime API not available");
        return JNI_FALSE;
    }

    if (g_hw_session) {
        LOGD("Handwriting session already initialized");
        return JNI_TRUE;
    }

    if (!model_path) return JNI_FALSE;
    const std::string modelPath = CandidateUtf8(env, model_path);
    if (env->ExceptionCheck() || modelPath.empty() || JniHasNullByte(modelPath)) {
        return JNI_FALSE;
    }
    const char* modelPathStr = modelPath.c_str();
    LOGI("Initializing Handwriting ONNX model: %s", modelPathStr);

    OrtStatus* status = nullptr;

    OrtEnv* ort_env = OnnxGetSharedEnv();
    if (!ort_env) {
        LOGE("Failed to get shared ONNX Runtime environment");
        return JNI_FALSE;
    }

    status = api->GetAllocatorWithDefaultOptions(&g_hw_allocator);
    if (status) {
        LOGE("Failed to get allocator: %s", api->GetErrorMessage(status));
        api->ReleaseStatus(status);
        return JNI_FALSE;
    }

    OrtSessionOptions* session_options = nullptr;
    status = api->CreateSessionOptions(&session_options);
    if (status) {
        LOGE("Failed to create session options: %s", api->GetErrorMessage(status));
        api->ReleaseStatus(status);
        return JNI_FALSE;
    }

    status = api->DisableCpuMemArena(session_options);
    if (status) {
        LOGE("Failed to disable CPU mem arena: %s", api->GetErrorMessage(status));
        api->ReleaseStatus(status);
        api->ReleaseSessionOptions(session_options);
        return JNI_FALSE;
    }

    OnnxDisableSpinning(session_options);
    OnnxTryEnableNnapi(session_options);

    status = api->CreateSession(ort_env, modelPathStr, session_options, &g_hw_session);
    api->ReleaseSessionOptions(session_options);

    if (status) {
        LOGE("Failed to create session: %s", api->GetErrorMessage(status));
        api->ReleaseStatus(status);
        return JNI_FALSE;
    }

    if (!QueryIONames()) {
        LOGE("Invalid handwriting model IO");
        api->ReleaseSession(g_hw_session);
        g_hw_session = nullptr;
        g_hw_input_count = 0;
        g_hw_mask_type = ONNX_TENSOR_ELEMENT_DATA_TYPE_UNDEFINED;
        return JNI_FALSE;
    }

    LOGI("Handwriting ONNX model initialized successfully");
    return JNI_TRUE;
}

extern "C"
JNIEXPORT jobjectArray JNICALL
Java_com_kingzcheung_xime_handwriting_HandwritingNativeEngine_nativePredict(
    JNIEnv* env, jobject thiz, jfloatArray stroke_data, jbyteArray mask_data, jint top_k) {

    std::lock_guard<std::mutex> lock(g_hw_mutex);

    const OrtApi* api = OnnxGetApi();
    if (!api || !g_hw_session) {
        LOGE("Handwriting ONNX Runtime not initialized");
        return nullptr;
    }

    if (top_k <= 0) top_k = 10;

    const bool hasMask = g_hw_input_count == 2;
    if (!stroke_data || env->GetArrayLength(stroke_data) != FIXED_LEN * FEAT_DIM) return nullptr;
    if (env->ExceptionCheck()) return nullptr;
    if (hasMask) {
        if (!mask_data || env->GetArrayLength(mask_data) != FIXED_LEN || env->ExceptionCheck()) return nullptr;
    }

    jfloat stroke_elems[FIXED_LEN * FEAT_DIM];
    jbyte mask_elems[FIXED_LEN] = {};
    float float_mask[FIXED_LEN] = {};
    env->GetFloatArrayRegion(stroke_data, 0, FIXED_LEN * FEAT_DIM, stroke_elems);
    if (env->ExceptionCheck()) return nullptr;
    if (hasMask) {
        env->GetByteArrayRegion(mask_data, 0, FIXED_LEN, mask_elems);
        if (env->ExceptionCheck()) return nullptr;
        for (int i = 0; i < FIXED_LEN; ++i) {
            if (mask_elems[i] != 0 && mask_elems[i] != 1) return nullptr;
            float_mask[i] = mask_elems[i] ? 1.0f : 0.0f;
        }
    }

    int64_t input_shape[3] = {1, FIXED_LEN, FEAT_DIM};
    int64_t mask_shape[2] = {1, FIXED_LEN};

    OrtMemoryInfo* memory_info = nullptr;
    OrtStatus* status = api->CreateMemoryInfo("Cpu", OrtArenaAllocator, 0, OrtMemTypeDefault, &memory_info);
    if (status) {
        LOGE("Failed to create memory info: %s", api->GetErrorMessage(status));
        api->ReleaseStatus(status);
        return nullptr;
    }

    OrtValue* input_tensor = nullptr;
    status = api->CreateTensorWithDataAsOrtValue(
        memory_info,
        stroke_elems,
        sizeof(stroke_elems),
        input_shape, 3,
        ONNX_TENSOR_ELEMENT_DATA_TYPE_FLOAT,
        &input_tensor
    );
    if (status) {
        LOGE("Failed to create input tensor: %s", api->GetErrorMessage(status));
        api->ReleaseStatus(status);
        api->ReleaseMemoryInfo(memory_info);
        return nullptr;
    }

    OrtValue* mask_tensor = nullptr;
    if (hasMask) {
        const bool floatMask = g_hw_mask_type == ONNX_TENSOR_ELEMENT_DATA_TYPE_FLOAT;
        void* data = floatMask ? static_cast<void*>(float_mask) : static_cast<void*>(mask_elems);
        const size_t bytes = floatMask ? sizeof(float_mask) : sizeof(mask_elems);
        status = api->CreateTensorWithDataAsOrtValue(
            memory_info,
            data,
            bytes,
            mask_shape, 2,
            g_hw_mask_type,
            &mask_tensor
        );
    }
    api->ReleaseMemoryInfo(memory_info);

    if (status) {
        LOGE("Failed to create mask tensor: %s", api->GetErrorMessage(status));
        api->ReleaseStatus(status);
        api->ReleaseValue(input_tensor);
        return nullptr;
    }

    const char* input_names[] = {g_hw_input_name, g_hw_mask_name};
    const char* output_names[] = {g_hw_output_name};
    const OrtValue* input_tensors[] = {input_tensor, mask_tensor};

    OrtValue* output_tensor = nullptr;
    status = api->Run(g_hw_session, nullptr, input_names, input_tensors, hasMask ? 2u : 1u,
                      output_names, 1, &output_tensor);

    api->ReleaseValue(input_tensor);
    if (mask_tensor) api->ReleaseValue(mask_tensor);

    if (status) {
        LOGE("Failed to run session: %s", api->GetErrorMessage(status));
        api->ReleaseStatus(status);
        return nullptr;
    }

    OrtTensorTypeAndShapeInfo* output_info = nullptr;
    status = api->GetTensorTypeAndShape(output_tensor, &output_info);
    if (status || !output_info) {
        LOGE("Failed to get output info: %s", status ? api->GetErrorMessage(status) : "null");
        if (status) api->ReleaseStatus(status);
        api->ReleaseValue(output_tensor);
        return nullptr;
    }

    ONNXTensorElementDataType out_type = ONNX_TENSOR_ELEMENT_DATA_TYPE_UNDEFINED;
    status = api->GetTensorElementType(output_info, &out_type);
    if (status || out_type != ONNX_TENSOR_ELEMENT_DATA_TYPE_FLOAT) {
        LOGE("Handwriting output must be FLOAT");
        if (status) api->ReleaseStatus(status);
        api->ReleaseTensorTypeAndShapeInfo(output_info);
        api->ReleaseValue(output_tensor);
        return nullptr;
    }

    size_t dims_count = 0;
    status = api->GetDimensionsCount(output_info, &dims_count);
    if (status || dims_count == 0) {
        LOGE("Failed to get dimensions count: %s", status ? api->GetErrorMessage(status) : "zero");
        if (status) api->ReleaseStatus(status);
        api->ReleaseTensorTypeAndShapeInfo(output_info);
        api->ReleaseValue(output_tensor);
        return nullptr;
    }
    std::vector<int64_t> output_dims(dims_count);
    status = api->GetDimensions(output_info, output_dims.data(), dims_count);
    api->ReleaseTensorTypeAndShapeInfo(output_info);

    if (status) {
        LOGE("Failed to get dimensions: %s", api->GetErrorMessage(status));
        api->ReleaseStatus(status);
        api->ReleaseValue(output_tensor);
        return nullptr;
    }
    for (size_t i = 0; i + 1 < dims_count; ++i) {
        if (output_dims[i] != 1) {
            LOGE("Invalid handwriting batch dimension");
            api->ReleaseValue(output_tensor);
            return nullptr;
        }
    }

#ifdef XIME_HW_VERBOSE
    LOGD("Output shape: [%ld]", (long)output_dims[0]);
    for (size_t i = 0; i < dims_count; i++) {
        LOGD("  dim[%zu] = %ld", i, (long)output_dims[i]);
    }
#endif

    int64_t num_classes = output_dims[dims_count - 1];
    if (num_classes <= 0 || num_classes > 1'000'000) {
        api->ReleaseValue(output_tensor);
        return nullptr;
    }

    float* logits = nullptr;
    status = api->GetTensorMutableData(output_tensor, (void**)&logits);
    if (status || !logits) {
        LOGE("Failed to get output data: %s", status ? api->GetErrorMessage(status) : "null");
        if (status) api->ReleaseStatus(status);
        api->ReleaseValue(output_tensor);
        return nullptr;
    }

    float max_logit = -std::numeric_limits<float>::infinity();
    for (int64_t i = 0; i < num_classes; i++) {
        if (!std::isfinite(logits[i])) {
            api->ReleaseValue(output_tensor);
            return nullptr;
        }
        if (logits[i] > max_logit) max_logit = logits[i];
    }

    std::vector<float> probs(static_cast<size_t>(num_classes));
    double sum_exp = 0.0;
    for (int64_t i = 0; i < num_classes; i++) {
        const double p = std::exp(static_cast<double>(logits[i]) - static_cast<double>(max_logit));
        probs[static_cast<size_t>(i)] = static_cast<float>(p);
        sum_exp += p;
    }
    if (!(sum_exp > 0.0) || !std::isfinite(sum_exp)) {
        api->ReleaseValue(output_tensor);
        return nullptr;
    }
    for (int64_t i = 0; i < num_classes; i++) {
        probs[static_cast<size_t>(i)] = static_cast<float>(probs[static_cast<size_t>(i)] / sum_exp);
    }

    std::vector<std::pair<int, float>> scores;
    scores.reserve(static_cast<size_t>(num_classes));
    for (int64_t i = 0; i < num_classes; i++) {
        scores.emplace_back(static_cast<int>(i), probs[static_cast<size_t>(i)]);
    }

    int64_t k = std::min((int64_t)top_k, num_classes);
    std::partial_sort(scores.begin(), scores.begin() + k, scores.end(),
        [](const auto& a, const auto& b) { return a.second > b.second; });

    jclass string_class = env->FindClass("java/lang/String");
    if (!string_class) {
        api->ReleaseValue(output_tensor);
        return nullptr;
    }
    jobjectArray result = env->NewObjectArray(static_cast<jsize>(k * 2), string_class, nullptr);
    env->DeleteLocalRef(string_class);
    if (!result || env->ExceptionCheck()) {
        api->ReleaseValue(output_tensor);
        return nullptr;
    }

    for (int64_t i = 0; i < k; i++) {
        char idx_str[32];
        snprintf(idx_str, sizeof(idx_str), "%d", scores[static_cast<size_t>(i)].first);
        jstring j_idx = env->NewStringUTF(idx_str);
        if (!j_idx || env->ExceptionCheck()) {
            api->ReleaseValue(output_tensor);
            return nullptr;
        }
        env->SetObjectArrayElement(result, static_cast<jsize>(i * 2), j_idx);
        env->DeleteLocalRef(j_idx);
        if (env->ExceptionCheck()) {
            api->ReleaseValue(output_tensor);
            return nullptr;
        }

        char score_str[32];
        snprintf(score_str, sizeof(score_str), "%f", scores[static_cast<size_t>(i)].second);
        jstring j_score = env->NewStringUTF(score_str);
        if (!j_score || env->ExceptionCheck()) {
            api->ReleaseValue(output_tensor);
            return nullptr;
        }
        env->SetObjectArrayElement(result, static_cast<jsize>(i * 2 + 1), j_score);
        env->DeleteLocalRef(j_score);
        if (env->ExceptionCheck()) {
            api->ReleaseValue(output_tensor);
            return nullptr;
        }
    }

    api->ReleaseValue(output_tensor);

#ifdef XIME_HW_VERBOSE
    LOGD("Predicted %lld candidates", (long long)k);
#endif
    return result;
}

extern "C"
JNIEXPORT void JNICALL
Java_com_kingzcheung_xime_handwriting_HandwritingNativeEngine_nativeRelease(
    JNIEnv* env, jobject thiz) {

    std::lock_guard<std::mutex> lock(g_hw_mutex);

    const OrtApi* api = OnnxGetApi();
    if (!api) {
        LOGE("ONNX Runtime API unavailable during release");
        return;
    }

    if (g_hw_session) {
        api->ReleaseSession(g_hw_session);
        g_hw_session = nullptr;
        LOGD("Handwriting session released");
    }

    g_hw_input_name[0] = '\0';
    g_hw_mask_name[0] = '\0';
    g_hw_output_name[0] = '\0';
    g_hw_input_count = 0;
    g_hw_mask_type = ONNX_TENSOR_ELEMENT_DATA_TYPE_UNDEFINED;
}

extern "C"
JNIEXPORT jboolean JNICALL
Java_com_kingzcheung_xime_handwriting_HandwritingNativeEngine_nativeIsInitialized(
    JNIEnv* env, jobject thiz) {
    std::lock_guard<std::mutex> lock(g_hw_mutex);
    return g_hw_session ? JNI_TRUE : JNI_FALSE;
}
