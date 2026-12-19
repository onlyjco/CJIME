#pragma once
#include <jni.h>
#include <algorithm>
#include <cstdint>
#include <string>
#include <vector>

// Self-contained UTF-8 <-> UTF-16 helpers so rime_jni and onnx/handwriting JNI
// share the exact same boundary conversion without pulling submodule headers.
inline uint32_t JniDecodeUtf8Next(const char*& p, const char* end) {
    const unsigned char c0 = static_cast<unsigned char>(*p);
    if (c0 < 0x80) {
        ++p;
        return c0;
    }
    if ((c0 & 0xE0) == 0xC0 && end - p >= 2) {
        const unsigned char c1 = static_cast<unsigned char>(p[1]);
        if ((c1 & 0xC0) == 0x80) {
            const uint32_t cp = ((c0 & 0x1Fu) << 6) | (c1 & 0x3Fu);
            if (cp >= 0x80) {
                p += 2;
                return cp;
            }
        }
    } else if ((c0 & 0xF0) == 0xE0 && end - p >= 3) {
        const unsigned char c1 = static_cast<unsigned char>(p[1]);
        const unsigned char c2 = static_cast<unsigned char>(p[2]);
        if ((c1 & 0xC0) == 0x80 && (c2 & 0xC0) == 0x80) {
            const uint32_t cp = ((c0 & 0x0Fu) << 12) | ((c1 & 0x3Fu) << 6) | (c2 & 0x3Fu);
            if (cp >= 0x800 && !(cp >= 0xD800 && cp <= 0xDFFF)) {
                p += 3;
                return cp;
            }
        }
    } else if ((c0 & 0xF8) == 0xF0 && end - p >= 4) {
        const unsigned char c1 = static_cast<unsigned char>(p[1]);
        const unsigned char c2 = static_cast<unsigned char>(p[2]);
        const unsigned char c3 = static_cast<unsigned char>(p[3]);
        if ((c1 & 0xC0) == 0x80 && (c2 & 0xC0) == 0x80 && (c3 & 0xC0) == 0x80) {
            const uint32_t cp = ((c0 & 0x07u) << 18) | ((c1 & 0x3Fu) << 12) |
                                ((c2 & 0x3Fu) << 6) | (c3 & 0x3Fu);
            if (cp >= 0x10000 && cp <= 0x10FFFF) {
                p += 4;
                return cp;
            }
        }
    }
    ++p;
    return 0xFFFD;
}

inline void JniAppendUtf8(uint32_t cp, std::string& out) {
    if (cp <= 0x7F) {
        out.push_back(static_cast<char>(cp));
    } else if (cp <= 0x7FF) {
        out.push_back(static_cast<char>(0xC0 | (cp >> 6)));
        out.push_back(static_cast<char>(0x80 | (cp & 0x3F)));
    } else if (cp <= 0xFFFF) {
        out.push_back(static_cast<char>(0xE0 | (cp >> 12)));
        out.push_back(static_cast<char>(0x80 | ((cp >> 6) & 0x3F)));
        out.push_back(static_cast<char>(0x80 | (cp & 0x3F)));
    } else {
        out.push_back(static_cast<char>(0xF0 | (cp >> 18)));
        out.push_back(static_cast<char>(0x80 | ((cp >> 12) & 0x3F)));
        out.push_back(static_cast<char>(0x80 | ((cp >> 6) & 0x3F)));
        out.push_back(static_cast<char>(0x80 | (cp & 0x3F)));
    }
}

// Rime uses standard UTF-8. JNI's *UTF functions use modified UTF-8, which
// encodes a supplementary character as two surrogate halves instead of four bytes.
inline jstring CandidateString(JNIEnv* env, const std::string& text) {
    if (std::none_of(text.begin(), text.end(), [](unsigned char c) { return !c || c >= 0xf0; }))
        return env->NewStringUTF(text.c_str());
    std::vector<jchar> chars;
    chars.reserve(text.size());
    const char* p = text.data();
    const char* end = p + text.size();
    while (p < end) {
        uint32_t cp = JniDecodeUtf8Next(p, end);
        if (cp > 0xffff) {
            cp -= 0x10000;
            chars.push_back(static_cast<jchar>(0xd800 + (cp >> 10)));
            cp = 0xdc00 + (cp & 0x3ff);
        }
        chars.push_back(static_cast<jchar>(cp));
    }
    return env->NewString(chars.data(), static_cast<jsize>(chars.size()));
}

inline std::string CandidateUtf8(JNIEnv* env, jstring text) {
    if (!text) return {};
    auto size = env->GetStringLength(text);
    auto chars = env->GetStringChars(text, nullptr);
    if (!chars) return {};
    std::string value;
    value.reserve(static_cast<size_t>(size));
    for (jsize i = 0; i < size; ++i) {
        uint32_t cp = chars[i];
        if (cp >= 0xd800 && cp <= 0xdfff) {
            if (cp <= 0xdbff && i + 1 < size && chars[i + 1] >= 0xdc00 && chars[i + 1] <= 0xdfff)
                cp = 0x10000 + ((cp - 0xd800) << 10) + (chars[++i] - 0xdc00);
            else cp = 0xfffd;
        }
        JniAppendUtf8(cp, value);
    }
    env->ReleaseStringChars(text, chars);
    return value;
}

inline bool JniHasNullByte(const std::string& s) {
    return s.find('\0') != std::string::npos;
}
