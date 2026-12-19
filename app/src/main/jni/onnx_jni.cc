#include <jni.h>
#include <android/log.h>
#include <onnxruntime_c_api.h>
#include "onnx_env.h"
#include "librime_jni/jni_text.h"
#include <cmath>
#include <exception>
#include <limits>
#include <string>
#include <vector>
#include <cstring>
#include <algorithm>
#include <mutex>
#include <unordered_map>
#include <unordered_set>
#include <utility>
#define LOG_TAG "OnnxJNI"
#define LOGI(...) __android_log_print(ANDROID_LOG_INFO, LOG_TAG, __VA_ARGS__)
#define LOGE(...) __android_log_print(ANDROID_LOG_ERROR, LOG_TAG, __VA_ARGS__)
#define LOGD(...) __android_log_print(ANDROID_LOG_DEBUG, LOG_TAG, __VA_ARGS__)
#define LOGW(...) __android_log_print(ANDROID_LOG_WARN, LOG_TAG, __VA_ARGS__)

static OrtSession* g_session = nullptr;
static OrtAllocator* g_allocator = nullptr;
static std::mutex g_onnx_mutex;

static std::string g_model_path;
static OrtSession* g_cpu_fallback_session = nullptr;

static std::unordered_map<std::string, int64_t> g_vocab;
static std::vector<std::string> g_id2word;
static int64_t g_bos_id = 1;
static int64_t g_unk_id = 3;

// 多字 token 最长匹配索引：key = token 首字符，value = 该首字符下的多字 token，按长度降序。
// 与 Python SimpleTokenizer 的 _build_multi_index 逻辑一致，用于 encode 时最长匹配优先。
static std::unordered_map<std::string, std::vector<std::string>> g_multi_index;
static size_t g_max_multi_len = 0;

// 计算一个 UTF-8 字符串的字符数（不是字节数），与 Python len() 一致。
static size_t Utf8CharCount(const std::string& s) {
    size_t count = 0;
    for (unsigned char c : s) {
        if ((c & 0xC0) != 0x80) count++;  // 非续字节即新字符开头
    }
    return count;
}

// 构建多字 token 索引，与 Python SimpleTokenizer._build_multi_index 对齐。
static void BuildMultiIndex(
    const std::unordered_map<std::string, int64_t>& vocab,
    std::unordered_map<std::string, std::vector<std::string>>& multiIndex,
    size_t& maxMultiLen) {
    multiIndex.clear();
    maxMultiLen = 0;
    for (const auto& pair : vocab) {
        const std::string& token = pair.first;
        if (token.empty()) continue;
        size_t char_len = Utf8CharCount(token);
        if (char_len <= 1) continue;
        if (token == "[PAD]" || token == "[BOS]" || token == "[EOS]" || token == "[UNK]") continue;
        // 取 token 的首字符（UTF-8）
        unsigned char c0 = static_cast<unsigned char>(token[0]);
        int first_len;
        if ((c0 & 0x80) == 0) first_len = 1;
        else if ((c0 & 0xE0) == 0xC0) first_len = 2;
        else if ((c0 & 0xF0) == 0xE0) first_len = 3;
        else first_len = 4;
        std::string first = token.substr(0, first_len);
        multiIndex[first].push_back(token);
        if (char_len > maxMultiLen) maxMultiLen = char_len;
    }
    for (auto& entry : multiIndex) {
        std::sort(entry.second.begin(), entry.second.end(),
                  [](const std::string& a, const std::string& b) {
                      return Utf8CharCount(a) > Utf8CharCount(b);
                  });
    }
}

// Lazily create a CPU-only fallback session. Used when the NNAPI/GPU session
// fails at runtime on devices without a working NNAPI driver, so inference
// still produces results instead of crashing.
static OrtSession* OnnxEnsureCpuFallbackSession(const OrtApi* api) {
    if (g_cpu_fallback_session) return g_cpu_fallback_session;
    if (g_model_path.empty()) return nullptr;

    OrtEnv* ort_env = OnnxGetSharedEnv();
    if (!ort_env) return nullptr;

    OrtSessionOptions* options = nullptr;
    OrtStatus* status = api->CreateSessionOptions(&options);
    if (status) {
        LOGE("Failed to create CPU fallback session options: %s", api->GetErrorMessage(status));
        api->ReleaseStatus(status);
        return nullptr;
    }
    OnnxDisableSpinning(options);

    status = api->CreateSession(ort_env, g_model_path.c_str(), options, &g_cpu_fallback_session);
    api->ReleaseSessionOptions(options);
    if (status) {
        LOGE("Failed to create CPU fallback session: %s", api->GetErrorMessage(status));
        api->ReleaseStatus(status);
        g_cpu_fallback_session = nullptr;
        return nullptr;
    }

    LOGW("Created CPU-only fallback session");
    return g_cpu_fallback_session;
}

extern "C"
JNIEXPORT jboolean JNICALL
Java_com_kingzcheung_xime_association_NativeOnnxEngine_nativeInitVocab(
    JNIEnv* env, jobject thiz, jobjectArray keys, jintArray values) {

    std::lock_guard<std::mutex> lock(g_onnx_mutex);
    constexpr jsize kMaxEntries = 1'000'000;
    constexpr jint kMaxTokenId = 999'999;

    if (!keys || !values) return JNI_FALSE;
    const jsize len = env->GetArrayLength(keys);
    if (env->ExceptionCheck()) return JNI_FALSE;
    const jsize values_len = env->GetArrayLength(values);
    if (env->ExceptionCheck()) return JNI_FALSE;
    if (len <= 0 || len > kMaxEntries || values_len < len) return JNI_FALSE;

    try {
        std::vector<jint> ids(static_cast<size_t>(len));
        env->GetIntArrayRegion(values, 0, len, ids.data());
        if (env->ExceptionCheck()) return JNI_FALSE;

        std::unordered_map<std::string, int64_t> vocab;
        vocab.reserve(static_cast<size_t>(len));
        jint max_id = 0;
        for (jsize i = 0; i < len; i++) {
            const jint id = ids[i];
            if (id < 0 || id > kMaxTokenId) return JNI_FALSE;
            auto jkey = static_cast<jstring>(env->GetObjectArrayElement(keys, i));
            if (!jkey || env->ExceptionCheck()) return JNI_FALSE;
            auto word = CandidateUtf8(env, jkey);
            env->DeleteLocalRef(jkey);
            if (env->ExceptionCheck() || word.empty()) return JNI_FALSE;
            if (!vocab.emplace(std::move(word), static_cast<int64_t>(id)).second) return JNI_FALSE;
            if (id > max_id) max_id = id;
        }

        std::vector<std::string> reverse(static_cast<size_t>(max_id) + 1);
        for (const auto& pair : vocab) {
            auto& slot = reverse[static_cast<size_t>(pair.second)];
            if (!slot.empty()) return JNI_FALSE;
            slot = pair.first;
        }

        const int64_t bos = vocab.count("[BOS]") ? vocab.at("[BOS]") : 1;
        const int64_t unk = vocab.count("[UNK]") ? vocab.at("[UNK]") : 3;
        if (bos > max_id || unk > max_id) return JNI_FALSE;

        decltype(g_multi_index) multiIndex;
        size_t maxMultiLen = 0;
        BuildMultiIndex(vocab, multiIndex, maxMultiLen);

        g_vocab.swap(vocab);
        g_id2word.swap(reverse);
        g_multi_index.swap(multiIndex);
        g_max_multi_len = maxMultiLen;
        g_bos_id = bos;
        g_unk_id = unk;

        LOGI("Vocab loaded: %zu tokens, max_id=%d, multi-token groups=%zu",
             g_vocab.size(), max_id, g_multi_index.size());
        return JNI_TRUE;
    } catch (const std::exception& e) {
        LOGE("Vocab initialization failed: %s", e.what());
        return JNI_FALSE;
    }
}

extern "C"
JNIEXPORT jlongArray JNICALL
Java_com_kingzcheung_xime_association_NativeOnnxEngine_nativeEncode(
    JNIEnv* env, jobject thiz, jstring text) {

    std::lock_guard<std::mutex> lock(g_onnx_mutex);

    if (!text) return nullptr;
    const std::string utf8 = CandidateUtf8(env, text);
    if (env->ExceptionCheck()) return nullptr;
    const char* utf8_text = utf8.data();
    const size_t utf8_len = utf8.size();

    // 先把 UTF-8 按字符切分成字符序列（与 Python 逐字符索引一致）
    std::vector<std::string> chars;
    {
        const char* p = utf8_text;
        const char* end = utf8_text + utf8_len;
        while (p < end) {
            unsigned char c = static_cast<unsigned char>(*p);
            int char_len;
            if ((c & 0x80) == 0) char_len = 1;
            else if ((c & 0xE0) == 0xC0) char_len = 2;
            else if ((c & 0xF0) == 0xE0) char_len = 3;
            else if ((c & 0xF8) == 0xF0) char_len = 4;
            else { chars.emplace_back(p, 1); p++; continue; }
            if (p + char_len > end) char_len = static_cast<int>(end - p);
            chars.emplace_back(p, char_len);
            p += char_len;
        }
    }

    std::vector<int64_t> ids;
    ids.push_back(g_bos_id);

    // 最长匹配优先：与 Python SimpleTokenizer.encode 一致
    size_t i = 0, n = chars.size();
    while (i < n) {
        const std::string& c = chars[i];
        bool matched = false;
        auto it = g_multi_index.find(c);
        if (it != g_multi_index.end() && n - i >= 2) {
            for (const std::string& token : it->second) {
                size_t tlen = Utf8CharCount(token);
                if (i + tlen > n) continue;
                // 拼接 chars[i..i+tlen) 与 token 比较
                std::string joined;
                joined.reserve(token.size());
                for (size_t k = i; k < i + tlen; k++) joined += chars[k];
                if (joined == token) {
                    auto vit = g_vocab.find(token);
                    ids.push_back(vit != g_vocab.end() ? vit->second : g_unk_id);
                    i += tlen;
                    matched = true;
                    break;
                }
            }
        }
        if (!matched) {
            auto vit = g_vocab.find(c);
            ids.push_back(vit != g_vocab.end() ? vit->second : g_unk_id);
            i++;
        }
    }

    jlongArray result = env->NewLongArray(static_cast<jsize>(ids.size()));
    if (!result || env->ExceptionCheck()) return nullptr;
    env->SetLongArrayRegion(result, 0, static_cast<jsize>(ids.size()), ids.data());
    if (env->ExceptionCheck()) return nullptr;
    return result;
}

extern "C"
JNIEXPORT jboolean JNICALL
Java_com_kingzcheung_xime_association_NativeOnnxEngine_nativeInitialize(
    JNIEnv* env, jobject thiz, jstring model_path) {

    std::lock_guard<std::mutex> lock(g_onnx_mutex);

    const OrtApi* api = OnnxGetApi();
    if (!api) {
        LOGE("ONNX Runtime API not available");
        return JNI_FALSE;
    }

    if (g_session) {
        LOGD("Session already initialized");
        return JNI_TRUE;
    }

    if (!model_path) return JNI_FALSE;
    const std::string modelPath = CandidateUtf8(env, model_path);
    if (env->ExceptionCheck() || modelPath.empty() || JniHasNullByte(modelPath)) {
        return JNI_FALSE;
    }
    const char* modelPathStr = modelPath.c_str();
    LOGI("Initializing ONNX Runtime with model: %s", modelPathStr);
    g_model_path = modelPath;

    OrtEnv* ort_env = OnnxGetSharedEnv();
    if (!ort_env) {
        LOGE("Failed to get shared ONNX Runtime environment");
        return JNI_FALSE;
    }

    OrtStatus* status = nullptr;

    status = api->GetAllocatorWithDefaultOptions(&g_allocator);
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

    // 线程池由共享 env 的全局线程池提供（见 onnx_env.cc），session 不再各自建线程。

    // 关闭 CPU 内存 arena，避免分配器缓存保留大量闲置内存。
    status = api->DisableCpuMemArena(session_options);
    if (status) {
        LOGE("Failed to disable CPU mem arena: %s", api->GetErrorMessage(status));
        api->ReleaseStatus(status);
        api->ReleaseSessionOptions(session_options);
        return JNI_FALSE;
    }

    // Prefer NNAPI (GPU/HW accelerator). onnxruntime partitions the graph so
    // nodes NNAPI supports run on NNAPI and the rest fall back to CPU. The CPU
    // EP is appended explicitly to guarantee the NNAPI -> CPU fallback order.
    OnnxDisableSpinning(session_options);
    OnnxTryEnableNnapi(session_options);
    OnnxTryEnableCpuFallback(session_options);

    status = api->CreateSession(ort_env, modelPathStr, session_options, &g_session);
    api->ReleaseSessionOptions(session_options);

    if (status) {
        LOGE("Failed to create session with NNAPI: %s", api->GetErrorMessage(status));
        api->ReleaseStatus(status);

        // Whole-session fallback: if NNAPI cannot build the graph, retry with a
        // CPU-only session so inference still works.
        OrtSessionOptions* cpu_options = nullptr;
        status = api->CreateSessionOptions(&cpu_options);
        if (!status) {
            OnnxDisableSpinning(cpu_options);
            OnnxTryEnableCpuFallback(cpu_options);
            status = api->CreateSession(ort_env, modelPathStr, cpu_options, &g_session);
            api->ReleaseSessionOptions(cpu_options);
        }
        if (status) {
            LOGE("Failed to create CPU-only session: %s", api->GetErrorMessage(status));
            api->ReleaseStatus(status);
            return JNI_FALSE;
        }
        LOGW("NNAPI unavailable, fell back to CPU-only execution");
    }

    LOGI("ONNX Runtime initialized successfully");
    return JNI_TRUE;
}

extern "C"
JNIEXPORT jobjectArray JNICALL
Java_com_kingzcheung_xime_association_NativeOnnxEngine_nativePredict(
    JNIEnv* env, jobject thiz, jlongArray input_ids, jint top_k) {

    std::lock_guard<std::mutex> lock(g_onnx_mutex);

    const OrtApi* api = OnnxGetApi();
    if (!api || !g_session || !input_ids || top_k <= 0) {
        LOGE("ONNX Runtime not initialized");
        return nullptr;
    }

    const jsize input_len = env->GetArrayLength(input_ids);
    if (env->ExceptionCheck() || input_len <= 0 || input_len > 64) {
        return nullptr;
    }
    jlong* input_data = env->GetLongArrayElements(input_ids, nullptr);
    if (!input_data) return nullptr;

    std::vector<int64_t> input_shape = {1, static_cast<int64_t>(input_len)};
    size_t input_shape_len = input_shape.size();

    OrtMemoryInfo* memory_info = nullptr;
    OrtStatus* status = api->CreateMemoryInfo("Cpu", OrtArenaAllocator, 0, OrtMemTypeDefault, &memory_info);
    if (status) {
        LOGE("Failed to create memory info: %s", api->GetErrorMessage(status));
        api->ReleaseStatus(status);
        env->ReleaseLongArrayElements(input_ids, input_data, JNI_ABORT);
        return nullptr;
    }

    OrtValue* input_tensor = nullptr;
    status = api->CreateTensorWithDataAsOrtValue(
        memory_info,
        input_data,
        input_len * sizeof(int64_t),
        input_shape.data(),
        input_shape_len,
        ONNX_TENSOR_ELEMENT_DATA_TYPE_INT64,
        &input_tensor
    );
    api->ReleaseMemoryInfo(memory_info);

    if (status) {
        LOGE("Failed to create input tensor: %s", api->GetErrorMessage(status));
        api->ReleaseStatus(status);
        env->ReleaseLongArrayElements(input_ids, input_data, JNI_ABORT);
        return nullptr;
    }

    const char* input_names[] = {"input_ids"};
    const char* output_names[] = {"logits"};

    OrtValue* output_tensor = nullptr;
    status = api->Run(g_session, nullptr, input_names, (const OrtValue* const*)&input_tensor, 1,
                      output_names, 1, &output_tensor);

    if (status) {
        // NNAPI/GPU path failed at runtime (e.g. device without a working NNAPI
        // driver). Fall back to a CPU-only session so inference still produces
        // results instead of crashing.
        LOGE("Run failed on NNAPI session: %s", api->GetErrorMessage(status));
        api->ReleaseStatus(status);
        status = nullptr;

        OrtSession* fallback = OnnxEnsureCpuFallbackSession(api);
        if (!fallback) {
            api->ReleaseValue(input_tensor);
            env->ReleaseLongArrayElements(input_ids, input_data, JNI_ABORT);
            return nullptr;
        }
        if (fallback) {
            if (output_tensor) {
                api->ReleaseValue(output_tensor);
                output_tensor = nullptr;
            }
            status = api->Run(fallback, nullptr, input_names, (const OrtValue* const*)&input_tensor, 1,
                              output_names, 1, &output_tensor);
            if (!status) {
                LOGD("Run succeeded on CPU fallback session");
            } else {
                LOGE("CPU fallback run failed: %s", api->GetErrorMessage(status));
            }
        }

        if (status) {
            api->ReleaseValue(input_tensor);
            api->ReleaseStatus(status);
            env->ReleaseLongArrayElements(input_ids, input_data, JNI_ABORT);
            return nullptr;
        }
    }

    api->ReleaseValue(input_tensor);
    env->ReleaseLongArrayElements(input_ids, input_data, JNI_ABORT);

    OrtTensorTypeAndShapeInfo* output_info = nullptr;
    status = api->GetTensorTypeAndShape(output_tensor, &output_info);
    if (status) {
        LOGE("Failed to get output info: %s", api->GetErrorMessage(status));
        api->ReleaseStatus(status);
        api->ReleaseValue(output_tensor);
        return nullptr;
    }

    size_t dims_count = 0;
    status = api->GetDimensionsCount(output_info, &dims_count);
    if (status) {
        LOGE("Failed to get dimensions count: %s", api->GetErrorMessage(status));
        api->ReleaseStatus(status);
        api->ReleaseTensorTypeAndShapeInfo(output_info);
        api->ReleaseValue(output_tensor);
        return nullptr;
    }

    ONNXTensorElementDataType element_type = ONNX_TENSOR_ELEMENT_DATA_TYPE_UNDEFINED;
    status = api->GetTensorElementType(output_info, &element_type);
    if (status || element_type != ONNX_TENSOR_ELEMENT_DATA_TYPE_FLOAT || dims_count != 3) {
        LOGE("Prediction model must output [batch, sequence, vocabulary]");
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

    constexpr int64_t kMaxVocabSize = 1'000'000;
    if (output_dims[0] != 1 || output_dims[1] <= 0 || output_dims[2] <= 4 ||
        output_dims[2] > kMaxVocabSize || output_dims[2] > std::numeric_limits<int>::max()) {
        LOGE("Invalid prediction output dimensions");
        api->ReleaseValue(output_tensor);
        return nullptr;
    }

    float* output_data = nullptr;
    status = api->GetTensorMutableData(output_tensor, (void**)&output_data);
    if (status || !output_data) {
        LOGE("Failed to get output data: %s", status ? api->GetErrorMessage(status) : "null");
        if (status) api->ReleaseStatus(status);
        api->ReleaseValue(output_tensor);
        return nullptr;
    }

    int64_t vocab_size = output_dims[2];
    int64_t last_pos = output_dims[1] - 1;
    if (last_pos > std::numeric_limits<int64_t>::max() / vocab_size) {
        api->ReleaseValue(output_tensor);
        return nullptr;
    }

    float* logits = output_data + last_pos * vocab_size;

    std::vector<std::pair<int, float>> scores;
    scores.reserve(static_cast<size_t>(vocab_size - 4));
    for (int64_t i = 4; i < vocab_size; i++) {
        const float score = logits[i];
        if (!std::isfinite(score)) continue;
        scores.emplace_back(static_cast<int>(i), score);
    }
    if (scores.empty()) {
        api->ReleaseValue(output_tensor);
        return nullptr;
    }

    std::sort(scores.begin(), scores.end(),
              [](const auto& a, const auto& b) { return a.second > b.second; });

    scores.resize(std::min(static_cast<size_t>(top_k), scores.size()));

    jclass string_class = env->FindClass("java/lang/String");
    if (!string_class) {
        api->ReleaseValue(output_tensor);
        return nullptr;
    }

    size_t valid_count = 0;
    for (size_t i = 0; i < scores.size(); i++) {
        int id = scores[i].first;
        if (id >= 0 && static_cast<size_t>(id) < g_id2word.size() && !g_id2word[id].empty()) {
            valid_count++;
        }
    }

    jobjectArray result = env->NewObjectArray(static_cast<jsize>(valid_count * 2), string_class, nullptr);
    env->DeleteLocalRef(string_class);
    if (!result || env->ExceptionCheck()) {
        api->ReleaseValue(output_tensor);
        return nullptr;
    }

    size_t out_idx = 0;
    for (size_t i = 0; i < scores.size(); i++) {
        int id = scores[i].first;
        if (!(id >= 0 && static_cast<size_t>(id) < g_id2word.size() && !g_id2word[id].empty())) continue;

        jstring j_word = CandidateString(env, g_id2word[id]);
        if (!j_word || env->ExceptionCheck()) {
            api->ReleaseValue(output_tensor);
            return nullptr;
        }
        env->SetObjectArrayElement(result, static_cast<jsize>(out_idx * 2), j_word);
        env->DeleteLocalRef(j_word);
        if (env->ExceptionCheck()) {
            api->ReleaseValue(output_tensor);
            return nullptr;
        }

        char score_str[32];
        snprintf(score_str, sizeof(score_str), "%f", scores[i].second);
        jstring j_score = env->NewStringUTF(score_str);
        if (!j_score || env->ExceptionCheck()) {
            api->ReleaseValue(output_tensor);
            return nullptr;
        }
        env->SetObjectArrayElement(result, static_cast<jsize>(out_idx * 2 + 1), j_score);
        env->DeleteLocalRef(j_score);
        if (env->ExceptionCheck()) {
            api->ReleaseValue(output_tensor);
            return nullptr;
        }

        out_idx++;
    }

    api->ReleaseValue(output_tensor);

    LOGD("Predicted %zu candidates", valid_count);
    return result;
}

extern "C"
JNIEXPORT void JNICALL
Java_com_kingzcheung_xime_association_NativeOnnxEngine_nativeRelease(
    JNIEnv* env, jobject thiz) {

    std::lock_guard<std::mutex> lock(g_onnx_mutex);

    const OrtApi* api = OnnxGetApi();
    if (!api) {
        LOGE("ONNX Runtime API unavailable during release");
        return;
    }

    if (g_session) {
        api->ReleaseSession(g_session);
        g_session = nullptr;
        LOGD("Session released");
    }
    if (g_cpu_fallback_session) {
        api->ReleaseSession(g_cpu_fallback_session);
        g_cpu_fallback_session = nullptr;
        LOGD("CPU fallback session released");
    }
    g_model_path.clear();
}

extern "C"
JNIEXPORT jboolean JNICALL
Java_com_kingzcheung_xime_association_NativeOnnxEngine_nativeIsInitialized(
    JNIEnv* env, jobject thiz) {
    std::lock_guard<std::mutex> lock(g_onnx_mutex);
    return g_session ? JNI_TRUE : JNI_FALSE;
}

extern "C"
JNIEXPORT void JNICALL
Java_com_kingzcheung_xime_association_NativeOnnxEngine_nativeReleaseSharedEnv(
    JNIEnv* env, jobject thiz) {
    OnnxReleaseSharedEnv();
}
