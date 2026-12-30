// Xime Rime JNI 接口
// 基于 trime 的实现

#include <rime_api.h>
#include <rime/setup.h>
#include <rime/dict/reverse_lookup_dictionary.h>
#include <rime/dict/dictionary.h>
#include <rime/dict/table.h>
#include <rime/dict/user_dictionary.h>
#include <rime/language.h>
#include <rime/ticket.h>
#include <rime/service.h>
#include <rime/schema.h>
#include <rime/config/config_data.h>
#include <rime/context.h>
#include <rime/candidate.h>
#include <rime/menu.h>
#include <rime/gear/translator_commons.h>
#include <opencc/Config.hpp>
#include <opencc/Converter.hpp>
#include "candidate_learning.h"
#include <learned_evidence.h>
#include "candidate_policy.h"
#include "candidate_pins.h"
#include "jni_text.h"
#include "pinyin_syllable_selection.h"
#include "t9_processor.h"
#include "t9_patch_utils.h"
#include "t9_digit_userdict.h"
#include "t9_suppression.h"
#include "t9_sentence_scorer.h"
#include "t9_ngram_model.h"
#include "t9_pinyin_map.h"
#include "proc_profile.h"
#include <jni.h>
namespace rime {
// cyime_rime/t9_cylm_sentence.h (in rime-static; that header needs cylm.h, not on this target's include path).
int T9CylmForget(const std::string& text, int wait_ms);
// cyime_rime/t9_script_options.cc: clears T9ResolveOnce path cache when a model is installed/removed at runtime.
void T9ClearResolvedCache();
// cyime_rime/t9_sentence_rescore.cc: personal Chinese sub-word frequency for 26-key sentence rescoring.
void T9SetPersonalWordFreqDir(const std::string& dir);
void T9NoteCommittedText(const std::string& text);
bool T9DecrementPersonalWord(const std::string& text);
bool T9ForgetPersonalWord(const std::string& text);
void T9SetTapSpatial(const std::string& encoded);
void T9SetNeighborMap(const std::string& encoded);
std::string T9GetTapSpatial();
}
#include <android/log.h>
#include <algorithm>
#include <cctype>
#include <cerrno>
#include <cstdio>
#include <cstdlib>
#include <map>
#include <memory>
#include <mutex>
#include <set>
#include <sstream>
#include <string>
#include <vector>
#include <unistd.h>  // for usleep
#include <cstring>   // for strcmp
#include <utility>   // for std::pair
#include <ctime>     // for time
#include <fcntl.h>
#include <sys/mman.h>
#include <sys/stat.h>

#define LOG_TAG "XimeRime"
#define LOGE(...) __android_log_print(ANDROID_LOG_ERROR, LOG_TAG, __VA_ARGS__)

// 打字/输入高频路径的 LOGI/LOGD 写 logcat 会产生大量格式化+IPC 开销，
// 是前台耗电偏高的主因。
// 两级控制：
//   1) 编译期：RIME_JNI_VERBOSE_LOGGING 由 CMake 按构建类型定义
//      （Debug=1, Release=0）。Release 下宏展开为空语句，零开销。
//   2) 运行时：Debug 构建保留运行时开关 g_rime_jni_verbose_logging，
//      Kotlin 可通过 nativeSetVerboseLogging 手动切换，开发时不用重编。
#ifndef RIME_JNI_VERBOSE_LOGGING
#define RIME_JNI_VERBOSE_LOGGING 0
#endif
#if RIME_JNI_VERBOSE_LOGGING == 1
static volatile bool g_rime_jni_verbose_logging = false;
#define LOGI(...) do { if (g_rime_jni_verbose_logging) __android_log_print(ANDROID_LOG_INFO, LOG_TAG, __VA_ARGS__); } while (0)
#define LOGD(...) do { if (g_rime_jni_verbose_logging) __android_log_print(ANDROID_LOG_DEBUG, LOG_TAG, __VA_ARGS__); } while (0)
#else
#define LOGI(...) ((void)0)
#define LOGD(...) ((void)0)
#endif

extern void rime_require_module_lua();
extern void rime_require_module_octagram();
extern void rime_require_module_predict();
extern void rime_require_module_t9();
extern void rime_require_module_cyime_azookey();

static void declare_librime_module_dependencies() {
  rime_require_module_lua();
  rime_require_module_octagram();
  rime_require_module_predict();
  rime_require_module_t9();
  rime_require_module_cyime_azookey();
}

struct ProcessResult {
    bool processed = false;
    std::string committedText;
    std::string inputText;
    std::string preeditText;
    std::vector<std::pair<std::string, std::string>> candidates;
    // 与 candidates 同序：该候选是用户以前打过的词（候选栏右上角标记）。
    std::vector<bool> learned;
    // 与 candidates 同序：纠错候选逐音节的“实际敲的=正确拼音”（完整整段），非纠错候选为空。
    std::vector<std::string> corrections;
    // 与 candidates 同序：候选下方小字提示是否仅展示改动音节（cyime_omission）。
    std::vector<bool> compactCorrections;
    bool isAsciiMode = false;
    bool hasNextPage = false;
    bool hasPrevPage = false;
    // T9 快照（仅 T9 会话活跃时填充）：左侧面板状态 + 首音节候选（"pinyin|len,..."）。
    // 合并进 getProcessResult 一次返回，避免 Kotlin 侧重复 JNI 取数（每键 5→3 次）。
    std::string t9PanelState;
    std::string t9SyllableOptions;
};

struct CompositionResult {
    std::string input;
    std::string preedit;
    std::string committedText;
    std::vector<std::pair<std::string, std::string>> candidates;
    std::vector<bool> learned;
    // 与 candidates 同序：纠错候选逐音节的“实际敲的=正确拼音”（完整整段），非纠错候选为空。
    std::vector<std::string> corrections;
    // 与 candidates 同序：候选下方小字提示是否仅展示改动音节（cyime_omission）。
    std::vector<bool> compactCorrections;
    bool isAsciiMode = false;
    bool hasNextPage = false;
    bool hasPrevPage = false;
};

// Rime 单例类
// Keeps the proven source positions when a revised sentence becomes a selected
// Rime segment. It also allows another range to be edited before committing.
class SentenceEditSyllabifier : public rime::PhraseSyllabifier {
public:
    explicit SentenceEditSyllabifier(rime::Spans spans) : spans_(std::move(spans)) {}
    rime::Spans Syllabify(const rime::Phrase*) override { return spans_; }
private:
    rime::Spans spans_;
};

// Rime 单例类
class Rime {
public:
    Rime() : rime(rime_get_api()) {}
    Rime(Rime const&) = delete;
    void operator=(Rime const&) = delete;

    static Rime& Instance() {
        static Rime instance;
        return instance;
    }

    void startup(const char* user_data_dir, const char* shared_data_dir, const char* app_version = nullptr) {
        if (!rime) {
            LOGE("Rime API not available");
            return;
        }

        declare_librime_module_dependencies();

        user_data_dir_ = user_data_dir;
        shared_data_dir_ = shared_data_dir;
        distribution_version_ = (app_version && app_version[0] != '\0') ? app_version : "1.0.0";
        rime::T9SetPersonalWordFreqDir(user_data_dir_);

        std::string log_dir = std::string(user_data_dir) + "/logs";
        
        RIME_STRUCT(RimeTraits, traits);
        traits.shared_data_dir = shared_data_dir;
        traits.user_data_dir = user_data_dir;
        traits.log_dir = log_dir.c_str();
        traits.min_log_level = 1;
        traits.app_name = "rime.kime";
        traits.distribution_name = "CJ输入法";
        traits.distribution_code_name = "CJIME";
        traits.distribution_version = distribution_version_.c_str();

        LOGI("Setting up Rime with shared_data_dir=%s, user_data_dir=%s, log_dir=%s", 
             shared_data_dir, user_data_dir, log_dir.c_str());
        
        rime->setup(&traits);
        LOGI("Rime setup completed");
        
        rime->initialize(&traits);
        cyime::InitializeCandidatePolicy(user_data_dir_);
        LOGI("Rime initialize completed");
        initialized_ = true;
        
        // NOTE: start_maintenance 不再在 startup 中调用。
        // 从 Kotlin 侧根据词库文件是否已存在，按需调用 startMaintenance()。
        // 避免每次切换输入法时都触发 librime 的部署流程。
    }

    Bool startMaintenance(bool full) {
        if (!rime || !initialized_) {
            LOGE("startMaintenance: rime not available");
            return false;
        }
        LOGI("Starting maintenance (full=%s)...", full ? "true" : "false");
        Bool result = rime->start_maintenance(full);
        if (!result) {
            LOGE("startMaintenance FAILED: rime->start_maintenance() returned false");
        }
        return result;
    }

    bool createSession() {
        if (!rime || !initialized_) return false;
        if (session_id_ != 0) {
            releaseSessionBoundState();
            rime->destroy_session(session_id_);
            session_id_ = 0;
        }
        session_id_ = rime->create_session();
        if (session_id_ != 0) {
            LOGI("Session created: %lu", (unsigned long)session_id_);
            ensureCandidateComments();
            attachCommitObserver();
            // 会话重建后的初始 Schema 可能读到部署产物里的旧 page_size
            //（方案自带/第三方为 PC 默认 5），重新对齐到 app 覆盖值
            reapplyPageSizeIfNeeded();
        } else {
            LOGD("Session creation failed (engine may be maintaining)");
        }
        return session_id_ != 0;
    }

    bool hasSession() {
        return session_id_ != 0;
    }

    bool isMaintaining() {
        if (!rime || !initialized_) return false;
        // librime API 使用 is_maintenance_mode
        return rime->is_maintenance_mode();
    }

    std::string getCurrentSchema() {
        if (!rime || !session_id_) return "";
        
        // get_current_schema 需要 buffer 和 buffer_size 参数
        char buffer[256];
        if (rime->get_current_schema(session_id_, buffer, sizeof(buffer))) {
            return std::string(buffer);
        }
        return "";
    }

    bool processKey(int keycode, int mask) {
        if (!rime || !session_id_) {
            LOGE("processKey: rime or session not available");
            return false;
        }
        LOGD("processKey: keycode=%d, mask=%d", keycode, mask);
        ensureCandidateComments();
        // Stop obsolete inference before decoding the next soft-key edit,
        // rather than letting it compete until the new candidate batch exists.
        if (mask == 0 && ((keycode >= '2' && keycode <= '9') || keycode == 0xff08))
            rime::T9CancelSentenceScores();
        if (mask == 0 && keycode == 0xff08 && handleConfirmedSentenceEditBackspace()) {
            LOGD("processKey: handled confirmed sentence edit backspace");
            return true;
        }
        bool result = rime->process_key(session_id_, keycode, mask);
        LOGD("processKey result: %d", result);
        return result;
    }

    ProcessResult processKeyAndGetResult(int keycode, int mask) {
        ProcessResult result;
        result.processed = false;
        result.isAsciiMode = false;
        result.hasNextPage = false;
        result.hasPrevPage = false;

        if (!rime || !session_id_) {
            LOGE("processKeyAndGetResult: rime or session not available");
            return result;
        }

        ensureCandidateComments();
        if (mask == 0 && keycode == 0xff08 && handleConfirmedSentenceEditBackspace()) {
            result.processed = true;
            readCurrentState(result);
            return result;
        }
        rime::proc_profile::Reset();
        result.processed = rime->process_key(session_id_, keycode, mask);
        readCurrentState(result);
        return result;
    }

    // Both the legacy key entry and the batched key/snapshot entry must request
    // annotations before decoding. UI visibility never changes engine output.
    void ensureCandidateComments() {
        if (!rime->get_option(session_id_, "_cyime_candidate_comments")) {
            rime->set_option(session_id_, "_cyime_candidate_comments", true);
        }
        // Incognito is a transient option: a recreated session must regain it here too.
        if ((rime->get_option(session_id_, "_cyime_incognito") != 0) != incognito_) {
            rime->set_option(session_id_, "_cyime_incognito", incognito_ ? True : False);
        }
        syncAuxAuto();
    }

    // 句中直接辅助码（双拼/全拼开关默认关）：形码表放进上下文属性 cyime_aux_auto，
    // 会话重建或切方案后自动补上；关掉时传空串。
    void syncAuxAuto() {
        if (aux_auto_table_.empty() && !aux_auto_dirty_) return;
        if (!rime || !session_id_) return;
        auto session = rime::Service::instance().GetSession(static_cast<rime::SessionId>(session_id_));
        if (!session || !session->context()) return;
        auto ctx = session->context();
        const std::string& current = ctx->get_property("cyime_aux_auto");
        if (current.size() != aux_auto_table_.size() || (aux_auto_dirty_ && current != aux_auto_table_)) {
            ctx->set_property("cyime_aux_auto", aux_auto_table_);
        }
        aux_auto_dirty_ = false;
    }

    void setAuxAuto(std::string table) {
        if (table == aux_auto_table_) return;
        aux_auto_table_ = std::move(table);
        aux_auto_dirty_ = true;
        syncAuxAuto();
    }

    void setIncognito(bool on) {
        incognito_ = on;
        if (rime && session_id_) rime->set_option(session_id_, "_cyime_incognito", on ? True : False);
    }

    ProcessResult readResult(bool processed) {
        ProcessResult result;
        result.processed = processed;
        result.isAsciiMode = false;
        result.hasNextPage = false;
        result.hasPrevPage = false;
        if (!rime || !session_id_) {
            LOGE("readResult: rime or session not available");
            return result;
        }
        readCurrentState(result);
        return result;
    }

    void readCurrentState(ProcessResult& result) {
        rime::proc_profile::ScopedTimer _rd_timer(rime::proc_profile::kReadState);
        RIME_STRUCT(RimeCommit, commit);
        if (rime->get_commit(session_id_, &commit)) {
            result.committedText = commit.text ? commit.text : "";
            rime->free_commit(&commit);
            if (!incognito_ && !result.committedText.empty()) {
                rime::T9NoteCommittedText(result.committedText);
            }
        }

    RIME_STRUCT(RimeContext, context);
    if (rime->get_context(session_id_, &context)) {
        const char* input = rime->get_input(session_id_);
        result.inputText = input ? input : "";
        result.preeditText = context.composition.preedit ?
            context.composition.preedit : "";
        if (const auto formattedPreedit = formatConfirmedSentenceEditPreedit(result.preeditText);
            !formattedPreedit.empty()) {
            result.preeditText = formattedPreedit;
        }
        LOGI("readCurrentState: input='%s' preedit='%s' num_candidates=%d", result.inputText.c_str(), result.preeditText.c_str(), context.menu.num_candidates);
        if (context.menu.num_candidates > 0) {
            const auto continuationPrefix = (context.menu.page_no == 0)
                ? confirmedSentenceEditContinuationPrefix()
                : std::string();
            for (int i = 0; i < context.menu.num_candidates; ++i) {
                const char* text = context.menu.candidates[i].text;
                const char* comment = context.menu.candidates[i].comment;
                LOGI("Candidate[%d]: text='%s' comment='%s'", i, text ? text : "", comment ? comment : "");
                std::string display = text ? text : "";
                if (i == 0 && !continuationPrefix.empty() && !display.empty()) {
                    display = continuationPrefix + display;
                }
                result.candidates.push_back(std::make_pair(
                    std::move(display),
                    comment ? comment : ""
                ));
            }
            {
                rime::proc_profile::ScopedTimer _lr_timer(rime::proc_profile::kLearned);
                result.learned = learnedMarks(context.menu.page_no * context.menu.page_size, context.menu.num_candidates);
            }
            fillCorrectionMarks(context.menu.page_no * context.menu.page_size, context.menu.num_candidates,
                                &result.corrections, &result.compactCorrections);
            if (!continuationPrefix.empty() && !result.corrections.empty()) {
                result.corrections[0].clear();
                result.compactCorrections[0] = false;
            }
        }
        result.hasNextPage = !context.menu.is_last_page;
        result.hasPrevPage = context.menu.page_no > 0;
        rime->free_context(&context);
    } else {
        const char* input = rime->get_input(session_id_);
        result.inputText = input ? input : "";
        result.preeditText = "";
    }

        RIME_STRUCT(RimeStatus, status);
        if (rime->get_status(session_id_, &status)) {
            result.isAsciiMode = status.is_ascii_mode;
            rime->free_status(&status);
        }

        // ── T9 快照（一次 JNI 返回左栏状态 + 首音节候选）──
        // 仅在 T9 处理器活跃时填充；非 T9 场景保持空字符串，Kotlin 侧用默认值兜底。
        rime::T9Processor* t9proc = rime::T9ProcessorRequire();
        if (t9proc) {
            result.t9PanelState = t9proc->GetLeftPanelState();
            // 从面板状态解析当前数字段（第 5 段，已内含分词键锁定/unassigned/选择回退），
            // 为空时回退到 input 中的纯数字（无分隔符的常规输入）。
            std::string panelDigits;
            {
                const std::string& s = result.t9PanelState;
                size_t p = 0;
                for (int i = 0; i < 4 && p != std::string::npos; ++i) {
                    p = s.find(';', p + 1);
                }
                if (p != std::string::npos) {
                    size_t end = s.find(';', p + 1);
                    panelDigits = s.substr(p + 1, end - p - 1);
                }
            }
            if (panelDigits.empty()) {
                for (char c : result.inputText) {
                    if (c >= '0' && c <= '9') panelDigits += c;
                }
            }
            result.t9SyllableOptions = t9FirstSyllableOptionsJoined(
                t9proc, panelDigits, 20, result.t9PanelState, &result.candidates);
        }
    }

    std::string t9FirstSyllableOptionsJoined(
        rime::T9Processor* t9proc,
        const std::string& panelDigits,
        int maxResults,
        const std::string& panelState,
        const std::vector<std::pair<std::string, std::string>>* knownCandidates
    ) {
        if (!t9proc) return "";
        std::vector<std::string> options;
        t9proc->GetFirstSyllableOptions(panelDigits, maxResults, options);
        if (!panelDigits.empty() && panelState.rfind("INPUT;", 0) == 0) {
            std::vector<std::pair<std::string, std::string>> fetched;
            const auto* cands = knownCandidates;
            if (!cands && rime && session_id_) {
                RIME_STRUCT(RimeContext, ctx);
                if (rime->get_context(session_id_, &ctx)) {
                    for (int i = 0; i < ctx.menu.num_candidates; ++i) {
                        fetched.emplace_back(
                            ctx.menu.candidates[i].text ? ctx.menu.candidates[i].text : "",
                            ctx.menu.candidates[i].comment ? ctx.menu.candidates[i].comment : "");
                    }
                    rime->free_context(&ctx);
                }
                cands = &fetched;
            }
            if (cands && !cands->empty()) {
                static const std::set<std::string> kValidSyllables(
                    rime::T9PinyinMap::PinyinList().begin(), rime::T9PinyinMap::PinyinList().end());
                auto option_len = [](const std::string& item) -> size_t {
                    const size_t bar = item.find('|');
                    return bar == std::string::npos ? 0 : static_cast<size_t>(std::atoi(item.c_str() + bar + 1));
                };
                auto has_pinyin = [&](const std::string& py) {
                    const std::string prefix = py + "|";
                    return std::any_of(options.begin(), options.end(), [&](const std::string& item) {
                        return item.compare(0, prefix.size(), prefix) == 0;
                    });
                };
                const size_t limit = std::min<size_t>(cands->size(), 10);
                for (size_t ci = 0; ci < limit; ++ci) {
                    const std::string norm = rime::NormalizePinyinComment((*cands)[ci].second);
                    if (norm.empty()) continue;
                    const size_t sp = norm.find(' ');
                    const std::string first_py = sp == std::string::npos ? norm : norm.substr(0, sp);
                    if (first_py.empty() || !kValidSyllables.count(first_py) || has_pinyin(first_py)) continue;
                    const auto code = rime::T9PinyinMap::Instance().PinyinToDigitCode(first_py);
                    if (!code || code->empty() || code->size() > panelDigits.size()) continue;
                    const std::string entry = first_py + "|" + std::to_string(code->size());
                    auto pos = ci == 0 ? options.begin()
                        : std::find_if(options.begin(), options.end(), [&](const std::string& item) {
                              return option_len(item) < code->size();
                          });
                    options.insert(pos, entry);
                }
            }
        }
        std::string joined;
        for (size_t i = 0; i < options.size(); ++i) {
            if (i > 0) joined += ",";
            joined += options[i];
        }
        return joined;
    }

    std::string conversionPreview() {
        if (!rime || !session_id_) return "";
        RIME_STRUCT(RimeContext, context);
        if (!rime->get_context(session_id_, &context)) return "";
        std::string text = context.commit_text_preview ? context.commit_text_preview : "";
        rime->free_context(&context);
        return text;
    }

    bool highlightCandidate(int index) {
        return rime && session_id_ && index >= 0 && rime->highlight_candidate(session_id_, index);
    }

    bool saveClearUndo() {
        discardClearUndo();
        auto session = rime::Service::instance().GetSession(static_cast<rime::SessionId>(session_id_));
        if (!session || !session->context()) return false;
        auto ctx = session->context();
        auto t9 = rime::T9ProcessorRequire();
        if (ctx->input().empty() && !t9) return false;
        if (t9) t9->SaveClearUndo();
        clear_undo_ = ClearUndo{session_id_, getCurrentSchema(), ctx->input(), ctx->caret_pos(),
                                ctx->composition(), t9};
        return true;
    }

    bool restoreClearUndo() {
        if (!clear_undo_ || clear_undo_->session != session_id_ || clear_undo_->schema != getCurrentSchema()) return false;
        auto session = rime::Service::instance().GetSession(static_cast<rime::SessionId>(session_id_));
        if (!session || !session->context() || !session->context()->input().empty() ||
            (clear_undo_->t9 && rime::T9ProcessorRequire() != clear_undo_->t9)) return false;
        auto saved = std::move(*clear_undo_);
        clear_undo_.reset();
        auto ctx = session->context();
        ctx->set_input(saved.input);
        ctx->set_composition(std::move(saved.composition));
        ctx->set_caret_pos(saved.caret);
        return !saved.t9 || saved.t9->RestoreClearUndo();
    }

    void discardClearUndo() {
        if (clear_undo_ && clear_undo_->t9 && rime::T9ProcessorRequire() == clear_undo_->t9)
            clear_undo_->t9->DiscardClearUndo();
        clear_undo_.reset();
    }

    // 切换方案或销毁会话/引擎前释放绑定在旧会话（T9Processor*、词典迭代器）上的组合快照，防止悬垂析构崩溃。
    void releaseSessionBoundState() {
        discardClearUndo();
        commit_observer_conn_.disconnect();
        has_last_commit_entry_ = false;
    }

    static bool parseSizeT(const std::string& tok, size_t* out) {
        if (tok.empty()) return false;
        size_t val = 0;
        for (char ch : tok) {
            if (ch < '0' || ch > '9') return false;
            val = val * 10 + static_cast<size_t>(ch - '0');
        }
        *out = val;
        return true;
    }

    static bool utf16ByteOffsets(const std::string& text, std::vector<size_t>* offsets) {
        offsets->clear();
        offsets->push_back(0);
        for (size_t i = 0; i < text.size();) {
            const auto c = static_cast<unsigned char>(text[i]);
            if (c < 0x80) {
                i += 1;
            } else if ((c & 0xe0) == 0xc0 && i + 1 < text.size() &&
                       (static_cast<unsigned char>(text[i + 1]) & 0xc0) == 0x80) {
                i += 2;
            } else if ((c & 0xf0) == 0xe0 && i + 2 < text.size() &&
                       (static_cast<unsigned char>(text[i + 1]) & 0xc0) == 0x80 &&
                       (static_cast<unsigned char>(text[i + 2]) & 0xc0) == 0x80) {
                i += 3;
            } else {
                return false;
            }
            offsets->push_back(i);
        }
        return true;
    }

    static bool isPureCjkUtf8(const std::string& text, size_t* outChars) {
        size_t chars = 0;
        for (size_t i = 0; i < text.size();) {
            const auto c = static_cast<unsigned char>(text[i]);
            if (c < 0xe4 || c > 0xe9 || i + 2 >= text.size() ||
                (static_cast<unsigned char>(text[i + 1]) & 0xc0) != 0x80 ||
                (static_cast<unsigned char>(text[i + 2]) & 0xc0) != 0x80) return false;
            i += 3;
            ++chars;
        }
        if (outChars) *outChars = chars;
        return chars > 0;
    }

    static bool isPrintableAsciiToken(const std::string& text) {
        if (text.empty()) return false;
        for (unsigned char c : text) {
            if (c < 0x21 || c > 0x7e) return false;
        }
        return true;
    }

    void resolveChinesePieceBounds(const rime::Context* sourceCtx, const std::string& schema,
                                   const std::string& rawPiece, const std::string& textPiece,
                                   size_t rawOffset, std::vector<size_t>* outBounds) {
        std::vector<size_t> textOffs;
        if (!utf16ByteOffsets(textPiece, &textOffs) || textOffs.size() < 2) return;
        const size_t charCount = textOffs.size() - 1;
        size_t leadSeps = 0;
        while (leadSeps < rawPiece.size() && rawPiece[leadSeps] == '\'') ++leadSeps;
        size_t trimmedEnd = rawPiece.size();
        while (trimmedEnd > leadSeps && rawPiece[trimmedEnd - 1] == '\'') --trimmedEnd;
        const std::string trimmed = rawPiece.substr(leadSeps, trimmedEnd - leadSeps);
        bool resolved = false;
        if (rime && !schema.empty() && !trimmed.empty()) {
            const auto id = rime->create_session();
            if (id) {
                struct Guard { RimeApi* api; RimeSessionId id; ~Guard() { api->destroy_session(id); } } guard{rime, id};
                if (rime->select_schema(id, schema.c_str())) {
                    auto isolated = rime::Service::instance().GetSession(static_cast<rime::SessionId>(id));
                    if (isolated && isolated->context()) {
                        auto ictx = isolated->context();
                        for (const auto& option : sourceCtx->options()) ictx->set_option(option.first, option.second);
                        ictx->set_option("cyime_mixed_input", false);
                        ictx->set_input(trimmed);
                        if (!ictx->composition().empty() && ictx->composition().back().menu) {
                            auto menu = ictx->composition().back().menu;
                            menu->Prepare(16);
                            rime::an<rime::Phrase> best;
                            for (size_t i = 0; i < menu->candidate_count(); ++i) {
                                auto cand = menu->GetCandidateAt(i);
                                if (!cand) continue;
                                auto p = rime::As<rime::Phrase>(rime::Candidate::GetGenuineCandidate(cand));
                                if (!p || !p->is_exact_match() || p->start() != 0 || p->end() != trimmed.size()) continue;
                                const auto sp = p->spans();
                                if (sp.Count() != charCount || sp.start() != 0 || sp.end() != trimmed.size()) continue;
                                if (p->text() == textPiece) { best = p; break; }
                                if (!best) best = p;
                            }
                            if (best) {
                                const auto sp = best->spans();
                                size_t off = 0;
                                std::vector<size_t> temp;
                                temp.reserve(charCount);
                                bool ok = true;
                                for (size_t i = 0; i < charCount; ++i) {
                                    const auto nxt = sp.NextStop(off);
                                    if (nxt <= off || nxt > trimmed.size()) { ok = false; break; }
                                    const size_t mapped = (i + 1 == charCount) ? rawPiece.size() : (leadSeps + nxt);
                                    temp.push_back(rawOffset + mapped);
                                    off = nxt;
                                }
                                if (ok && off == trimmed.size()) {
                                    outBounds->insert(outBounds->end(), temp.begin(), temp.end());
                                    resolved = true;
                                }
                            }
                        }
                    }
                }
            }
        }
        if (!resolved) {
            if (!trimmed.empty()) {
                for (size_t i = 1; i <= charCount; ++i) {
                    const size_t mapped = (i == charCount) ? rawPiece.size() : (leadSeps + (i * trimmed.size()) / charCount);
                    outBounds->push_back(rawOffset + mapped);
                }
            } else {
                for (size_t i = 1; i <= charCount; ++i) {
                    outBounds->push_back(rawOffset + (i * rawPiece.size()) / charCount);
                }
            }
        }
    }

    std::vector<std::string> mixedSentenceEditSnapshot(const rime::Context* ctx, const rime::an<rime::Candidate>& candidate) {
        const auto& input = ctx->input();
        const auto& text = candidate->text();
        std::vector<size_t> textOffs;
        if (!utf16ByteOffsets(text, &textOffs) || textOffs.size() < 3) return {};
        const size_t totalChars = textOffs.size() - 1;
        const auto meta = (candidate->type() == "cyime_mixed_edit")
            ? ctx->get_property("cyime_mixed_edit_meta")
            : ctx->get_property("cyime_mixed_meta");
        const auto header = input + "\x1d";
        if (meta.size() <= header.size() || meta.compare(0, header.size(), header) != 0) return {};
        const auto targetPrefix = text + "\x1e";
        std::string spec;
        size_t pos = header.size();
        while (pos <= meta.size()) {
            const auto sep = meta.find('\x1c', pos);
            const auto entry = (sep == std::string::npos) ? meta.substr(pos) : meta.substr(pos, sep - pos);
            if (entry.size() > targetPrefix.size() && entry.compare(0, targetPrefix.size(), targetPrefix) == 0) {
                spec = entry.substr(targetPrefix.size());
                break;
            }
            if (sep == std::string::npos) break;
            pos = sep + 1;
        }
        if (spec.empty()) return {};

        std::vector<size_t> bounds;
        if (spec.size() > 2 && spec[0] == 'b' && spec[1] == ':') {
            size_t p = 2;
            while (p <= spec.size()) {
                const auto comma = spec.find(',', p);
                const auto tok = (comma == std::string::npos) ? spec.substr(p) : spec.substr(p, comma - p);
                size_t val = 0;
                if (!parseSizeT(tok, &val) || val > input.size()) return {};
                if (!bounds.empty() && val < bounds.back()) return {};
                bounds.push_back(val);
                if (comma == std::string::npos) break;
                p = comma + 1;
            }
            if (bounds.size() != totalChars + 1 || bounds.front() != 0 || bounds.back() != input.size()) return {};
        } else {
            struct Part { char kind; size_t rawLen; size_t textLen; };
            std::vector<Part> parts;
            size_t sumRaw = 0, sumText = 0;
            size_t p = 0;
            while (p <= spec.size()) {
                const auto comma = spec.find(',', p);
                const auto tok = (comma == std::string::npos) ? spec.substr(p) : spec.substr(p, comma - p);
                const auto c1 = tok.find(':');
                const auto c2 = (c1 == std::string::npos) ? std::string::npos : tok.find(':', c1 + 1);
                if (c1 != 1 || c2 == std::string::npos) return {};
                const char kind = tok[0];
                if (kind != 'p' && kind != 'e') return {};
                size_t rawLen = 0, textLen = 0;
                if (!parseSizeT(tok.substr(c1 + 1, c2 - c1 - 1), &rawLen) ||
                    !parseSizeT(tok.substr(c2 + 1), &textLen) || rawLen == 0 || textLen == 0) return {};
                parts.push_back({kind, rawLen, textLen});
                sumRaw += rawLen;
                sumText += textLen;
                if (comma == std::string::npos) break;
                p = comma + 1;
            }
            if (sumRaw != input.size() || sumText != text.size()) return {};
            const auto schema = getCurrentSchema();
            bounds.reserve(totalChars + 1);
            bounds.push_back(0);
            size_t rawOff = 0, textOff = 0;
            for (const auto& part : parts) {
                const auto rawSub = input.substr(rawOff, part.rawLen);
                const auto textSub = text.substr(textOff, part.textLen);
                if (part.kind == 'p') {
                    resolveChinesePieceBounds(ctx, schema, rawSub, textSub, rawOff, &bounds);
                } else {
                    std::vector<size_t> subOffs;
                    if (!utf16ByteOffsets(textSub, &subOffs) || subOffs.size() < 2) return {};
                    const size_t m = subOffs.size() - 1;
                    if (m == part.rawLen) {
                        for (size_t i = 1; i <= m; ++i) bounds.push_back(rawOff + i);
                    } else {
                        std::vector<size_t> aligned;
                        aligned.reserve(m);
                        size_t r = 0;
                        bool allMatched = true;
                        for (size_t i = 0; i < m; ++i) {
                            const size_t b0 = subOffs[i];
                            const size_t b1 = subOffs[i + 1];
                            if (b1 - b0 == 1) {
                                const unsigned char tc = static_cast<unsigned char>(textSub[b0]);
                                const unsigned char tl = (tc >= 'A' && tc <= 'Z')
                                    ? static_cast<unsigned char>(tc - 'A' + 'a') : tc;
                                if (r < part.rawLen) {
                                    const unsigned char rc = static_cast<unsigned char>(rawSub[r]);
                                    const unsigned char rl = (rc >= 'A' && rc <= 'Z')
                                        ? static_cast<unsigned char>(rc - 'A' + 'a') : rc;
                                    if (tl == rl) {
                                        ++r;
                                        aligned.push_back(rawOff + r);
                                        continue;
                                    }
                                }
                                if (tc == '\'' || tc == '-' || tc == ' ') {
                                    aligned.push_back(rawOff + r);
                                    continue;
                                }
                            }
                            allMatched = false;
                            break;
                        }
                        if (allMatched && r == part.rawLen) {
                            bounds.insert(bounds.end(), aligned.begin(), aligned.end());
                        } else {
                            for (size_t i = 1; i <= m; ++i) {
                                bounds.push_back(rawOff + (i * part.rawLen) / m);
                            }
                        }
                    }
                }
                rawOff += part.rawLen;
                textOff += part.textLen;
            }
            if (bounds.size() != totalChars + 1 || bounds.back() != input.size()) return {};
        }

        std::vector<std::string> result;
        result.reserve(bounds.size() + 2);
        result.push_back(input);
        result.push_back(text);
        for (size_t b : bounds) result.push_back(std::to_string(b));
        return result;
    }

    // 从局部修改续写产生的多段组合（comp[0] 为 cyime_sentence_edit/cyime_mixed_edit，后面挂续写段）
    // 中提取整句合并快照，供 sentenceEditSnapshot 与 applySentenceEdit 复用以支持二次整句局部修改。
    bool extractMultiSegmentSentenceEdit(
        rime::Context* ctx,
        std::string* outSentence,
        std::vector<size_t>* outBounds,
        rime::DictEntry* outMergedEntry,
        const rime::Language** outLanguage,
        bool* outAllPureCjk
    ) {
        if (!ctx) return false;
        const auto& comp = ctx->composition();
        size_t activeCount = comp.size();
        if (activeCount >= 2 && comp.back().start == comp.back().end) --activeCount;
        if (activeCount < 2) return false;
        if (comp.front().start != 0 || !isConfirmedSentenceEditSegment(comp.front())) return false;
        const std::string& input = ctx->input();
        if (comp[activeCount - 1].end != input.size()) return false;

        std::string fullSentence;
        std::vector<size_t> allBounds{0};
        rime::DictEntry mergedEntry;
        const rime::Language* mergedLanguage = nullptr;
        bool allPureCjk = true;
        size_t expectedStart = 0;

        for (size_t i = 0; i < activeCount; ++i) {
            const auto& seg = comp[i];
            if (seg.start != expectedStart || seg.end <= seg.start) return false;
            expectedStart = seg.end;
            rime::an<rime::Candidate> cand;
            if (i + 1 < activeCount) {
                if (seg.status < rime::Segment::kSelected) return false;
                cand = seg.GetSelectedCandidate();
            } else {
                if (!seg.menu) return false;
                cand = seg.menu->GetCandidateAt(0);
            }
            if (!cand || cand->text().empty()) return false;

            const bool isMixedCand = cand->type() == "mixed" || cand->type() == "cyime_mixed_edit";
            auto phrase = isMixedCand ? nullptr : rime::As<rime::Phrase>(rime::Candidate::GetGenuineCandidate(cand));
            size_t cjkChars = 0;
            bool handledAsPhrase = false;
            if (phrase && phrase->is_exact_match() && phrase->text() == cand->text() &&
                phrase->language() && isPureCjkUtf8(phrase->text(), &cjkChars) && cjkChars >= 1) {
                const auto spans = phrase->spans();
                if (spans.Count() == cjkChars && phrase->code().size() == cjkChars &&
                    spans.start() == seg.start && spans.end() == seg.end) {
                    std::vector<size_t> segBounds;
                    segBounds.reserve(cjkChars);
                    size_t off = seg.start;
                    bool ok = true;
                    for (size_t k = 0; k < cjkChars; ++k) {
                        const size_t nxt = spans.NextStop(off);
                        if (nxt <= off || nxt > seg.end) { ok = false; break; }
                        segBounds.push_back(nxt);
                        off = nxt;
                    }
                    if (ok && off == seg.end) {
                        fullSentence += phrase->text();
                        allBounds.insert(allBounds.end(), segBounds.begin(), segBounds.end());
                        if (!mergedLanguage) mergedLanguage = phrase->language();
                        mergedEntry.code.insert(mergedEntry.code.end(), phrase->code().begin(), phrase->code().end());
                        handledAsPhrase = true;
                    }
                }
            }
            if (!handledAsPhrase) {
                allPureCjk = false;
                const std::string segText = cand->text();
                std::vector<size_t> textOffs;
                if (!utf16ByteOffsets(segText, &textOffs) || textOffs.size() < 2) return false;
                const size_t segChars = textOffs.size() - 1;
                bool resolvedMixed = false;
                if (i == 0 && cand->type() == "cyime_mixed_edit") {
                    const std::string segInput = input.substr(0, seg.end);
                    const auto meta = ctx->get_property("cyime_mixed_edit_meta");
                    const auto header = segInput + "\x1d";
                    if (meta.size() > header.size() && meta.compare(0, header.size(), header) == 0) {
                        const auto targetPrefix = segText + "\x1e";
                        std::string spec;
                        size_t pos = header.size();
                        while (pos <= meta.size()) {
                            const auto sep = meta.find('\x1c', pos);
                            const auto entry = (sep == std::string::npos) ? meta.substr(pos) : meta.substr(pos, sep - pos);
                            if (entry.size() > targetPrefix.size() && entry.compare(0, targetPrefix.size(), targetPrefix) == 0) {
                                spec = entry.substr(targetPrefix.size());
                                break;
                            }
                            if (sep == std::string::npos) break;
                            pos = sep + 1;
                        }
                        if (spec.size() > 2 && spec[0] == 'b' && spec[1] == ':') {
                            std::vector<size_t> parsed;
                            size_t p = 2;
                            bool ok = true;
                            while (p <= spec.size()) {
                                const auto comma = spec.find(',', p);
                                const auto tok = (comma == std::string::npos) ? spec.substr(p) : spec.substr(p, comma - p);
                                size_t val = 0;
                                if (!parseSizeT(tok, &val) || val > seg.end) { ok = false; break; }
                                parsed.push_back(val);
                                if (comma == std::string::npos) break;
                                p = comma + 1;
                            }
                            if (ok && parsed.size() == segChars + 1 && parsed.front() == 0 && parsed.back() == seg.end) {
                                allBounds.insert(allBounds.end(), parsed.begin() + 1, parsed.end());
                                resolvedMixed = true;
                            }
                        }
                    }
                }
                if (!resolvedMixed) {
                    size_t segCjk = 0;
                    if (isPureCjkUtf8(segText, &segCjk) && segCjk == segChars) {
                        resolveChinesePieceBounds(ctx, getCurrentSchema(),
                            input.substr(seg.start, seg.end - seg.start), segText, seg.start, &allBounds);
                    } else {
                        for (size_t k = 1; k <= segChars; ++k) {
                            allBounds.push_back(seg.start + (k * (seg.end - seg.start)) / segChars);
                        }
                    }
                }
                fullSentence += segText;
            }
        }
        if (allBounds.size() < 3 || allBounds.back() != input.size()) return false;
        mergedEntry.text = fullSentence;
        if (outSentence) *outSentence = std::move(fullSentence);
        if (outBounds) *outBounds = std::move(allBounds);
        if (outMergedEntry) *outMergedEntry = std::move(mergedEntry);
        if (outLanguage) *outLanguage = mergedLanguage;
        if (outAllPureCjk) *outAllPureCjk = allPureCjk;
        return true;
    }

    // Editable suffix only: confirmed segments stay owned by Rime and are never replayed.
    // Only expose mappings which Rime can prove: one BMP Chinese character for
    // each exact syllable of the complete first candidate, a cyime_mixed candidate
    // with exact per-piece metadata, or a multi-segment continuation after a confirmed sentence edit.
    std::vector<std::string> sentenceEditSnapshot() {
        if (!rime || !session_id_ || rime::T9ProcessorRequire()) return {};
        auto session = rime::Service::instance().GetSession(static_cast<rime::SessionId>(session_id_));
        if (!session || !session->context()) return {};
        auto ctx = session->context();
        const auto& composition = ctx->composition();
        size_t activeCount = composition.size();
        if (activeCount >= 2 && composition.back().start == composition.back().end) --activeCount;
        if (activeCount >= 2 && composition.front().start == 0 && isConfirmedSentenceEditSegment(composition.front())) {
            std::string fullSentence;
            std::vector<size_t> allBounds;
            if (!extractMultiSegmentSentenceEdit(ctx, &fullSentence, &allBounds, nullptr, nullptr, nullptr)) return {};
            std::vector<std::string> result;
            result.reserve(allBounds.size() + 2);
            result.push_back(ctx->input());
            result.push_back(std::move(fullSentence));
            for (size_t b : allBounds) result.push_back(std::to_string(b));
            return result;
        }
        if (composition.size() != 1) return {};
        const auto& segment = composition.back();
        if (!segment.menu || segment.start != 0 || segment.end != ctx->input().size()) return {};
        auto candidate = segment.menu->GetCandidateAt(0);
        if (!candidate) return {};
        const bool isMixedEdit = candidate->type() == "mixed" || candidate->type() == "cyime_mixed_edit";
        if (composition.GetConfirmedPosition() != 0 && candidate->type() != "cyime_sentence_edit" &&
            candidate->type() != "cyime_mixed_edit") return {};
        if (isMixedEdit) return mixedSentenceEditSnapshot(ctx, candidate);
        auto phrase = rime::As<rime::Phrase>(rime::Candidate::GetGenuineCandidate(candidate));
        if (!phrase || !phrase->is_exact_match() || phrase->text() != candidate->text()) return {};
        const auto& text = phrase->text();
        size_t characters = 0;
        for (size_t i = 0; i < text.size();) {
            const auto c = static_cast<unsigned char>(text[i]);
            if (c < 0xe4 || c > 0xe9 || i + 2 >= text.size() ||
                (static_cast<unsigned char>(text[i + 1]) & 0xc0) != 0x80 ||
                (static_cast<unsigned char>(text[i + 2]) & 0xc0) != 0x80) return {};
            i += 3;
            ++characters;
        }
        auto spans = phrase->spans();
        if (characters < 2 || spans.Count() != characters || phrase->code().size() != characters ||
            spans.start() != 0 || spans.end() != ctx->input().size()) return {};
        std::vector<std::string> result{ctx->input(), text, "0"};
        size_t offset = 0;
        for (size_t i = 0; i < characters; ++i) {
            const auto next = spans.NextStop(offset);
            if (next <= offset || next > ctx->input().size()) return {};
            result.push_back(std::to_string(next));
            offset = next;
        }
        return result;
    }

    std::vector<std::string> sentenceEditCandidates(const std::string& code, const std::vector<int>& selections,
                                                    int originalBegin, int originalEnd) {
        if (!rime || !session_id_ || code.empty() || rime::T9ProcessorRequire()) return {};
        auto source = rime::Service::instance().GetSession(static_cast<rime::SessionId>(session_id_));
        if (!source || !source->context()) return {};
        const auto schema = getCurrentSchema();
        if (schema.empty()) return {};
        const auto id = rime->create_session();
        if (!id) return {};
        struct Guard { RimeApi* api; RimeSessionId id; ~Guard() { api->destroy_session(id); } } guard{rime, id};
        if (!rime->select_schema(id, schema.c_str())) return {};
        auto isolated = rime::Service::instance().GetSession(static_cast<rime::SessionId>(id));
        if (!isolated || !isolated->context()) return {};
        auto ctx = isolated->context();
        for (const auto& option : source->context()->options()) ctx->set_option(option.first, option.second);
        for (const auto& property : source->context()->properties()) ctx->set_property(property.first, property.second);
        ctx->set_property(cyime::pinyin_selection::kProperty, "");
        ctx->set_property(cyime::pinyin_selection::kAppliedProperty, "");
        ctx->set_property(cyime::pinyin_selection::kAllowAbbreviationProperty, "1");
        ctx->set_property("_cyime_tap_spatial", "");
        ctx->set_property("cyime_aux_auto", "");
        struct TapSpatialProbeGuard {
            std::string saved;
            TapSpatialProbeGuard() : saved(rime::T9GetTapSpatial()) { rime::T9SetTapSpatial(""); }
            ~TapSpatialProbeGuard() { rime::T9SetTapSpatial(saved); }
        } tap_spatial_probe_guard;
        ctx->set_input(code);
        for (size_t i = 0; i + 2 < selections.size(); i += 3) {
            if (!cyime::pinyin_selection::Select(ctx, isolated->schema(), isolated->engine(), code, schema,
                    selections[i + 1], selections[i + 2], selections[i])) break;
        }
        if (ctx->composition().empty() || !ctx->composition().back().menu) return {};
        std::vector<std::string> result;
        auto dictionary = cyime::pinyin_selection::OpenDictionary(isolated->schema());
        if (dictionary) {
            // Menu::candidate_count() 不触发懒加载；先准备前 20 项，避免读音栏拿不到候选名次而退回字母序。
            ctx->composition().back().menu->Prepare(20);
            auto options = cyime::pinyin_selection::Options(ctx, isolated->schema(), isolated->engine(), dictionary.get());
            // Prefer the original sentence's reading at the current rail position,
            // but only while the remaining input still matches its original span.
            const auto& composition = source->context()->composition();
            if (!options.empty() && originalBegin >= 0 && originalEnd > originalBegin &&
                composition.size() == 1 && composition.back().menu) {
                auto candidate = composition.back().menu->GetCandidateAt(0);
                auto phrase = candidate ? rime::As<rime::Phrase>(rime::Candidate::GetGenuineCandidate(candidate)) : nullptr;
                if (phrase && static_cast<size_t>(originalEnd) <= phrase->code().size()) {
                    const auto spans = phrase->spans();
                    std::vector<size_t> bounds{spans.start()};
                    for (int i = 0; i < originalEnd; ++i) {
                        const auto next = spans.NextStop(bounds.back());
                        if (next <= bounds.back()) { bounds.clear(); break; }
                        bounds.push_back(next);
                    }
                    const auto& input = source->context()->input();
                    const auto keys = [](const std::string& value, size_t begin, size_t end) {
                        std::string result;
                        for (size_t i = begin; i < end; ++i) {
                            const char c = value[i];
                            if (c != '\'' && c != ' ' && c != '\t' && c != '\n' && c != '\r') result.push_back(c);
                        }
                        return result;
                    };
                    if (!bounds.empty() && bounds.back() <= input.size() && options.front().start <= code.size() &&
                        keys(input, bounds[originalBegin], bounds[originalEnd]) == keys(code, 0, code.size())) {
                        const auto railPrefix = keys(code, 0, options.front().start);
                        for (int i = originalBegin; i < originalEnd; ++i) {
                            if (keys(input, bounds[originalBegin], bounds[i]) != railPrefix) continue;
                            const auto endPrefix = keys(input, bounds[originalBegin], bounds[i + 1]);
                            const auto reading = phrase->code()[i];
                            const auto preferred = std::find_if(options.begin(), options.end(), [&](const auto& option) {
                                return option.start <= code.size() && option.end <= code.size() &&
                                    keys(code, 0, option.start) == railPrefix && keys(code, 0, option.end) == endPrefix &&
                                    option.syllable == reading;
                            });
                            if (preferred != options.end()) std::rotate(options.begin(), preferred, preferred + 1);
                            break;
                        }
                    }
                }
            }
            for (const auto& option : options) {
                result.push_back("\x1f" + std::to_string(option.syllable) + "\t" + option.pinyin + "\t" +
                    std::to_string(option.start) + "\t" + std::to_string(option.end) + "\t" +
                    (option.selected ? "1" : "0"));
            }
        }
        auto appendCandidates = [&](const std::string& query) {
            if (ctx->composition().empty() || !ctx->composition().back().menu) return;
            auto menu = ctx->composition().back().menu;
            menu->Prepare(500);
            std::set<std::string> seenAscii;
            for (size_t i = 0; i < menu->candidate_count(); ++i) {
                auto candidate = menu->GetCandidateAt(i);
                if (!candidate) continue;
                auto phrase = rime::As<rime::Phrase>(rime::Candidate::GetGenuineCandidate(candidate));
                if (phrase && phrase->is_exact_match() && phrase->start() == 0 && phrase->end() > 0 &&
                    phrase->end() <= query.size() && phrase->text() == candidate->text()) {
                    const auto& text = phrase->text();
                    size_t characters = 0;
                    if (isPureCjkUtf8(text, &characters)) {
                        const auto spans = phrase->spans();
                        if (phrase->code().size() == characters && spans.Count() == characters &&
                            spans.start() == 0 && spans.end() == phrase->end()) {
                            result.push_back(std::to_string(phrase->end()) + "\t" + text);
                            continue;
                        }
                    }
                }
                if (candidate->start() == 0 && candidate->end() == query.size() && !candidate->text().empty()) {
                    const auto& text = candidate->text();
                    const bool isAscii = isPrintableAsciiToken(text);
                    bool isMixed = false;
                    if (!isAscii && candidate->type() != "completion") {
                        bool hasCjk = false;
                        bool hasAsciiAlnum = false;
                        bool validUtf8 = true;
                        for (size_t p = 0; p < text.size(); ) {
                            const unsigned char c = static_cast<unsigned char>(text[p]);
                            if (c < 0x80) {
                                if (c < 0x20 || c == 0x7f) { validUtf8 = false; break; }
                                if ((c >= '0' && c <= '9') || (c >= 'A' && c <= 'Z') || (c >= 'a' && c <= 'z')) {
                                    hasAsciiAlnum = true;
                                }
                                ++p;
                            } else if ((c & 0xF0) == 0xE0 && p + 2 < text.size() &&
                                       (static_cast<unsigned char>(text[p + 1]) & 0xC0) == 0x80 &&
                                       (static_cast<unsigned char>(text[p + 2]) & 0xC0) == 0x80) {
                                const uint32_t cp = ((c & 0x0Fu) << 12) |
                                    ((static_cast<unsigned char>(text[p + 1]) & 0x3Fu) << 6) |
                                    (static_cast<unsigned char>(text[p + 2]) & 0x3Fu);
                                if ((cp >= 0x3400 && cp <= 0x4DBF) || (cp >= 0x4E00 && cp <= 0x9FFF) || (cp >= 0xF900 && cp <= 0xFAFF)) {
                                    hasCjk = true;
                                }
                                p += 3;
                            } else if ((c & 0xE0) == 0xC0 && p + 1 < text.size()) {
                                p += 2;
                            } else if ((c & 0xF8) == 0xF0 && p + 3 < text.size()) {
                                p += 4;
                            } else {
                                validUtf8 = false;
                                break;
                            }
                        }
                        isMixed = validUtf8 && hasCjk && hasAsciiAlnum;
                    }
                    if ((isAscii || isMixed) && seenAscii.insert(text).second) {
                        // 保留 Rime 菜单中已识别英文与固定中英混合候选（如 B站、T恤）的自然排位。
                        result.push_back(std::to_string(query.size()) + "\t" + text);
                    }
                }
            }
            if (isPrintableAsciiToken(query) && seenAscii.insert(query).second) {
                result.push_back(std::to_string(query.size()) + "\t" + query);
            }
        };
        const auto firstWord = result.size();
        appendCandidates(code);
        const auto fullEnd = result.size();
        // Ask the same engine for each selected prefix as well: full-sentence
        // ranking can otherwise push single-character choices beyond the menu limit.
        for (size_t i = 0; i + 2 < selections.size(); i += 3) {
            const int end = selections[i + 2];
            if (end <= 0 || static_cast<size_t>(end) >= code.size()) continue;
            const auto prefix = code.substr(0, end);
            ctx->set_property(cyime::pinyin_selection::kProperty, "");
            ctx->set_property(cyime::pinyin_selection::kAppliedProperty, "");
            ctx->set_input(prefix);
            bool valid = true;
            for (size_t j = 0; j <= i; j += 3) {
                if (!cyime::pinyin_selection::Select(ctx, isolated->schema(), isolated->engine(), prefix, schema,
                        selections[j + 1], selections[j + 2], selections[j])) { valid = false; break; }
            }
            if (valid) appendCandidates(prefix);
        }
        // Keep the best full-code result first, followed by the selected
        // syllable's alternatives, before the remaining full-code results.
        std::rotate(result.begin() + std::min(firstWord + 1, fullEnd), result.begin() + fullEnd, result.end());
        return result;
    }

    bool applySentenceEdit(const std::string& input, const std::string& sentence,
                           size_t begin, size_t end, const std::string& code,
                           const std::string& replacement, const std::vector<int>& lengths,
                           const std::vector<int>& selections) {
        const auto snapshot = sentenceEditSnapshot();
        if (snapshot.size() < 5 || snapshot[0] != input || snapshot[1] != sentence ||
            begin >= end || end + 2 >= snapshot.size() || code.empty() != replacement.empty()) return false;
        auto source = rime::Service::instance().GetSession(static_cast<rime::SessionId>(session_id_));
        if (!source || !source->context()) return false;
        auto ctx = source->context();
        const auto& liveComp = ctx->composition();
        size_t activeCount = liveComp.size();
        if (activeCount >= 2 && liveComp.back().start == liveComp.back().end) --activeCount;
        const bool isMultiSegment = activeCount >= 2 && liveComp.front().start == 0 &&
            isConfirmedSentenceEditSegment(liveComp.front());
        rime::DictEntry multiEntry;
        const rime::Language* multiLanguage = nullptr;
        bool multiAllPureCjk = false;
        rime::an<rime::Candidate> topCandidate;
        if (isMultiSegment) {
            if (!extractMultiSegmentSentenceEdit(ctx, nullptr, nullptr, &multiEntry, &multiLanguage, &multiAllPureCjk)) {
                return false;
            }
        } else {
            if (liveComp.empty() || !liveComp.back().menu) return false;
            topCandidate = liveComp.back().menu->GetCandidateAt(0);
            if (!topCandidate) return false;
        }
        const size_t start = std::stoul(snapshot[begin + 2]);
        const size_t finish = std::stoul(snapshot[end + 2]);
        size_t repCjkCount = 0;
        const bool replacementIsNonCjk = !replacement.empty() && !isPureCjkUtf8(replacement, &repCjkCount);
        const bool useMixedBranch = isMultiSegment
            ? (!multiAllPureCjk || replacementIsNonCjk || !multiLanguage)
            : (topCandidate->type() == "mixed" || topCandidate->type() == "cyime_mixed_edit" || replacementIsNonCjk);
        if (useMixedBranch) {
            std::vector<size_t> textOffs;
            if (!utf16ByteOffsets(sentence, &textOffs) || end >= textOffs.size()) return false;
            size_t trimmedFinish = finish;
            if (code.empty() && start > 0 && input[start - 1] == '\'') {
                const size_t nextBound = (end + 3 < snapshot.size()) ? std::stoul(snapshot[end + 3]) : input.size();
                while (trimmedFinish < nextBound && trimmedFinish < input.size() && input[trimmedFinish] == '\'') {
                    ++trimmedFinish;
                }
            }
            const auto nextInput = input.substr(0, start) + code + input.substr(trimmedFinish);
            if (nextInput.empty()) {
                ctx->set_input("");
                ctx->set_property("cyime_mixed_meta", "");
                ctx->set_property("cyime_mixed_edit_meta", "");
                return true;
            }
            const auto nextSentence = sentence.substr(0, textOffs[begin]) + replacement + sentence.substr(textOffs[end]);
            std::vector<size_t> newBounds;
            newBounds.reserve(snapshot.size() + replacement.size());
            for (size_t i = 0; i <= begin; ++i) newBounds.push_back(std::stoul(snapshot[i + 2]));
            if (!replacement.empty()) {
                std::vector<size_t> repOffs;
                if (!utf16ByteOffsets(replacement, &repOffs) || repOffs.size() < 2) return false;
                const size_t repChars = repOffs.size() - 1;
                size_t cjkChars = 0;
                if (isPureCjkUtf8(replacement, &cjkChars) && cjkChars == repChars && !code.empty()) {
                    resolveChinesePieceBounds(ctx, getCurrentSchema(), code, replacement, start, &newBounds);
                } else {
                    for (size_t i = 1; i <= repChars; ++i) {
                        newBounds.push_back(start + (i * code.size()) / repChars);
                    }
                }
            }
            for (size_t i = end + 1; i + 2 < snapshot.size(); ++i) {
                newBounds.push_back(start + code.size() + std::stoul(snapshot[i + 2]) - trimmedFinish);
            }
            std::string boundSpec = "b:";
            for (size_t i = 0; i < newBounds.size(); ++i) {
                if (i > 0) boundSpec.push_back(',');
                boundSpec += std::to_string(newBounds[i]);
            }
            auto edited = rime::New<rime::SimpleCandidate>("cyime_mixed_edit", 0, nextInput.size(), nextSentence, "");
            rime::Segment segment(0, nextInput.size());
            segment.status = rime::Segment::kSelected;
            segment.menu = rime::New<rime::Menu>();
            segment.menu->AddTranslation(rime::New<rime::UniqueTranslation>(edited));
            segment.menu->Prepare(1);
            rime::Composition combined;
            combined.Reset(nextInput);
            combined.push_back(std::move(segment));
            ctx->set_input(nextInput);
            ctx->set_composition(std::move(combined));
            ctx->set_property("cyime_mixed_edit_meta", nextInput + "\x1d" + nextSentence + "\x1e" + boundSpec);
            ctx->BeginEditing();
            return true;
        }
        rime::an<rime::Phrase> original = isMultiSegment
            ? rime::New<rime::Phrase>(multiLanguage, "cyime_sentence_edit", 0, input.size(),
                                      rime::New<rime::DictEntry>(multiEntry))
            : rime::As<rime::Phrase>(rime::Candidate::GetGenuineCandidate(topCandidate));
        if (!original || !original->language()) return false;
        if (code.empty()) {
            const auto next = input.substr(0, start) + input.substr(finish);
            if (next.empty()) {
                ctx->set_input("");
                return true;
            }
            auto entry = original->entry();
            entry.text = sentence.substr(0, begin * 3) + sentence.substr(end * 3);
            entry.code.erase(entry.code.begin() + begin, entry.code.begin() + end);
            entry.comment.clear(); entry.preedit.clear(); entry.custom_code.clear(); entry.matching_code_size = 0;
            rime::Spans spans;
            for (size_t i = 0; i <= begin; ++i) spans.AddVertex(std::stoul(snapshot[i + 2]));
            for (size_t i = end + 1; i + 2 < snapshot.size(); ++i)
                spans.AddVertex(start + std::stoul(snapshot[i + 2]) - finish);
            auto phrase = rime::New<rime::Phrase>(original->language(), "cyime_sentence_edit", 0, next.size(),
                                                  rime::New<rime::DictEntry>(entry));
            phrase->set_syllabifier(rime::New<SentenceEditSyllabifier>(std::move(spans)));
            rime::Segment segment(0, next.size());
            segment.status = rime::Segment::kSelected;
            segment.menu = rime::New<rime::Menu>();
            segment.menu->AddTranslation(rime::New<rime::UniqueTranslation>(phrase));
            segment.menu->Prepare(1);
            rime::Composition combined;
            combined.Reset(next);
            combined.push_back(std::move(segment));
            ctx->set_input(next);
            ctx->set_composition(std::move(combined));
            ctx->set_property("cyime_mixed_edit_meta", "");
            ctx->BeginEditing();
            return true;
        }
        const auto id = rime->create_session();
        if (!id) return false;
        struct Guard { RimeApi* api; RimeSessionId id; ~Guard() { api->destroy_session(id); } } guard{rime, id};
        const auto schema = getCurrentSchema();
        if (schema.empty() || !rime->select_schema(id, schema.c_str())) return false;
        auto isolated = rime::Service::instance().GetSession(static_cast<rime::SessionId>(id));
        if (!isolated || !isolated->context()) return false;
        auto local = isolated->context();
        for (const auto& option : ctx->options()) local->set_option(option.first, option.second);
        for (const auto& property : ctx->properties()) local->set_property(property.first, property.second);
        // 与 sentenceEditCandidates 保持一致：局部片段回放不复用原整句的点按空间偏移，防止候选排位漂移或找不到精确匹配。
        local->set_property("_cyime_tap_spatial", "");
        local->set_property("cyime_aux_auto", "");
        struct TapSpatialProbeGuard {
            std::string saved;
            TapSpatialProbeGuard() : saved(rime::T9GetTapSpatial()) { rime::T9SetTapSpatial(""); }
            ~TapSpatialProbeGuard() { rime::T9SetTapSpatial(saved); }
        } tap_spatial_probe_guard;
        if (lengths.empty() || lengths.size() % 2 != 0) return false;
        rime::DictEntry middle = original->entry();
        middle.text.clear();
        middle.code.clear();
        middle.comment.clear(); middle.preedit.clear(); middle.custom_code.clear(); middle.matching_code_size = 0;
        rime::Spans localSpans;
        localSpans.AddVertex(0);
        size_t codeOffset = 0, textOffset = 0, localCharacters = 0, selectionOffset = 0;
        local->set_property(cyime::pinyin_selection::kAllowAbbreviationProperty, "1");
        for (size_t partIndex = 0; partIndex < lengths.size(); partIndex += 2) {
            const int codeLength = lengths[partIndex], chars = lengths[partIndex + 1];
            if (codeLength <= 0 || chars <= 0 || codeOffset + codeLength > code.size() ||
                textOffset + static_cast<size_t>(chars) * 3 > replacement.size()) return false;
            const auto partCode = code.substr(codeOffset, codeLength);
            const auto partText = replacement.substr(textOffset, chars * 3);
            local->set_property(cyime::pinyin_selection::kProperty, "");
            local->set_property(cyime::pinyin_selection::kAppliedProperty, "");
            local->set_input(partCode);
            if (selectionOffset >= selections.size() || selections[selectionOffset] < 0) return false;
            const auto count = static_cast<size_t>(selections[selectionOffset++]);
            if (count > (selections.size() - selectionOffset) / 3) return false;
            for (size_t i = 0; i < count; ++i, selectionOffset += 3) {
                if (!cyime::pinyin_selection::Select(local, isolated->schema(), isolated->engine(), partCode, schema,
                        selections[selectionOffset + 1], selections[selectionOffset + 2], selections[selectionOffset])) return false;
            }
            if (local->composition().empty() || !local->composition().back().menu) return false;
            auto menu = local->composition().back().menu;
            menu->Prepare(500);
            rime::an<rime::Phrase> chosen;
            for (size_t i = 0; i < menu->candidate_count(); ++i) {
                auto candidate = menu->GetCandidateAt(i);
                if (!candidate || candidate->text() != partText) continue;
                auto phrase = rime::As<rime::Phrase>(rime::Candidate::GetGenuineCandidate(candidate));
                if (phrase && phrase->text() == partText && phrase->is_exact_match() &&
                    phrase->start() == 0 && phrase->end() == partCode.size()) { chosen = phrase; break; }
            }
            if (!chosen) return false;
            const auto chosenSpans = chosen->spans();
            if (chosen->code().size() != static_cast<size_t>(chars) || chosenSpans.Count() != static_cast<size_t>(chars) ||
                chosenSpans.start() != 0 || chosenSpans.end() != partCode.size()) return false;
            size_t offset = 0;
            for (int i = 0; i < chars; ++i) {
                const auto next = chosenSpans.NextStop(offset);
                if (next <= offset) return false;
                localSpans.AddVertex(codeOffset + next);
                offset = next;
            }
            middle.text += partText;
            const auto chosenCode = chosen->code();
            middle.code.insert(middle.code.end(), chosenCode.begin(), chosenCode.end());
            codeOffset += codeLength;
            textOffset += static_cast<size_t>(chars) * 3;
            localCharacters += chars;
        }
        if (codeOffset != code.size() || textOffset != replacement.size() || selectionOffset != selections.size()) return false;
        auto part = [&](size_t first, size_t last) {
            auto value = original->entry();
            value.text = sentence.substr(first * 3, (last - first) * 3);
            value.code = rime::Code(original->code().begin() + first, original->code().begin() + last);
            value.comment.clear(); value.preedit.clear(); value.custom_code.clear(); value.matching_code_size = 0;
            return value;
        };
        const auto prefix = part(0, begin);
        const auto suffix = part(end, original->code().size());
        const auto language = original->language();
        const auto next = input.substr(0, start) + code + input.substr(finish);
        rime::Composition combined;
        combined.Reset(next);
        rime::DictEntry entry = prefix;
        entry.text += middle.text + suffix.text;
        entry.code.insert(entry.code.end(), middle.code.begin(), middle.code.end());
        entry.code.insert(entry.code.end(), suffix.code.begin(), suffix.code.end());
        rime::Spans spans;
        for (size_t i = 0; i <= begin; ++i) spans.AddVertex(std::stoul(snapshot[i + 2]));
        size_t localOffset = 0;
        for (size_t i = 0; i < localCharacters; ++i) {
            const auto nextOffset = localSpans.NextStop(localOffset);
            if (nextOffset <= localOffset) return false;
            spans.AddVertex(start + nextOffset);
            localOffset = nextOffset;
        }
        for (size_t i = end + 1; i + 2 < snapshot.size(); ++i)
            spans.AddVertex(start + code.size() + std::stoul(snapshot[i + 2]) - finish);
        auto phrase = rime::New<rime::Phrase>(language, "cyime_sentence_edit", 0, next.size(), rime::New<rime::DictEntry>(entry));
        phrase->set_syllabifier(rime::New<SentenceEditSyllabifier>(std::move(spans)));
        rime::Segment segment(0, next.size());
        segment.status = rime::Segment::kSelected;
        segment.menu = rime::New<rime::Menu>();
        segment.menu->AddTranslation(rime::New<rime::UniqueTranslation>(phrase));
        segment.menu->Prepare(1);
        combined.push_back(std::move(segment));
        ctx->set_input(next);
        ctx->set_composition(std::move(combined));
        ctx->set_property("cyime_mixed_edit_meta", "");
        ctx->BeginEditing();
        return true;
    }

    static bool isConfirmedSentenceEditSegment(const rime::Segment& seg) {
        if (seg.status < rime::Segment::kSelected) return false;
        auto cand = seg.GetSelectedCandidate();
        return cand && (cand->type() == "cyime_sentence_edit" || cand->type() == "cyime_mixed_edit");
    }

    // 把局部修改已确认段按原始字界拼回带分隔符的纯拼音编码（兼容双拼原码与双拼显全拼），
    // 让「编码显示在输入框」模式下续写时输入框全程显示拼音，不会把前半句突然变成汉字。
    std::string formatConfirmedSentenceEditCode(
        const rime::an<rime::Session>& session,
        const rime::Context* ctx,
        const rime::Segment& seg0
    ) {
        if (!ctx) return "";
        const std::string& input = ctx->input();
        const size_t segEnd = std::min(seg0.end, input.size());
        if (segEnd == 0) return "";
        const std::string segInput = input.substr(0, segEnd);
        auto cand = seg0.GetSelectedCandidate();
        if (!cand) return segInput;

        auto appendWithSep = [](std::string& out, const std::string& piece, bool allowSep) {
            if (piece.empty()) return;
            if (!out.empty() && out.back() == '\'' && piece.front() == '\'') {
                if (piece.size() > 1) out.append(piece, 1, std::string::npos);
                return;
            }
            if (allowSep && !out.empty() && out.back() != '\'' &&
                !std::isspace(static_cast<unsigned char>(out.back())) &&
                piece.front() != '\'' &&
                !std::isspace(static_cast<unsigned char>(piece.front()))) {
                out.push_back('\'');
            }
            out += piece;
        };

        if (cand->type() == "cyime_sentence_edit") {
            auto phrase = rime::As<rime::Phrase>(rime::Candidate::GetGenuineCandidate(cand));
            std::string formatted;
            if (phrase) {
                const auto spans = phrase->spans();
                size_t offset = 0;
                while (offset < segEnd) {
                    const size_t next = spans.NextStop(offset);
                    if (next <= offset || next > segEnd) {
                        appendWithSep(formatted, segInput.substr(offset), !formatted.empty());
                        break;
                    }
                    appendWithSep(formatted, segInput.substr(offset, next - offset), !formatted.empty());
                    offset = next;
                }
            }
            if (formatted.empty()) formatted = segInput;
            if (session && session->schema() && session->schema()->config()) {
                if (auto rules = session->schema()->config()->GetList("translator/preedit_format")) {
                    rime::Projection formatter;
                    if (formatter.Load(rules)) {
                        formatter.Apply(&formatted);
                    }
                }
            }
            return formatted;
        }

        // cyime_mixed_edit：按独立属性 cyime_mixed_edit_meta 中记录的字界 b:... 插入分隔符，避免被后续段混输 Lua 清空。
        const std::string text = cand->text();
        const auto meta = ctx->get_property("cyime_mixed_edit_meta");
        const auto header = segInput + "\x1d";
        if (meta.size() > header.size() && meta.compare(0, header.size(), header) == 0) {
            const auto targetPrefix = text + "\x1e";
            std::string spec;
            size_t pos = header.size();
            while (pos <= meta.size()) {
                const auto sep = meta.find('\x1c', pos);
                const auto entry = (sep == std::string::npos) ? meta.substr(pos) : meta.substr(pos, sep - pos);
                if (entry.size() > targetPrefix.size() && entry.compare(0, targetPrefix.size(), targetPrefix) == 0) {
                    spec = entry.substr(targetPrefix.size());
                    break;
                }
                if (sep == std::string::npos) break;
                pos = sep + 1;
            }
            if (spec.size() > 2 && spec[0] == 'b' && spec[1] == ':') {
                std::vector<size_t> bounds;
                size_t p = 2;
                bool ok = true;
                while (p <= spec.size()) {
                    const auto comma = spec.find(',', p);
                    const auto tok = (comma == std::string::npos) ? spec.substr(p) : spec.substr(p, comma - p);
                    size_t val = 0;
                    if (!parseSizeT(tok, &val) || val > segEnd) { ok = false; break; }
                    bounds.push_back(val);
                    if (comma == std::string::npos) break;
                    p = comma + 1;
                }
                std::vector<size_t> textOffs;
                if (ok && bounds.size() >= 2 && utf16ByteOffsets(text, &textOffs) && textOffs.size() == bounds.size()) {
                    std::string formatted;
                    for (size_t i = 0; i + 1 < bounds.size(); ++i) {
                        if (bounds[i + 1] <= bounds[i]) continue;
                        const bool prevAscii = i > 0 && textOffs[i] - textOffs[i - 1] == 1 &&
                            static_cast<unsigned char>(text[textOffs[i - 1]]) < 128;
                        const bool currAscii = textOffs[i + 1] - textOffs[i] == 1 &&
                            static_cast<unsigned char>(text[textOffs[i]]) < 128;
                        appendWithSep(formatted, segInput.substr(bounds[i], bounds[i + 1] - bounds[i]), !(prevAscii && currAscii));
                    }
                    if (!formatted.empty()) return formatted;
                }
            }
        }
        return segInput;
    }

    // 局部修改确认后续写（存在 seg0=cyime_sentence_edit/cyime_mixed_edit 且尾段正在组词）时，
    // 返回已确认段的文字前缀，供首位候选直接展示为完整整句。
    std::string confirmedSentenceEditContinuationPrefixFor(const rime::Context* ctx) {
        if (!ctx) return "";
        const auto& comp = ctx->composition();
        if (comp.size() < 2 || comp.front().start != 0 || !isConfirmedSentenceEditSegment(comp.front())) return "";
        const auto& tail = comp.back();
        if (tail.status >= rime::Segment::kSelected || tail.start >= tail.end) return "";
        std::string prefix;
        for (size_t i = 0; i + 1 < comp.size(); ++i) {
            if (auto cand = comp[i].GetSelectedCandidate()) {
                prefix += cand->text();
            }
        }
        return prefix;
    }

    std::string confirmedSentenceEditContinuationPrefix() {
        if (!rime || !session_id_ || rime::T9ProcessorRequire()) return "";
        auto session = rime::Service::instance().GetSession(static_cast<rime::SessionId>(session_id_));
        if (!session || !session->context()) return "";
        return confirmedSentenceEditContinuationPrefixFor(session->context());
    }

    // 局部修改确认态（含单段回退、多段续写与滑行预览）统一输出纯拼音 preedit，避免输入框中出现未上屏的已确认汉字。
    std::string formatConfirmedSentenceEditPreeditFor(
        const rime::an<rime::Session>& session,
        const rime::Context* ctx,
        const std::string& rimePreedit
    ) {
        if (!session || !ctx) return "";
        const auto& comp = ctx->composition();
        if (comp.empty() || comp.front().start != 0 || !isConfirmedSentenceEditSegment(comp.front())) return "";
        const auto& input = ctx->input();
        const std::string seg0Code = formatConfirmedSentenceEditCode(session, ctx, comp.front());
        if (seg0Code.empty()) return "";

        const bool onlySeg0 = comp.size() == 1 ||
            (comp.size() == 2 && comp.back().start == comp.back().end && comp.back().start == comp.front().end);
        if (onlySeg0) return seg0Code;

        std::string confirmedText;
        std::string confirmedCode = seg0Code;
        if (auto c0 = comp.front().GetSelectedCandidate()) confirmedText += c0->text();
        for (size_t i = 1; i + 1 < comp.size(); ++i) {
            if (auto ci = comp[i].GetSelectedCandidate()) confirmedText += ci->text();
            const size_t s = std::min(comp[i].start, input.size());
            const size_t e = std::min(comp[i].end, input.size());
            if (e > s) {
                std::string piece = input.substr(s, e - s);
                if (session->schema() && session->schema()->config()) {
                    if (auto rules = session->schema()->config()->GetList("translator/preedit_format")) {
                        rime::Projection formatter;
                        if (formatter.Load(rules)) formatter.Apply(&piece);
                    }
                }
                if (!confirmedCode.empty() && confirmedCode.back() != '\'' &&
                    !std::isspace(static_cast<unsigned char>(confirmedCode.back())) &&
                    !piece.empty() && piece.front() != '\'' &&
                    !std::isspace(static_cast<unsigned char>(piece.front()))) {
                    confirmedCode.push_back('\'');
                }
                confirmedCode += piece;
            }
        }

        std::string suffix;
        if (!confirmedText.empty() && rimePreedit.size() >= confirmedText.size() &&
            rimePreedit.compare(0, confirmedText.size(), confirmedText) == 0) {
            suffix = rimePreedit.substr(confirmedText.size());
        } else {
            const size_t tailStart = std::min(comp.back().start, input.size());
            suffix = input.substr(tailStart);
        }
        size_t trimPos = 0;
        while (trimPos < suffix.size() &&
               (suffix[trimPos] == '\'' || std::isspace(static_cast<unsigned char>(suffix[trimPos])))) {
            ++trimPos;
        }
        if (trimPos > 0) suffix.erase(0, trimPos);
        if (suffix.empty()) return confirmedCode;
        if (!confirmedCode.empty() && confirmedCode.back() != '\'' &&
            !std::isspace(static_cast<unsigned char>(confirmedCode.back()))) {
            return confirmedCode + "'" + suffix;
        }
        return confirmedCode + suffix;
    }

    std::string formatConfirmedSentenceEditPreedit(const std::string& rimePreedit) {
        if (!rime || !session_id_ || rime::T9ProcessorRequire()) return "";
        auto session = rime::Service::instance().GetSession(static_cast<rime::SessionId>(session_id_));
        if (!session || !session->context()) return "";
        return formatConfirmedSentenceEditPreeditFor(session, session->context(), rimePreedit);
    }

    // 局部修改确认后处于单段 kSelected 态：在喂入新编码前推进一个空尾段，
    // 锁定 segment[0] 不被重新切分覆盖，让后续新编码通过 GetTextBefore(start) 吃前文上下文联想。
    bool advanceConfirmedSentenceEdit() {
        if (!rime || !session_id_ || rime::T9ProcessorRequire()) return false;
        auto session = rime::Service::instance().GetSession(static_cast<rime::SessionId>(session_id_));
        if (!session || !session->context()) return false;
        auto ctx = session->context();
        auto& comp = ctx->composition();
        if (comp.size() != 1) return false;
        const auto& seg = comp.back();
        if (!isConfirmedSentenceEditSegment(seg) || seg.start != 0 || seg.end != ctx->input().size() ||
            ctx->caret_pos() != ctx->input().size()) return false;
        comp.Forward();
        return true;
    }

    // 局部修改已确认段退格保护：
    // 1) 续打新编码删掉最后 1 个字符时直接回落到单段已确认态，防止 librime ReopenPreviousSegment() 把修改冲回改前错字；
    // 2) 无新编码且光标在已确认段末尾时逐字裁掉末尾字，保留前面所有已修改内容。
    bool handleConfirmedSentenceEditBackspace() {
        if (!rime || !session_id_ || rime::T9ProcessorRequire()) return false;
        auto session = rime::Service::instance().GetSession(static_cast<rime::SessionId>(session_id_));
        if (!session || !session->context()) return false;
        auto ctx = session->context();
        auto& comp = ctx->composition();
        if (comp.empty() || comp.front().start != 0 || !isConfirmedSentenceEditSegment(comp.front())) return false;
        const size_t confirmedEnd = comp.front().end;
        const size_t inputLen = ctx->input().size();
        const size_t caret = ctx->caret_pos();

        if (comp.size() >= 2 && caret == inputLen && inputLen == confirmedEnd + 1) {
            bool extraSelected = false;
            for (size_t i = 1; i < comp.size(); ++i) {
                if (comp[i].status >= rime::Segment::kSelected) {
                    extraSelected = true;
                    break;
                }
            }
            if (!extraSelected) {
                rime::Segment seg0 = comp.front();
                const std::string prefixInput = ctx->input().substr(0, confirmedEnd);
                rime::Composition combined;
                combined.Reset(prefixInput);
                combined.push_back(std::move(seg0));
                ctx->set_input(prefixInput);
                ctx->set_composition(std::move(combined));
                ctx->BeginEditing();
                return true;
            }
        }

        const bool onlyConfirmed = comp.size() == 1 ||
            (comp.size() == 2 && comp.back().start == comp.back().end && comp.back().start == confirmedEnd);
        if (onlyConfirmed && caret == inputLen && inputLen == confirmedEnd) {
            if (comp.size() == 2) comp.Trim();
            const auto snapshot = sentenceEditSnapshot();
            if (snapshot.size() >= 5) {
                const size_t charCount = snapshot.size() - 3;
                if (charCount >= 2 &&
                    applySentenceEdit(snapshot[0], snapshot[1], charCount - 1, charCount, "", "", {}, {})) {
                    return true;
                }
            }
            ctx->set_input("");
            ctx->set_property("cyime_mixed_meta", "");
            ctx->set_property("cyime_mixed_edit_meta", "");
            return true;
        }
        return false;
    }

    // A transient session keeps preview edits and candidate generation out of the live session.
    // T9 uses a process-global active processor; do not create another session while it is active.
    std::vector<std::string> pinyinEditSnapshot() {
        auto session = rime::Service::instance().GetSession(static_cast<rime::SessionId>(session_id_));
        if (!session || !session->context()) return {};
        auto ctx = session->context();
        auto confirmed = ctx->composition().GetConfirmedPosition();
        std::string confirmed_text;
        for (const auto& segment : ctx->composition()) {
            if (segment.end > confirmed || segment.status < rime::Segment::kSelected) break;
            if (auto candidate = segment.GetSelectedCandidate()) confirmed_text += candidate->text();
        }
        return {ctx->input(), std::to_string(ctx->caret_pos()), std::to_string(confirmed),
                confirmed_text, ctx->GetPreedit().text};
    }

    void setCaret(int caret) {
        if (rime && session_id_) rime->set_caret_pos(session_id_, static_cast<size_t>(std::max(0, caret)));
    }

    std::vector<std::string> pinyinSyllableOptions() {
        auto session = rime::Service::instance().GetSession(static_cast<rime::SessionId>(session_id_));
        if (!session || !session->context()) return {};
        auto dictionary = cyime::pinyin_selection::OpenDictionary(session->schema());
        if (!dictionary) return {};
        const auto options = cyime::pinyin_selection::Options(
            session->context(), session->schema(), session->engine(), dictionary.get());
        std::vector<std::string> result;
        result.reserve(options.size());
        for (const auto& option : options) {
            result.push_back(std::to_string(option.syllable) + "\t" + option.pinyin + "\t" +
                std::to_string(option.start) + "\t" + std::to_string(option.end) + "\t" +
                (option.selected ? "1" : "0"));
        }
        return result;
    }

    bool selectPinyinSyllable(const std::string& expectedInput, const std::string& expectedSchema,
                              int start, int end, int syllable) {
        if (start < 0 || end <= start || syllable < 0) return false;
        auto session = rime::Service::instance().GetSession(static_cast<rime::SessionId>(session_id_));
        return session && cyime::pinyin_selection::Select(session->context(), session->schema(), session->engine(),
            expectedInput, expectedSchema, static_cast<size_t>(start),
            static_cast<size_t>(end), static_cast<rime::SyllableId>(syllable), /* keep_fuzzy = */ true);
    }

    int pinyinSyllablesChosen() {
        auto session = rime::Service::instance().GetSession(static_cast<rime::SessionId>(session_id_));
        return session ? static_cast<int>(cyime::pinyin_selection::ChosenCount(
            session->context(), session->schema())) : 0;
    }

    std::string lastChosenPinyinSyllable() {
        auto session = rime::Service::instance().GetSession(static_cast<rime::SessionId>(session_id_));
        if (!session || !session->context() || !session->schema()) return {};
        auto dictionary = cyime::pinyin_selection::OpenDictionary(session->schema());
        if (!dictionary || !dictionary->prism() || !dictionary->primary_table()) return {};
        cyime::pinyin_selection::Lock lock;
        if (!cyime::pinyin_selection::ReadLock(session->context(), session->schema(),
                                               *dictionary->prism(), &lock)) return {};
        const size_t active = cyime::pinyin_selection::ActiveSpans(lock, session->context()->caret_pos());
        if (active == 0) return {};
        const auto options = cyime::pinyin_selection::Options(
            session->context(), session->schema(), session->engine(), dictionary.get());
        const bool showing_last_chosen = std::any_of(
            options.begin(), options.end(),
            [](const cyime::pinyin_selection::Option& o) { return o.selected; });
        if (showing_last_chosen) {
            if (active < 2) return {};
            return dictionary->primary_table()->GetSyllableById(lock.spans[active - 2].syllable);
        }
        return dictionary->primary_table()->GetSyllableById(lock.spans[active - 1].syllable);
    }

    bool undoPinyinSyllable(const std::string& expectedInput, const std::string& expectedSchema) {
        auto session = rime::Service::instance().GetSession(static_cast<rime::SessionId>(session_id_));
        return session && cyime::pinyin_selection::Undo(session->context(), session->schema(),
            expectedInput, expectedSchema);
    }

    bool setInput(const char* input) {
        if (!rime || !session_id_) {
            LOGE("setInput: rime or session not available");
            return false;
        }
        if (!input || strlen(input) == 0) {
            LOGD("setInput: empty input, clearing composition");
            setTapSpatial("");
            rime->clear_composition(session_id_);
            return true;
        }
        LOGD("setInput: '%s'", input);
        // 整串覆盖编码（滑行/恢复清空/编码编辑）时清除旧音节锁与逐键落点，避免碰巧前缀相同时继承旧状态。
        if (auto session = rime::Service::instance().GetSession(static_cast<rime::SessionId>(session_id_));
            session && session->context() && session->context()->input() != input) {
            cyime::pinyin_selection::ClearLock(session->context());
            if (!session->context()->get_property("_cyime_tap_spatial").empty()) {
                session->context()->set_property("_cyime_tap_spatial", "");
            }
            rime::T9SetTapSpatial("");
        }
        ensureCandidateComments();
        return rime->set_input(session_id_, input);
    }

    // 强制重算当前未确认合成（用于英文记忆/降权文件变更后立即刷新候选栏，避免 set_input 同串复用旧段缓存）
    bool refreshComposition() {
        if (!rime || !session_id_) return false;
        auto session = rime::Service::instance().GetSession(static_cast<rime::SessionId>(session_id_));
        auto* context = session ? session->context() : nullptr;
        if (!context || context->input().empty()) return false;
        ensureCandidateComments();
        context->set_property("_cyime_en_mem_rev", std::to_string(++en_mem_rev_));
        context->RefreshNonConfirmedComposition();
        return true;
    }

    // 26 键全拼/双拼滑行落地：一次性把滑行编码插入当前光标处，替代逐字母 process_key 触发多次全句重算。
    bool insertGlideCode(const std::string& code) {
        if (!rime || !session_id_ || code.empty() || rime::T9ProcessorRequire()) return false;
        auto session = rime::Service::instance().GetSession(static_cast<rime::SessionId>(session_id_));
        auto* ctx = session ? session->context() : nullptr;
        if (!ctx) return false;
        const std::string input = ctx->input();
        const size_t caret = std::min(ctx->caret_pos(), input.size());
        const size_t confirmed = ctx->composition().GetConfirmedPosition();
        if (caret < confirmed) return false;
        const std::string separator = (caret > confirmed && caret > 0 && input[caret - 1] != '\'') ? "'" : "";
        const std::string inserted = separator + code;
        const std::string next = input.substr(0, caret) + inserted + input.substr(caret);
        ensureCandidateComments();
        ctx->set_input(next);
        const size_t nextCaret = caret + inserted.size();
        if (nextCaret != next.size()) {
            rime->set_caret_pos(session_id_, nextCaret);
        }
        return true;
    }

    void destroyPreviewSession() {
        if (rime && preview_session_id_) {
            rime->destroy_session(preview_session_id_);
            preview_session_id_ = 0;
        }
        preview_schema_.clear();
    }

    RimeSessionId ensurePreviewSession(const std::string& schema) {
        if (!rime || !initialized_ || schema.empty()) return 0;
        if (preview_session_id_) {
            auto existing = rime::Service::instance().GetSession(static_cast<rime::SessionId>(preview_session_id_));
            if (!existing || !existing->context()) {
                destroyPreviewSession();
            } else if (preview_schema_ != schema) {
                if (!rime->select_schema(preview_session_id_, schema.c_str())) {
                    destroyPreviewSession();
                } else {
                    preview_schema_ = schema;
                }
            }
        }
        if (!preview_session_id_) {
            preview_session_id_ = rime->create_session();
            if (!preview_session_id_) return 0;
            if (!rime->select_schema(preview_session_id_, schema.c_str())) {
                destroyPreviewSession();
                return 0;
            }
            preview_schema_ = schema;
        }
        return preview_session_id_;
    }

    // A reusable isolated session keeps preview edits out of the live session while avoiding
    // repeated Engine / Lua ScriptTranslator construction and keeping per-session caches warm.
    // T9 uses a process-global active processor; do not create another session while it is active.
    std::vector<std::string> glidePreview(const std::string& code) {
        if (!rime || !session_id_ || code.empty() || rime::T9ProcessorRequire()) return {};
        auto source = rime::Service::instance().GetSession(static_cast<rime::SessionId>(session_id_));
        if (!source || !source->context()) return {};
        auto original = source->context();
        const std::string input = original->input();
        const size_t caret = std::min(original->caret_pos(), input.size());
        if (caret < original->composition().GetConfirmedPosition()) return {};
        const std::string schema = getCurrentSchema();
        if (schema.empty()) return {};
        const RimeSessionId id = ensurePreviewSession(schema);
        if (!id) return {};
        auto isolated = rime::Service::instance().GetSession(static_cast<rime::SessionId>(id));
        if (!isolated || !isolated->context()) return {};
        auto ctx = isolated->context();
        const auto& origOpts = original->options();
        std::vector<std::string> staleOpts;
        for (const auto& opt : ctx->options()) {
            if (opt.second && origOpts.find(opt.first) == origOpts.end()) staleOpts.push_back(opt.first);
        }
        for (const auto& k : staleOpts) ctx->set_option(k, false);
        for (const auto& option : origOpts) {
            if (ctx->get_option(option.first) != option.second) ctx->set_option(option.first, option.second);
        }
        const auto& origProps = original->properties();
        std::vector<std::string> staleProps;
        for (const auto& prop : ctx->properties()) {
            if (!prop.second.empty() && origProps.find(prop.first) == origProps.end()) staleProps.push_back(prop.first);
        }
        for (const auto& k : staleProps) ctx->set_property(k, "");
        for (const auto& property : origProps) {
            if (property.first == "cyime_aux_auto") continue;
            if (ctx->get_property(property.first) != property.second) ctx->set_property(property.first, property.second);
        }
        if (!ctx->get_property("cyime_aux_auto").empty()) ctx->set_property("cyime_aux_auto", "");
        ctx->set_input(input);
        auto composition = original->composition();
        const size_t confirmed = composition.GetConfirmedPosition();
        if (composition.size() == 1 && isConfirmedSentenceEditSegment(composition.back()) && caret == input.size()) {
            composition.Forward();
        }
        ctx->set_composition(std::move(composition));
        const std::string separator = (caret > confirmed && caret > 0 && input[caret - 1] != '\'') ? "'" : "";
        const std::string inserted = separator + code;
        const std::string next = input.substr(0, caret) + inserted + input.substr(caret);
        ctx->set_input(next);
        const size_t nextCaret = caret + inserted.size();
        if (nextCaret != next.size()) {
            rime->set_caret_pos(id, nextCaret);
        }
        RIME_STRUCT(RimeContext, result);
        if (!rime->get_context(id, &result)) return {};
        std::string preeditStr = result.composition.preedit ? result.composition.preedit : "";
        if (const auto customPreedit = formatConfirmedSentenceEditPreeditFor(isolated, ctx, preeditStr);
            !customPreedit.empty()) {
            preeditStr = customPreedit;
        }
        const auto continuationPrefix = (result.menu.page_no == 0)
            ? confirmedSentenceEditContinuationPrefixFor(ctx)
            : std::string();
        std::vector<std::string> values = {next, std::move(preeditStr),
                                           result.menu.is_last_page ? "0" : "1"};
        for (int i = 0; i < result.menu.num_candidates; ++i) {
            std::string candText = result.menu.candidates[i].text ? result.menu.candidates[i].text : "";
            if (i == 0 && !continuationPrefix.empty() && !candText.empty()) {
                candText = continuationPrefix + candText;
            }
            values.emplace_back(std::move(candText));
            values.emplace_back(result.menu.candidates[i].comment ? result.menu.candidates[i].comment : "");
        }
        rime->free_context(&result);
        return values;
    }

    CompositionResult getComposition() {
        CompositionResult result;
        if (!rime || !session_id_) {
            LOGE("getComposition: rime or session not available");
            return result;
        }

        // 1. raw input
        const char* input = rime->get_input(session_id_);
        result.input = input ? input : "";

        // 2. context: preedit + candidates + pagination
        RIME_STRUCT(RimeContext, context);
        if (rime->get_context(session_id_, &context)) {
            if (context.composition.preedit) {
                result.preedit = context.composition.preedit;
            }
            if (const auto customPreedit = formatConfirmedSentenceEditPreedit(result.preedit);
                !customPreedit.empty()) {
                result.preedit = customPreedit;
            }
            LOGI("getComposition: input='%s' num_candidates=%d", result.input.c_str(), context.menu.num_candidates);
            const auto continuationPrefix = (context.menu.page_no == 0)
                ? confirmedSentenceEditContinuationPrefix()
                : std::string();
            for (int i = 0; i < context.menu.num_candidates; ++i) {
                const char* text = context.menu.candidates[i].text;
                const char* comment = context.menu.candidates[i].comment;
                LOGI("Candidate[%d]: text='%s' comment='%s'", i, text ? text : "", comment ? comment : "");
                std::string display = text ? text : "";
                if (i == 0 && !continuationPrefix.empty() && !display.empty()) {
                    display = continuationPrefix + display;
                }
                result.candidates.push_back(std::make_pair(
                    std::move(display),
                    comment ? comment : ""
                ));
            }
            {
                rime::proc_profile::ScopedTimer _lr_timer(rime::proc_profile::kLearned);
                result.learned = learnedMarks(context.menu.page_no * context.menu.page_size, context.menu.num_candidates);
            }
            fillCorrectionMarks(context.menu.page_no * context.menu.page_size, context.menu.num_candidates,
                                &result.corrections, &result.compactCorrections);
            if (!continuationPrefix.empty() && !result.corrections.empty()) {
                result.corrections[0].clear();
                result.compactCorrections[0] = false;
            }
            result.hasNextPage = !context.menu.is_last_page;
            result.hasPrevPage = context.menu.page_no > 0;
            rime->free_context(&context);
        }

        // Snapshot reads never consume commit effects. Only command results / commit() do.

        // 4. status: ascii mode
        RIME_STRUCT(RimeStatus, status);
        if (rime->get_status(session_id_, &status)) {
            result.isAsciiMode = status.is_ascii_mode;
            rime->free_status(&status);
        }

        return result;
    }

    const char* getInput() {
        if (!rime || !session_id_) return "";
        const char* input = rime->get_input(session_id_);
        LOGD("getInput: '%s'", input ? input : "(null)");
        return input ? input : "";
    }

    void getCandidates(std::vector<std::string>& candidates) {
        if (!rime || !session_id_) return;
        
        RIME_STRUCT(RimeContext, context);
        if (rime->get_context(session_id_, &context)) {
            LOGD("getCandidates: num_candidates=%d", context.menu.num_candidates);
            if (context.menu.num_candidates > 0) {
                for (int i = 0; i < context.menu.num_candidates; ++i) {
                    const char* text = context.menu.candidates[i].text;
                    LOGD("Candidate %d: '%s'", i, text ? text : "(null)");
                    candidates.push_back(text ? text : "");
                }
            }
            rime->free_context(&context);
        } else {
            LOGD("getCandidates: no context available");
        }
    }

    void getCandidatesWithComments(std::vector<std::pair<std::string, std::string>>& candidates) {
        if (!rime || !session_id_) return;
        
        RIME_STRUCT(RimeContext, context);
        if (rime->get_context(session_id_, &context)) {
            LOGD("getCandidatesWithComments: num_candidates=%d", context.menu.num_candidates);
            if (context.menu.num_candidates > 0) {
                for (int i = 0; i < context.menu.num_candidates; ++i) {
                    const char* text = context.menu.candidates[i].text;
                    const char* comment = context.menu.candidates[i].comment;
                    candidates.push_back(std::make_pair(
                        text ? text : "",
                        comment ? comment : ""
                    ));
                }
            }
            rime->free_context(&context);
        }
    }

    // A candidate the user typed before: a whole dictionary entry (not a sentence assembled from
    // several words) of two or more characters that the user dictionary has committed.
    std::vector<bool> learnedMarks(size_t offset, size_t count) {
        std::vector<bool> marks(count, false);
        auto session = rime::Service::instance().GetSession(static_cast<rime::SessionId>(session_id_));
        if (!session || session->context()->composition().empty()) return marks;
        auto menu = session->context()->composition().back().menu;
        if (!menu) return marks;
        for (size_t i = 0; i < count && offset + i < menu->candidate_count(); ++i) {
            // Uniquifier may fold a learned user_phrase behind a multi-component Sentence or
            // CylmSentence with the same text; unwrap outer shadows and inspect all genuine items.
            auto base = menu->GetCandidateAt(offset + i);
            while (auto shadow = rime::As<rime::ShadowCandidate>(base)) {
                base = shadow->item();
            }
            const auto genuines = rime::Candidate::GetGenuineCandidates(base);
            for (const auto& genuine : genuines) {
                const rime::DictEntry* entry = nullptr;
                const rime::Language* language = nullptr;
                if (auto sentence = rime::As<rime::Sentence>(genuine)) {
                    if (sentence->components().size() == 1) {
                        entry = &sentence->components().front();
                        language = sentence->language();
                    }
                } else if (auto phrase = rime::As<rime::Phrase>(genuine)) {
                    entry = &phrase->entry();
                    language = phrase->language();
                }
                if (!entry || entry->commit_count <= 0) continue;
                size_t chars = 0;
                for (unsigned char c : entry->text) chars += (c & 0xC0) != 0x80;
                // Only the user's own words: a learned word the schema's dictionary already has is an
                // ordinary word with a usage count, and marking those covered most common words (2026-10-30).
                if (chars >= 2 && !inSystemDictionary(session.get(), *entry, language)) {
                    marks[i] = true;
                    break;
                }
            }
        }
        return marks;
    }

    // Whether the current schema's system dictionary table already contains this entry.
    // Note: librime's .reverse.bin only indexes 1-syllable entries (ReverseDb::Build), so checking
    // ReverseLookupDictionary always returned false for 2+ char phrases. Query Table::QueryPhrases
    // on the compiled system tables directly instead.
    bool inSystemDictionary(rime::Session* session,
                            const rime::DictEntry& entry,
                            const rime::Language* language) {
        if (!session || !session->schema() || entry.code.empty()) return false;
        const std::string& schema_id = session->schema()->schema_id();
        if (system_dict_schema_ != schema_id) {
            system_dict_schema_ = schema_id;
            system_dict_.reset();
            cn_en_dict_.reset();
            if (auto* dictionaries = rime::Dictionary::Require("dictionary")) {
                const rime::Ticket ticket(session->schema(), "translator");
                system_dict_.reset(dictionaries->Create(ticket));
                if (system_dict_ && !system_dict_->Load()) system_dict_.reset();
                std::string cn_en_name;
                if (session->schema()->config() &&
                    session->schema()->config()->GetString("cn_en/dictionary", &cn_en_name) &&
                    !cn_en_name.empty()) {
                    const rime::Ticket cn_en_ticket(session->schema(), "cn_en");
                    cn_en_dict_.reset(dictionaries->Create(cn_en_ticket));
                    if (cn_en_dict_ && !cn_en_dict_->Load()) cn_en_dict_.reset();
                }
            }
        }
        rime::Dictionary* dict = nullptr;
        if (language && cn_en_dict_ && language->name() == cn_en_dict_->name()) {
            dict = cn_en_dict_.get();
        } else if (system_dict_ && (!language || language->name() == system_dict_->name())) {
            dict = system_dict_.get();
        }
        if (!dict || !dict->loaded()) return false;
        const auto& tables = dict->tables();
        const auto& packs = dict->packs();
        for (size_t ti = 0; ti < tables.size(); ++ti) {
            // tables[0] is the primary system table; tables[1..] match packs[0..].
            // Exclude user personal dictionaries (user_*) so user-added phrases still get the badge.
            if (ti > 0 && ti - 1 < packs.size() && packs[ti - 1].rfind("user_", 0) == 0) continue;
            const auto& table = tables[ti];
            if (!table || !table->IsOpen()) continue;
            auto accessor = table->QueryPhrases(entry.code);
            for (; !accessor.exhausted(); accessor.Next()) {
                const auto* te = accessor.entry();
                if (te && table->GetEntryText(*te) == entry.text) return true;
            }
        }
        return false;
    }
    std::string system_dict_schema_;
    rime::connection commit_observer_conn_;
    rime::DictEntry last_commit_entry_;
    bool last_commit_was_learned_ = false;
    bool has_last_commit_entry_ = false;

    void attachCommitObserver() {
        commit_observer_conn_.disconnect();
        has_last_commit_entry_ = false;
        auto session = rime::Service::instance().GetSession(static_cast<rime::SessionId>(session_id_));
        if (!session || !session->context()) return;
        commit_observer_conn_ = session->context()->commit_notifier().connect([this](rime::Context* ctx) {
            has_last_commit_entry_ = false;
            last_commit_was_learned_ = false;
            last_commit_entry_ = rime::DictEntry();
            if (!ctx || ctx->composition().empty()) return;
            std::string text;
            rime::Code code;
            size_t phrase_count = 0;
            bool single_was_learned = false;
            for (const auto& seg : ctx->composition()) {
                auto genuine = rime::Candidate::GetGenuineCandidate(seg.GetSelectedCandidate());
                auto phrase = rime::As<rime::Phrase>(genuine);
                if (!phrase) continue;
                text += phrase->text();
                code.insert(code.end(), phrase->code().begin(), phrase->code().end());
                if (auto sentence = rime::As<rime::Sentence>(phrase)) {
                    if (sentence->components().size() == 1 && phrase_count == 0) {
                        single_was_learned = sentence->components().front().commit_count > 0;
                    } else {
                        single_was_learned = false;
                    }
                    phrase_count += sentence->components().size();
                } else {
                    if (phrase_count == 0) single_was_learned = phrase->entry().commit_count > 0;
                    else single_was_learned = false;
                    ++phrase_count;
                }
            }
            if (!text.empty() && !code.empty()) {
                last_commit_entry_.text = text;
                last_commit_entry_.code = code;
                last_commit_was_learned_ = (phrase_count == 1 && single_was_learned);
                has_last_commit_entry_ = true;
            }
        });
    }
    std::unique_ptr<rime::Dictionary> system_dict_;
    std::unique_ptr<rime::Dictionary> cn_en_dict_;

    // A candidate reached through spelling correction: keep full syllable marks so preedit/input-box
    // highlighting can align to the whole composing text, while flagging cyime_omission candidates so
    // the candidate-side hint can stay compact without repeating unchanged syllables.
    void fillCorrectionMarks(size_t offset, size_t count,
                             std::vector<std::string>* marksOut,
                             std::vector<bool>* compactOut) {
        marksOut->assign(count, "");
        compactOut->assign(count, false);
        auto session = rime::Service::instance().GetSession(static_cast<rime::SessionId>(session_id_));
        if (!session || session->context()->composition().empty()) return;
        auto menu = session->context()->composition().back().menu;
        if (!menu) return;
        for (size_t i = 0; i < count && offset + i < menu->candidate_count(); ++i) {
            auto displayed = menu->GetCandidateAt(offset + i);
            auto genuine = rime::Candidate::GetGenuineCandidate(displayed);
            if (auto phrase = rime::As<rime::Phrase>(genuine)) {
                (*marksOut)[i] = phrase->display_correction_marks();
                if (displayed->type() == "cyime_omission" && !(*marksOut)[i].empty()) {
                    (*compactOut)[i] = true;
                }
            }
        }
    }

    // Diagnostic snapshot: preserve actual engine order, type and score, never infer from text.
    std::vector<std::vector<std::string>> inspectCandidates(size_t limit) {
        std::vector<std::vector<std::string>> rows;
        auto session = rime::Service::instance().GetSession(static_cast<rime::SessionId>(session_id_));
        if (!session || session->context()->composition().empty()) return rows;
        auto menu = session->context()->composition().back().menu;
        if (!menu) return rows;
        menu->Prepare(limit);
        for (size_t i = 0; i < limit && i < menu->candidate_count(); ++i) {
            auto c = menu->GetCandidateAt(i);
            if (!c) break;
            auto genuine = rime::Candidate::GetGenuineCandidate(c);
            auto phrase = rime::As<rime::Phrase>(genuine);
            std::string components;
            if (auto sentence = rime::As<rime::Sentence>(genuine)) {
                for (const auto& entry : sentence->components()) {
                    components += entry.text + ":" + std::to_string(entry.weight) + ":" +
                        std::to_string(entry.quality_len) + ";";
                }
            }
            rows.push_back({c->text(), c->comment(), genuine->type(), std::to_string(c->quality()),
                            std::to_string(i), std::to_string(c->start()), std::to_string(c->end()),
                            phrase ? std::to_string(phrase->weight()) : "",
                            phrase ? phrase->code().ToString() : "", components});
        }
        return rows;
    }

    bool selectCandidate(int index) {
        if (!rime || !session_id_) return false;
        return rime->select_candidate_on_current_page(session_id_, index);
    }

    // 跨页遍历整个候选列表（librime candidate_list 迭代器，与引擎分页无关），
    // 供候选展开页本地分页使用；maxCount 防御超大列表。
    bool getAllCandidates(std::vector<std::pair<std::string, std::string>>& candidates,
                          size_t maxCount, int offset = 0) {
        if (!rime || !session_id_) return false;
        RimeCandidateListIterator iterator;
        if (!rime->candidate_list_from_index(session_id_, &iterator, offset)) return false;
        while (candidates.size() < maxCount && rime->candidate_list_next(&iterator)) {
            const char* text = iterator.candidate.text;
            const char* comment = iterator.candidate.comment;
            candidates.push_back(std::make_pair(
                text ? text : "",
                comment ? comment : ""
            ));
        }
        rime->candidate_list_end(&iterator);
        if (offset == 0 && !candidates.empty()) {
            const auto prefix = confirmedSentenceEditContinuationPrefix();
            if (!prefix.empty() && !candidates[0].first.empty()) {
                candidates[0].first = prefix + candidates[0].first;
            }
        }
        LOGD("getAllCandidates: collected=%zu (max=%zu)", candidates.size(), maxCount);
        return true;
    }

    // 按候选列表全局索引选词（跨页，与 candidate_list 遍历顺序一致）
    bool selectCandidateByGlobalIndex(int index) {
        if (!rime || !session_id_ || index < 0) {
            LOGD("selectCandidateByGlobalIndex: invalid state, index=%d", index);
            return false;
        }
        bool result = rime->select_candidate(session_id_, static_cast<size_t>(index));
        LOGD("selectCandidateByGlobalIndex: index=%d -> %d", index, result ? 1 : 0);
        return result;
    }

    // 删除当前页候选（标准 C API delete_candidate_on_current_page）：
    // librime 对 Phrase 候选执行 userdb tombstone（UpdateEntry -1），
    // 即自造词/调频词删除；非用户词由 rime 侧自行判定，无副作用。
    bool deleteCandidateOnCurrentPage(int index) {
        if (!rime || !session_id_ || index < 0) return false;
        auto session = rime::Service::instance().GetSession(session_id_);
        if (session && session->context() && !session->context()->composition().empty()) {
            int size = 5;
            session->schema()->config()->GetInt("menu/page_size", &size);
            auto& segment = session->context()->composition().back();
            return deleteCandidateByGlobalIndex(
                (segment.selected_index / std::max(1, size)) * std::max(1, size) + index);
        }
        return rime->delete_candidate_on_current_page(session_id_, index);
    }

    // 按候选列表全局索引删除（跨页，与 candidate_list 遍历顺序一致），
    // 供候选展开页本地分页长按删除自造词。
    bool deleteCandidateByGlobalIndex(int index) {
        if (!rime || !session_id_ || index < 0) {
            LOGD("deleteCandidateByGlobalIndex: invalid state, index=%d", index);
            return false;
        }
        auto session = rime::Service::instance().GetSession(session_id_);
        bool policy = false;
        if (session) session->schema()->config()->GetBool("cyime/candidate_policy", &policy);
        if (policy && session->context() && !session->context()->composition().empty()) {
            auto* context = session->context();
            auto menu = context->composition().back().menu;
            auto candidate = menu ? menu->GetCandidateAt(static_cast<size_t>(index)) : nullptr;
            if (!candidate || !cyime::HideCandidate(candidate->text())) return false;
            // Persist first. Never report success on failed storage, and do not
            // erase unrelated learning entries when the action means "hide".
            context->RefreshNonConfirmedComposition();
            return true;
        }
        bool result = rime->delete_candidate(session_id_, static_cast<size_t>(index));
        LOGD("deleteCandidateByGlobalIndex: index=%d -> %d", index, result ? 1 : 0);
        return result;
    }
    
    // 长按删除 = 忘掉这条候选的学习记录：用户词库里删掉它的记录（次数和权重都不留），
    // 词库里本来就有的词回到原来的位置，自造词消失；以后再选它从头学起。
    // 拼出来的整句没有自己的记录，改为忘掉句里学过的词。所有方案一致，不再屏蔽文字。
    // 返回 0 失败、1 已忘掉（词还在候选里）、2 没有学习记录（排序不变）、3 已忘掉且不再出现（自造词）。
    // Developer tool: takes back what automated typing taught the user dictionary of the current schema
    // (rows "text<TAB>commits"); returns the number of commits taken back, or -1.
    int unlearn(const std::string& rows) {
        if (!rime || !session_id_) return -1;
        auto session = rime::Service::instance().GetSession(static_cast<rime::SessionId>(session_id_));
        if (!session || !session->schema()) return -1;
        auto* dictionaries = rime::Dictionary::Require("dictionary");
        auto* userDictionaries = rime::UserDictionary::Require("user_dictionary");
        if (!dictionaries || !userDictionaries) return -1;
        const rime::Ticket ticket(session->schema(), "translator");
        rime::the<rime::Dictionary> dictionary(dictionaries->Create(ticket));
        rime::the<rime::UserDictionary> userDictionary(userDictionaries->Create(ticket));
        if (!dictionary || !userDictionary || !dictionary->Load() || !userDictionary->Load() ||
            userDictionary->readonly()) return -1;
        // Commit any open LevelDb WriteBatch left by Memory::OnCommit so newly committed entries
        // are visible to Forget/Unlearn and won't overwrite our unlearn on the next transaction.
        userDictionary->CommitPendingTransaction();
        userDictionary->Attach(dictionary->primary_table(), dictionary->prism());
        int taken = 0;
        size_t start = 0;
        while (start < rows.size()) {
            size_t end = rows.find('\n', start);
            if (end == std::string::npos) end = rows.size();
            const std::string line = rows.substr(start, end - start);
            start = end + 1;
            const auto tab = line.find('\t');
            if (tab == std::string::npos) continue;
            const std::string word = line.substr(0, tab);
            const int n = std::atoi(line.c_str() + tab + 1);
            int got = 0;
            // When taking back 1 commit of a word that had no prior learning, erase the record
            // outright via Forget() instead of writing a -1 tombstone (which UpdateEntry revives as +2).
            if (n == 1 && has_last_commit_entry_ && !last_commit_was_learned_ &&
                last_commit_entry_.text == word && userDictionary->Forget(last_commit_entry_)) {
                got = 1;
                has_last_commit_entry_ = false;
            } else {
                got = userDictionary->Unlearn(word, n);
                if (has_last_commit_entry_ && last_commit_entry_.text == word) {
                    has_last_commit_entry_ = false;
                }
            }
            if (n > 0 && rime::T9CylmForget(word, 300) > 0 && got == 0) {
                got = 1;
            }
            if (n > 0) {
                int dec = 0;
                for (int k = 0; k < n; ++k) {
                    if (!rime::T9DecrementPersonalWord(word)) break;
                    ++dec;
                }
                if (dec > 0 && got == 0) got = dec;
            }
            LOGI("unlearn len=%zu: %d of %d", word.size(), got, n);
            taken += got;
        }
        if (auto* context = session->context()) context->RefreshNonConfirmedComposition();
        return taken;
    }

    // Developer tool: teaches the current schema's user dictionary words the user wrote elsewhere (his own
    // messages), as if each was picked that many times. Rows "text<TAB>pin yin<TAB>commits"; returns the
    // number of words taught, or -1.
    int learn(const std::string& rows) {
        if (!rime || !session_id_) return -1;
        auto session = rime::Service::instance().GetSession(static_cast<rime::SessionId>(session_id_));
        if (!session || !session->schema()) return -1;
        auto* userDictionaries = rime::UserDictionary::Require("user_dictionary");
        if (!userDictionaries) return -1;
        const rime::Ticket ticket(session->schema(), "translator");
        rime::the<rime::UserDictionary> userDictionary(userDictionaries->Create(ticket));
        if (!userDictionary || !userDictionary->Load() || userDictionary->readonly()) return -1;
        int taught = 0;
        size_t start = 0;
        while (start < rows.size()) {
            size_t end = rows.find('\n', start);
            if (end == std::string::npos) end = rows.size();
            const std::string line = rows.substr(start, end - start);
            start = end + 1;
            const auto tab = line.find('\t');
            const auto tab2 = tab == std::string::npos ? std::string::npos : line.find('\t', tab + 1);
            if (tab2 == std::string::npos) continue;
            const int n = std::atoi(line.c_str() + tab2 + 1);
            if (n <= 0) continue;
            rime::DictEntry entry;
            entry.text = line.substr(0, tab);
            entry.custom_code = line.substr(tab + 1, tab2 - tab - 1) + " ";  // the user db's own key form
            if (userDictionary->UpdateEntry(entry, n)) ++taught;
        }
        if (auto* context = session->context()) context->RefreshNonConfirmedComposition();
        return taught;
    }

    // Developer tool: the current schema's user dictionary as a text snapshot at `file`.
    // commitPending：先把翻译器还没写进去的上一次学习写进去（长按删除候选的撤销用，12-07）。不写的话快照里少了
    // 它，删除时 forgetLearning 又会把它写进去，撤销按快照放回时就把这次学习抹掉了。别的导出照旧不碰，
    // 免得提前写进去后，刚上屏马上按删除退回学习（Rime 自己的撤销）失效。
    bool exportUserDict(const std::string& file, bool commitPending = false) {
        if (!rime || !session_id_) return false;
        auto session = rime::Service::instance().GetSession(static_cast<rime::SessionId>(session_id_));
        if (!session || !session->schema()) return false;
        auto* dictionaries = rime::Dictionary::Require("dictionary");
        auto* userDictionaries = rime::UserDictionary::Require("user_dictionary");
        if (!dictionaries || !userDictionaries) return false;
        const rime::Ticket ticket(session->schema(), "translator");
        rime::the<rime::UserDictionary> userDictionary(userDictionaries->Create(ticket));
        if (!userDictionary || !userDictionary->Load()) return false;
        if (commitPending && !userDictionary->readonly()) userDictionary->CommitPendingTransaction();
        return userDictionary->Export(rime::path(file));
    }

    // Developer tool: puts the current schema's user dictionary back to the snapshot at `file` (made by exportUserDict).
    int restoreUserDict(const std::string& file) {
        if (!rime || !session_id_) return -1;
        auto session = rime::Service::instance().GetSession(static_cast<rime::SessionId>(session_id_));
        if (!session || !session->schema()) return -1;
        auto* userDictionaries = rime::UserDictionary::Require("user_dictionary");
        if (!userDictionaries) return -1;
        const rime::Ticket ticket(session->schema(), "translator");
        rime::the<rime::UserDictionary> userDictionary(userDictionaries->Create(ticket));
        if (!userDictionary || !userDictionary->Load()) return -1;
        return userDictionary->RestoreExact(rime::path(file));
    }

    // 长按删除：忘掉学习记录（forgetLearning），这个词在当前编码下固定过的也一起取消（11-24：固定的词删了还排在
    // 原位，看着像删不掉）。返回值同 forgetLearning；取消了固定时至少是 1（仍在候选里）或 3（不再出现）。
    int forgetCandidate(int index, bool global) {
        if (!rime || !session_id_ || index < 0) return 0;
        auto session = rime::Service::instance().GetSession(static_cast<rime::SessionId>(session_id_));
        auto* context = session ? session->context() : nullptr;
        if (!context || context->composition().empty() || !context->composition().back().menu) return 0;
        const auto& seg = context->composition().back();
        const auto pageSize = std::max(1, session->schema()->page_size());
        const size_t nativeIndex = global ? static_cast<size_t>(index) : seg.selected_index / pageSize * pageSize + index;
        const auto shown = seg.menu->GetCandidateAt(nativeIndex);
        if (!shown) return 0;
        const std::string text = shown->text();
        const std::string code = cyime::pins::ActiveCode(context);
        const bool pinned = !code.empty() && cyime::pins::IsPinned(code, text);
        const int result = forgetLearning(index, global);
        const bool forgotPersonal = rime::T9ForgetPersonalWord(text);
        const bool unpinned = pinned && cyime::pins::UnpinCode(code, text);
        if (forgotPersonal || unpinned) {
            context->RefreshNonConfirmedComposition();
            if (result == 2 || unpinned) {
                return stillOffered(context, text) ? 1 : 3;
            }
        }
        return result;
    }

    int forgetLearning(int index, bool global) {
        if (!rime || !session_id_ || index < 0) return 0;
        auto session = rime::Service::instance().GetSession(static_cast<rime::SessionId>(session_id_));
        if (!session) return 0;
        auto* context = session->context();
        if (!context || context->composition().empty()) return 0;
        auto& segment = context->composition().back();
        if (!segment.menu) return 0;
        const auto pageSize = std::max(1, session->schema()->page_size());
        const size_t nativeIndex = global ? static_cast<size_t>(index) :
            segment.selected_index / pageSize * pageSize + index;
        auto candidate = segment.menu->GetCandidateAt(nativeIndex);
        if (!candidate) return 0;
        auto genuine = rime::Candidate::GetGenuineCandidate(candidate);
        auto phrase = rime::As<rime::Phrase>(genuine);
        if (!phrase) return 2;  // symbols, dates and other generated candidates learn nothing
        auto sentence = rime::As<rime::Sentence>(genuine);
        const bool learned = sentence ?
            std::any_of(sentence->components().begin(), sentence->components().end(),
                        [](const rime::DictEntry& e) { return e.commit_count > 0; }) :
            phrase->entry().commit_count > 0;
        // The same user dictionary the translator learns into (shared through the component pool).
        // Its records are erased, so picking the word again learns from the start. Records that are not
        // there are left alone: nothing is written for a word never learned (a deletion mark would make
        // the next pick count twice).
        auto* dictionaries = rime::Dictionary::Require("dictionary");
        auto* userDictionaries = rime::UserDictionary::Require("user_dictionary");
        const rime::Ticket ticket(session->schema(), "translator");
        rime::the<rime::Dictionary> dictionary(dictionaries ? dictionaries->Create(ticket) : nullptr);
        rime::the<rime::UserDictionary> userDictionary(userDictionaries ? userDictionaries->Create(ticket) : nullptr);
        const std::string text = candidate->text();
        // CyLM (九键长句) learns every commit too: without this the forgotten sentence came back first from CyLM's
        // learned layer even after the user dictionary forgot it, since its components then had no commits.
        const bool cylmForgot = rime::T9CylmForget(text, 300) > 0;
        bool forgotten = false;
        if (dictionary && userDictionary && dictionary->Load() && userDictionary->Load() &&
            !userDictionary->readonly()) {
            userDictionary->Attach(dictionary->primary_table(), dictionary->prism());
            // Fetch/Erase must see the previous commit, including a pending write batch shared with the translator.
            userDictionary->CommitPendingTransaction();
            forgotten = cyime::learning::ForgetPhrase(*userDictionary, *dictionary, *phrase);
            const std::string& rawInput = context->input();
            const size_t segLen = segment.end > segment.start ? segment.end - segment.start : 0;
            if ((segLen == 1 || segLen == 2) && segment.end <= rawInput.size()) {
                const std::string segKey = rawInput.substr(segment.start, segLen);
                if (cyime::IsTrackedAbbrevKey(segKey)) {
                    forgotten = userDictionary->ForgetAbbrev(segKey, phrase->text()) || forgotten;
                }
            }
            // Committing a phrase also credits each of its words (records without commits of their own).
            // Those rank the words up and build the same sentence again in its place, so the forget looked
            // like it did nothing (11-02: 妁双侧 came back after forgetting it). Forget them as well.
            if (forgotten && !sentence && !phrase->code().empty()) {
                context->RefreshNonConfirmedComposition();
                const auto menu = context->composition().empty() ? nullptr : context->composition().back().menu;
                const auto again = menu ? menu->GetCandidateAt(nativeIndex) : nullptr;
                const auto split = again && again->text() == text ?
                    rime::As<rime::Sentence>(rime::Candidate::GetGenuineCandidate(again)) : nullptr;
                if (split && split->text() == phrase->text() && split->code() == phrase->code())
                    cyime::learning::ForgetCredits(*userDictionary, *dictionary, *split);
            }
        }
        if (forgotten) {
            context->RefreshNonConfirmedComposition();
        } else {
            if (!learned && cylmForgot) {
                context->RefreshNonConfirmedComposition();
                return stillOffered(context, text) ? 1 : 3;
            }
            if (!learned) return 2;
            // Not in that dictionary (another translator's word): Rime's own deletion by the owning translator.
            if (sentence && sentence->components().size() > 1) return 0;
            if (!context->DeleteCandidate(nativeIndex)) return 0;
            // DeleteCandidate 只通知词典：词典不认这个词时（别的翻译器的词）它不刷新，候选栏要再按一个键才变。
            context->RefreshNonConfirmedComposition();
        }
        return stillOffered(context, text) ? 1 : 3;
    }

    // 长按「固定」：这个编码下排第一，固定多个按先后排（candidate_pins.cc，Windows 版同一份）。
    // 返回 -1 不能固定（没有在组词）、0 没固定、1 已固定。
    int candidatePinState(const std::string& text) {
        if (!rime || !session_id_ || text.empty()) return -1;
        auto session = rime::Service::instance().GetSession(static_cast<rime::SessionId>(session_id_));
        if (!session) return -1;
        const auto code = cyime::pins::ActiveCode(session->context());
        if (code.empty()) return -1;
        return cyime::pins::IsPinned(code, text) ? 1 : 0;
    }

    bool setCandidatePinned(const std::string& text, bool pinned) {
        if (!rime || !session_id_ || text.empty()) return false;
        auto session = rime::Service::instance().GetSession(static_cast<rime::SessionId>(session_id_));
        return session && cyime::pins::SetPinned(session->context(), text, pinned);
    }

    // 长按卡片：{固定状态（-1 不能固定、0 没固定、1 已固定）, 固定在第几位（0 排第一）, 现在排第几（0 没找到）}。
    std::vector<int> candidatePinInfo(const std::string& text) {
        const int state = candidatePinState(text);
        if (state < 0) return {state, 0, 0};
        auto session = rime::Service::instance().GetSession(static_cast<rime::SessionId>(session_id_));
        if (!session) return {-1, 0, 0};
        const auto code = cyime::pins::ActiveCode(session->context());
        return {state, std::max(0, cyime::pins::PinnedPlace(code, text)), cyime::pins::MenuPlace(session->context(), text)};
    }

    // 长按「固定在第 N 位」：这个编码下锁在第 [place] 位，没固定的词照常学习、排在空出来的位置。
    bool setCandidatePinnedAt(const std::string& text, int place) {
        if (!rime || !session_id_ || text.empty()) return false;
        auto session = rime::Service::instance().GetSession(static_cast<rime::SessionId>(session_id_));
        return session && cyime::pins::SetPinnedAt(session->context(), text, place);
    }

    bool demoteZhCandidate(const std::string& text) {
        if (text.empty() || !cyime::DemoteZhCandidate(text)) return false;
        if (rime && session_id_) {
            auto session = rime::Service::instance().GetSession(static_cast<rime::SessionId>(session_id_));
            if (session && session->context()) {
                cyime::pins::SetPinned(session->context(), text, false);
                session->context()->RefreshNonConfirmedComposition();
            }
        }
        return true;
    }

    // Erases the user dictionary records of the words `candidate` is made of (its own entry, or a
    // sentence's components), including the credit records a committed phrase leaves for its words.
    static bool forgetWords(rime::UserDictionary* userDictionary, const rime::an<rime::Candidate>& candidate) {
        bool forgotten = false;
        if (auto sentence = rime::As<rime::Sentence>(candidate)) {
            for (const auto& component : sentence->components())
                forgotten = userDictionary->Forget(component) || forgotten;
        } else if (auto phrase = rime::As<rime::Phrase>(candidate)) {
            forgotten = userDictionary->Forget(phrase->entry());
        }
        return forgotten;
    }

    // Whether `text` is still a candidate of the refreshed menu: a dictionary word stays, a self-made word is gone.
    static bool stillOffered(rime::Context* context, const std::string& text) {
        if (context->composition().empty() || !context->composition().back().menu) return false;
        const auto& menu = context->composition().back().menu;
        for (size_t i = 0; i < 300; ++i) {
            const auto candidate = menu->GetCandidateAt(i);
            if (!candidate) return false;
            if (candidate->text() == text) return true;
        }
        return false;
    }

    // librime's workspace update reads the schema list through the shared config cache, and a live
    // session's switcher keeps the old "default" config there: an incremental pass started under a live
    // session compiles the list from before the change, so a schema just turned on is not built.
    // Close the session first; reloadSessionAfterMaintenance reopens it on the same schema.
    void releaseSessionForMaintenance() {
        destroyPreviewSession();
        if (!rime || !session_id_) return;
        schema_before_maintenance_ = getCurrentSchema();
        releaseSessionBoundState();
        rime->destroy_session(session_id_);
        session_id_ = 0;
    }

    bool reloadSessionAfterMaintenance() {
        destroyPreviewSession();
        if (!rime || !initialized_ || rime->is_maintenance_mode()) return false;
        const auto schema = session_id_ ? getCurrentSchema() : schema_before_maintenance_;
        schema_before_maintenance_.clear();
        if (session_id_) {
            releaseSessionBoundState();
            rime->destroy_session(session_id_);
        }
        session_id_ = 0;
        if (!createSession()) return false;
        if (!schema.empty() && schema != getCurrentSchema()) {
            discardClearUndo();
            rime->select_schema(session_id_, schema.c_str());
            attachCommitObserver();
        }
        reapplyPageSizeIfNeeded();
        return true;
    }

    bool refineOmission() {
        if (!rime || !session_id_) return false;
        auto session = rime::Service::instance().GetSession(session_id_);
        std::string schema;
        return session && (session->schema()->config()->GetString("cyime_omission_schema", &schema) ||
                           session->schema()->config()->GetString("cyime_edit_schema", &schema)) &&
               cyime::RefineOmission(session->context());
    }

    bool refineT9Sentences() {
        if (!rime || !session_id_ || rime::T9SentenceRefinementState() != 2) return false;
        auto session = rime::Service::instance().GetSession(static_cast<rime::SessionId>(session_id_));
        if (!session || session->context()->input().empty() || session->schema()->schema_id() != "t9_pinyin") return false;
        struct RefinementScope {
            RefinementScope() { rime::T9SetRefiningSentences(true); }
            ~RefinementScope() { rime::T9SetRefiningSentences(false); }
        } scope;
        session->context()->RefreshNonConfirmedComposition();
        return true;
    }

    bool restoreSuppressedCandidate(const std::string& text) {
        if (!rime || !session_id_) return false;
        auto session = rime::Service::instance().GetSession(static_cast<rime::SessionId>(session_id_));
        if (!session) return false;
        if (!rime::GetT9SuppressionStore()->Set("t9_pinyin", text, false)) return false;
        if (session->schema()->schema_id() == "t9_pinyin")
            session->context()->RefreshNonConfirmedComposition();
        return true;
    }

    bool pageDown() {
        if (!rime || !session_id_) return false;
        return rime->process_key(session_id_, 0xFF56, 0);
    }
    
    bool pageUp() {
        if (!rime || !session_id_) return false;
        return rime->process_key(session_id_, 0xFF55, 0);
    }
    
    bool hasNextPage() {
        if (!rime || !session_id_) return false;
        RIME_STRUCT(RimeContext, context);
        if (rime->get_context(session_id_, &context)) {
            bool result = !context.menu.is_last_page;
            rime->free_context(&context);
            return result;
        }
        return false;
    }
    
    bool hasPrevPage() {
        if (!rime || !session_id_) return false;
        RIME_STRUCT(RimeContext, context);
        if (rime->get_context(session_id_, &context)) {
            bool result = context.menu.page_no > 0;
            rime->free_context(&context);
            return result;
        }
        return false;
    }

    std::string commit() {
        std::string result;
        if (!rime || !session_id_) return result;
        
        RIME_STRUCT(RimeCommit, commit);
        if (rime->get_commit(session_id_, &commit)) {
            result = commit.text ? commit.text : "";
            LOGD("commit: '%s'", result.c_str());
            rime->free_commit(&commit);
            if (!incognito_ && !result.empty()) {
                rime::T9NoteCommittedText(result);
            }
        }
        return result;
    }

    void clearComposition() {
        if (!rime || !session_id_) return;
        rime::T9CancelSentenceScores();
        setTapSpatial("");
        rime->clear_composition(session_id_);
    }

    bool toggleAsciiMode() {
        if (!rime || !session_id_) {
            LOGE("toggleAsciiMode: rime or session not available");
            return false;
        }
        
        // 获取当前 ascii_mode 状态
        RIME_STRUCT(RimeStatus, status);
        if (!rime->get_status(session_id_, &status)) {
            LOGE("toggleAsciiMode: failed to get status");
            return false;
        }
        
        bool current_ascii_mode = status.is_ascii_mode;
        rime->free_status(&status);
        
        LOGI("toggleAsciiMode: current ascii_mode=%s", current_ascii_mode ? "true" : "false");
        
        // 切换状态
        bool new_ascii_mode = !current_ascii_mode;
        
        // 使用 set_option 来设置 ascii_mode
        rime->set_option(session_id_, "ascii_mode", new_ascii_mode);
        
        // 验证是否设置成功
        RIME_STRUCT(RimeStatus, new_status);
        if (rime->get_status(session_id_, &new_status)) {
            bool result = new_status.is_ascii_mode == new_ascii_mode;
            LOGI("toggleAsciiMode: new ascii_mode=%s, result=%s",
                 new_status.is_ascii_mode ? "true" : "false",
                 result ? "success" : "failed");
            rime->free_status(&new_status);
            return result;
        }
        
        return true;
    }

    bool isAsciiMode() {
        if (!rime || !session_id_) return false;
        
        RIME_STRUCT(RimeStatus, status);
        if (rime->get_status(session_id_, &status)) {
            bool result = status.is_ascii_mode;
            rime->free_status(&status);
            return result;
        }
        return false;
    }

    bool switchSchema(const char* schema_id) {
        if (!rime || !session_id_) {
            LOGE("switchSchema: rime or session not available");
            return false;
        }
        
        LOGI("switchSchema: switching to '%s'", schema_id);
        discardClearUndo();
        
        // 直接切换方案，不验证方案是否存在（get_schema_list 不读 default.custom.yaml 的 patch）
        bool result = rime->select_schema(session_id_, schema_id);
        LOGI("select_schema result: %s", result ? "true" : "false");
        
        if (result) {
            // Non-current schema configs are weakly cached. Apply to the new live schema
            // after select_schema, otherwise its bundled menu/page_size (often 5) wins.
            reapplyPageSizeIfNeeded();
            ensureCandidateComments();
            attachCommitObserver();
            // 验证切换是否成功
            char current_schema[256];
            if (rime->get_current_schema(session_id_, current_schema, sizeof(current_schema))) {
                LOGI("Current schema after switch: %s", current_schema);
                return strcmp(current_schema, schema_id) == 0;
            }
        }
        
        return result;
    }

    void getAvailableSchemas(std::vector<std::pair<std::string, std::string>>& schemas) {
        if (!rime || !initialized_) return;
        
        RimeSchemaList schema_list = {0};
        if (rime->get_schema_list(&schema_list)) {
            LOGI("Available schemas: %zu", schema_list.size);
            for (size_t i = 0; i < schema_list.size; i++) {
                std::string id = schema_list.list[i].schema_id ? schema_list.list[i].schema_id : "";
                std::string name = schema_list.list[i].name ? schema_list.list[i].name : "";
                schemas.push_back(std::make_pair(id, name));
                LOGI("  Schema %zu: %s (%s)", i, id.c_str(), name.c_str());
            }
            rime->free_schema_list(&schema_list);
        } else {
            LOGD("No schemas available yet (deployment may still be running)");
        }
    }
    
    // 查找词汇的编码
    // 使用 reverse_lookup_dictionary API 反查字符编码
    bool lookupText(const char* text, std::string& outCode, bool primary_only) {
        if (!rime || !initialized_ || !text) return false;
        LOGD("lookupText: word='%s'", text);
        
        auto* component = rime::ReverseLookupDictionary::Require("reverse_lookup_dictionary");
        if (!component) { LOGD("lookupText: component not available"); return false; }
        auto* rldc = dynamic_cast<rime::ReverseLookupDictionaryComponent*>(component);
        if (!rldc) { LOGD("lookupText: not ReverseLookupDictionaryComponent"); return false; }
        
        // 先查当前 schema 使用的字典
        if (session_id_) {
            char schema_id[256] = {0};
            if (rime->get_current_schema(session_id_, schema_id, sizeof(schema_id))) {
                RimeConfig config = {0};
                if (rime->schema_open(schema_id, &config)) {
                    const char* dict = rime->config_get_cstring(&config, "translator/dictionary");
                    if (dict) {
                        LOGD("lookupText: schema '%s' uses dict '%s'", schema_id, dict);
                        auto d = rldc->Create(dict);
                        if (d && d->Load()) {
                            std::string r;
                            if (d->ReverseLookup(text, &r)) { outCode = r; delete d; rime->config_close(&config); return true; }
                        }
                        delete d;
                    }
                    if (primary_only) { rime->config_close(&config); return false; }
                    // 也查 reverse_lookup 字典
                    const char* rev = rime->config_get_cstring(&config, "reverse_lookup/dictionary");
                    if (rev) {
                        LOGD("lookupText: schema '%s' reverse_lookup dict '%s'", schema_id, rev);
                        auto d = rldc->Create(rev);
                        if (d && d->Load()) {
                            std::string r;
                            if (d->ReverseLookup(text, &r)) { outCode = r; delete d; rime->config_close(&config); return true; }
                        }
                        delete d;
                    }
                    rime->config_close(&config);
                }
            }
        }
        
        if (primary_only) return false;
        // fallback: 依次尝试已知编码字典
        const char* fallbacks[] = {"wubi86", "pinyin_simp", nullptr};
        for (int i = 0; fallbacks[i]; i++) {
            auto d = rldc->Create(fallbacks[i]);
            if (!d) continue;
            if (d->Load()) {
                std::string r;
                if (d->ReverseLookup(text, &r)) { outCode = r; delete d; return true; }
            }
            delete d;
        }
        
        return false;
    }
    
    bool deploy() {
        if (!rime || !initialized_) {
            LOGE("deploy: rime not available");
            return false;
        }
        
        LOGI("Starting deployment...");
        
        // 先销毁旧session
        destroyPreviewSession();
        system_dict_.reset();
        cn_en_dict_.reset();
        system_dict_schema_.clear();
        if (session_id_) {
            LOGI("Destroying old session before deployment");
            releaseSessionBoundState();
            rime->destroy_session(session_id_);
            session_id_ = 0;
        }
        
        // 删除 installation.yaml 以强制触发完整编译
        // librime 的 RimeStartMaintenance 中 installation_update 任务在
        // 检测到 installation.yaml 已存在且版本匹配时会返回 false，
        // 导致不调度任何编译任务直接返回
        std::string install_yaml(user_data_dir_ + "/installation.yaml");
        if (access(install_yaml.c_str(), F_OK) == 0) {
            LOGI("Removing existing installation.yaml to force full deployment");
            remove(install_yaml.c_str());
        }
        
        rime->start_maintenance(true);
        
        // 等待部署完成（不设超时，大词库编译可能很久）
        int wait_count = 0;
        while (rime->is_maintenance_mode()) {
            usleep(100000);  // 100ms
            wait_count++;
            if (wait_count % 10 == 0) {
                LOGI("Waiting for deployment... (%d seconds)", wait_count / 10);
            }
        }
        
        if (rime->is_maintenance_mode()) {
            LOGE("Deployment timeout!");
            return false;
        }
        
        // 重新创建session
        LOGI("Creating new session after deployment");
        session_id_ = rime->create_session();
        if (!session_id_) {
            LOGE("Failed to create session after deployment");
            return false;
        }
        LOGI("New session created: %lu", (unsigned long)session_id_);
        reapplyPageSizeIfNeeded();

        LOGI("Deployment completed successfully");
        return true;
    }
    
    // 只启停了方案、或只改了留着的方案自己的文件（其他部署输入都没变，Kotlin 侧 RimeConfigHelper.schemaListChange 判定）：不进维护状态、
    // 不把列表里每个方案的词典都读一遍算校验和（11-23 平板实测那样要 19–21 秒），只重编方案列表和新开的方案。
    // 编译会原地改写 build 里的文件（mapped_file.cc Resize），所以照旧先关会话、编完再开。任何一步失败返回 false，
    // 由调用方退回原来的维护部署。
    bool deploySchemaListChange(const std::vector<std::string>& added) {
        if (!rime || !initialized_ || rime->is_maintenance_mode()) return false;
        rime::LoadModules(rime::kDeployerModules);
        std::vector<std::string> sources;
        for (const auto& id : added) {
            const std::string user = user_data_dir_ + "/" + id + ".schema.yaml";
            const std::string shared = shared_data_dir_ + "/" + id + ".schema.yaml";
            if (access(user.c_str(), F_OK) == 0) sources.push_back(user);
            else if (access(shared.c_str(), F_OK) == 0) sources.push_back(shared);
            else {
                LOGE("deploySchemaListChange: no source for %s", id.c_str());
                return false;
            }
        }
        releaseSessionForMaintenance();
        // 方案列表按秒级修改时间判断要不要重编（11-15 首道双拼一直不在列表里）：删掉编出的列表，保证重编。
        const std::string compiled_list = user_data_dir_ + "/build/default.yaml";
        remove(compiled_list.c_str());
        bool ok = rime->deploy_config_file("default.yaml", "config_version");
        if (!ok) LOGE("deploySchemaListChange: default.yaml failed");
        for (size_t i = 0; i < sources.size() && ok; ++i) {
            // 改了补丁的方案也走这里：librime 按秒级修改时间判断要不要重编方案，同一秒里改两次会漏，删掉编出的方案保证重编。
            const std::string compiled = user_data_dir_ + "/build/" + added[i] + ".schema.yaml";
            remove(compiled.c_str());
            ok = rime->deploy_schema(sources[i].c_str());
            if (!ok) LOGE("deploySchemaListChange: %s failed", sources[i].c_str());
        }
        const bool reloaded = reloadSessionAfterMaintenance();
        return ok && reloaded;
    }

    bool deploySchema(const char* schemaId) {
        if (!rime || !initialized_) {
            LOGE("deploySchema: rime not available");
            return false;
        }
        
        // 确保部署模块已加载（schema_update 等任务注册在 levers 模块中）
        rime::LoadModules(rime::kDeployerModules);
        
        // 构造 .schema.yaml 文件名
        std::string schemaFile(schemaId);
        if (schemaFile.find(".schema.yaml") == std::string::npos) {
            schemaFile += ".schema.yaml";
        }
        
        // 在 user_data_dir 和 shared_data_dir 中查找 schema 文件
        std::string schemaPath;
        std::string userPath = user_data_dir_ + "/" + schemaFile;
        std::string sharedPath = shared_data_dir_ + "/" + schemaFile;
        if (access(userPath.c_str(), F_OK) == 0) {
            schemaPath = userPath;
        } else if (access(sharedPath.c_str(), F_OK) == 0) {
            schemaPath = sharedPath;
        } else {
            LOGE("deploySchema: schema file not found at %s or %s",
                 userPath.c_str(), sharedPath.c_str());
            return false;
        }
        
        LOGI("Deploying single schema: %s", schemaPath.c_str());
        
        // 先销毁旧session
        destroyPreviewSession();
        system_dict_.reset();
        cn_en_dict_.reset();
        system_dict_schema_.clear();
        if (session_id_) {
            releaseSessionBoundState();
            rime->destroy_session(session_id_);
            session_id_ = 0;
        }
        
        Bool result = rime->deploy_schema(schemaPath.c_str());
        if (!result) {
            LOGE("deploy_schema failed for: %s", schemaPath.c_str());
            // 回退：启动完整维护等待完成
            rime->start_maintenance(true);
            while (rime->is_maintenance_mode()) {
                usleep(100000);
            }
        }
        
        // 重新创建session
        session_id_ = rime->create_session();
        reapplyPageSizeIfNeeded();
        LOGI("Deploy schema completed: %s", schemaId);
        return true;
    }

    void updateLastBuildTime() {
        if (!rime || !initialized_) return;
        RimeConfig config;
        if (rime->config_open("user", &config)) {
            int now = (int)(time(nullptr));
            rime->config_set_int(&config, "var/last_build_time", now);
            LOGI("Updated last_build_time to %d", now);
            rime->config_close(&config);
        }
    }

    // 把记住的每页候选数覆盖值注入引擎（值来自 app 设置页，非 cpp 写死）：
    // 1) 修改方案配置缓存：schema_open 打开的 ConfigData 由组件按 id 弱引用共享，
    //    此处写入后，之后构造的所有 Schema 都会读到覆盖值；
    // 2) 当前会话正在使用该方案时，幂等重构造 Schema 立即生效——Schema 仅在
    //    构造时读取 menu/page_size（FetchUsefulConfigItems），只改配置对已构造的
    //    Schema 无效。旧实现只有第 1 步，部署/会话重建后无人再调 setPageSize 时
    //    候选数漂移回方案自带值（内置/第三方方案多为 PC 默认 5，不适配手机）。
    void applyPageSizeOverride(const char* schema_id) {
        if (!rime || !initialized_ || page_size_override_ <= 0 || !schema_id) return;
        // The caller may pass a pointer owned by the schema that ApplySchema replaces.
        const std::string target_schema_id(schema_id);
        schema_id = target_schema_id.c_str();
        RimeConfig config;
        if (rime->schema_open(schema_id, &config)) {
            rime->config_set_int(&config, "menu/page_size", page_size_override_);
            rime->config_close(&config);
        } else {
            LOGE("applyPageSizeOverride: schema_open failed for '%s'", schema_id);
        }
        if (!session_id_) return;
        auto session = rime::Service::instance().GetSession(
            static_cast<rime::SessionId>(session_id_));
        if (!session) return;
        auto schema = session->schema();
        // 仅当会话正用该方案时幂等刷新（重构造 Schema 读到覆盖值）；
        // 目标方案与当前不同时只写缓存，随后的 switchSchema 自然生效
        if (!schema || schema->schema_id() != schema_id) return;
        // Restarting an editor must not rebuild the same schema, clear its composition,
        // or reload all dictionaries when the effective page size already matches.
        if (schema->page_size() == page_size_override_) return;
        session->ApplySchema(new rime::Schema(target_schema_id));
        LOGI("applyPageSizeOverride: re-applied schema '%s' (menu/page_size=%d)",
             schema_id, page_size_override_);
    }

    // 会话重建（创建/部署）后重新对齐覆盖值；无覆盖值时为空操作
    void reapplyPageSizeIfNeeded() {
        if (page_size_override_ <= 0 || !session_id_ || !rime) return;
        auto session = rime::Service::instance().GetSession(
            static_cast<rime::SessionId>(session_id_));
        if (!session) return;
        auto schema = session->schema();
        if (!schema) return;
        applyPageSizeOverride(schema->schema_id().c_str());
    }

    void setPageSize(const char* schema_id, int page_size) {
        if (!rime || !initialized_) {
            LOGE("setPageSize: rime not available");
            return;
        }
        if (page_size <= 0) return;
        page_size_override_ = page_size;
        applyPageSizeOverride(schema_id);
    }

    void setOption(const char* option, Bool value) {
        if (!rime || !session_id_) {
            LOGE("setOption: rime or session not available");
            return;
        }
        rime->set_option(session_id_, option, value);
        LOGI("setOption: %s = %s", option, value ? "true" : "false");
    }

    void setNeighborMap(const char* value) {
        if (!rime || !session_id_) return;
        rime::T9SetNeighborMap(value ? value : "");
        char existing[512] = {};
        rime->get_property(session_id_, "cyime_neighbors", existing, sizeof(existing));
        if (std::string(existing) != value) rime->set_property(session_id_, "cyime_neighbors", value);
    }

    // 26 键实时逐键落点空间证据（无状态内存属性，随组合清空/整串覆盖自动清除）。
    void setTapSpatial(const char* value) {
        if (!value) return;
        rime::T9SetTapSpatial(value);
        if (!rime || !session_id_) return;
        auto session = rime::Service::instance().GetSession(static_cast<rime::SessionId>(session_id_));
        if (!session || !session->context()) return;
        auto* ctx = session->context();
        if (ctx->get_property("_cyime_tap_spatial") != value) {
            ctx->set_property("_cyime_tap_spatial", value);
        }
    }

    // 组词前已上屏的文字（"\x1e" + 文字），九键词组模型用作第一个词的上文；空串表示未知。
    void setT9LeftContext(const std::string& value) {
        if (!rime || !session_id_) return;
        rime->set_property(session_id_, "cyime_left_context", value.c_str());
    }

    Bool getOption(const char* option) {
        if (!rime || !session_id_) {
            LOGE("getOption: rime or session not available");
            return false;
        }
        Bool result = rime->get_option(session_id_, option);
        LOGD("getOption: %s = %s", option, result ? "true" : "false");
        return result;
    }

    void destroy() {
        if (rime) {
            destroyPreviewSession();
            if (session_id_) {
                releaseSessionBoundState();
                rime->destroy_session(session_id_);
                session_id_ = 0;
            }
            rime->finalize();
        }
        initialized_ = false;
    }

    // 读取方案配置中的字符串项（schema + custom.yaml patch 合并后的最终值）
    std::string getSchemaString(const char* schema_id, const char* key) {
        if (!rime || !initialized_) {
            LOGE("getSchemaString: rime not initialized");
            return "";
        }
        RimeConfig config;
        if (!rime->schema_open(schema_id, &config)) {
            return "";
        }
        std::string value;
        const char* str = rime->config_get_cstring(&config, key);
        if (str) {
            value = str;
        }
        rime->config_close(&config);
        return value;
    }

    // 读取方案配置中的列表项（schema + custom.yaml patch 合并后的最终值）
    std::vector<std::string> getSchemaList(const char* schema_id, const char* key) {
        std::vector<std::string> items;
        if (!rime || !initialized_) {
            LOGE("getSchemaList: rime not initialized");
            return items;
        }
        RimeConfig config;
        if (!rime->schema_open(schema_id, &config)) {
            return items;
        }
        RimeConfigIterator iter;
        if (rime->config_begin_list(&iter, &config, key)) {
            while (rime->config_next(&iter)) {
                const char* value = rime->config_get_cstring(&config, iter.path);
                if (value) {
                    items.emplace_back(value);
                }
            }
            rime->config_end(&iter);
        }
        rime->config_close(&config);
        return items;
    }

    // 读取 user.yaml 用户状态字符串（user_config 组件 auto_save=true）
    std::string getUserConfigString(const char* key) {
        if (!rime || !initialized_) {
            LOGE("getUserConfigString: rime not initialized");
            return "";
        }
        RimeConfig config;
        if (!rime->user_config_open("user", &config)) {
            return "";
        }
        std::string value;
        const char* str = rime->config_get_cstring(&config, key);
        if (str) {
            value = str;
        }
        rime->config_close(&config);
        return value;
    }

    // 读取 user.yaml 用户状态布尔值
    bool getUserConfigBool(const char* key) {
        if (!rime || !initialized_) return false;
        RimeConfig config;
        if (!rime->user_config_open("user", &config)) return false;
        Bool value = False;
        rime->config_get_bool(&config, key, &value);
        rime->config_close(&config);
        return value == True;
    }

    // 写 user.yaml 用户状态字符串（user_config 组件 auto_save=true）
    bool setUserConfigString(const char* key, const char* value) {
        if (!rime || !initialized_) {
            LOGE("setUserConfigString: rime not initialized");
            return false;
        }
        RimeConfig config;
        if (!rime->user_config_open("user", &config)) return false;
        bool result = rime->config_set_string(&config, key, value);
        rime->config_close(&config);
        return result;
    }

    // 写 user.yaml 用户状态布尔值
    bool setUserConfigBool(const char* key, bool value) {
        if (!rime || !initialized_) return false;
        RimeConfig config;
        if (!rime->user_config_open("user", &config)) return false;
        bool result = rime->config_set_bool(&config, key, value ? True : False);
        rime->config_close(&config);
        return result;
    }

    // 数据目录访问器（供 T9 schema 补丁注入等 JNI 逻辑读取 schema/custom.yaml）
    const std::string& get_user_data_dir() const { return user_data_dir_; }
    const std::string& get_shared_data_dir() const { return shared_data_dir_; }

private:
    struct ClearUndo {
        RimeSessionId session;
        std::string schema;
        std::string input;
        size_t caret;
        rime::Composition composition;
        rime::T9Processor* t9;
    };
    std::optional<ClearUndo> clear_undo_;
    RimeApi* rime;
    RimeSessionId session_id_ = 0;
    RimeSessionId preview_session_id_ = 0;
    std::string preview_schema_;
    uint64_t en_mem_rev_ = 0;
    std::string schema_before_maintenance_;
    bool incognito_ = false;
    std::string aux_auto_table_;
    bool aux_auto_dirty_ = false;
    std::string user_data_dir_;
    std::string shared_data_dir_;
    std::string distribution_version_ = "1.0.0";
    bool initialized_ = false;
    // app 设置的每页候选数覆盖值（<=0 表示未设置）；会话重建后由
    // reapplyPageSizeIfNeeded 重新对齐，保证不被方案自带值（PC 默认 5）漂移
    int page_size_override_ = 0;
};

extern "C" {

static jclass gRimeProcessResultClass = nullptr;
static jmethodID gRimeProcessResultCtor = nullptr;
static jclass gRimeCompositionClass = nullptr;
static jmethodID gRimeCompositionCtor = nullptr;
static jclass gRimeCandidateClass = nullptr;
static jmethodID gRimeCandidateCtor = nullptr;

static std::mutex gJniCacheMutex;

static bool ensureJniCache(JNIEnv* env) {
    if (!env || env->ExceptionCheck()) return false;
    std::lock_guard<std::mutex> lock(gJniCacheMutex);
    if (gRimeCandidateClass && gRimeCandidateCtor &&
        gRimeProcessResultClass && gRimeProcessResultCtor &&
        gRimeCompositionClass && gRimeCompositionCtor) {
        return true;
    }
    jclass candidate = nullptr;
    jclass process = nullptr;
    jclass composition = nullptr;
    jmethodID candidateCtor = nullptr;
    jmethodID processCtor = nullptr;
    jmethodID compositionCtor = nullptr;
    auto load = [&](const char* name, const char* signature, jclass& cls, jmethodID& ctor) -> bool {
        jclass local = env->FindClass(name);
        if (!local || env->ExceptionCheck()) return false;
        ctor = env->GetMethodID(local, "<init>", signature);
        if (!ctor || env->ExceptionCheck()) {
            env->DeleteLocalRef(local);
            return false;
        }
        cls = static_cast<jclass>(env->NewGlobalRef(local));
        env->DeleteLocalRef(local);
        return cls != nullptr && !env->ExceptionCheck();
    };
    const bool ok =
        load("com/kingzcheung/xime/rime/RimeCandidate",
             "(Ljava/lang/String;Ljava/lang/String;ZLjava/lang/String;Z)V",
             candidate, candidateCtor) &&
        load("com/kingzcheung/xime/rime/RimeProcessResult",
             "(ZLjava/lang/String;Ljava/lang/String;Ljava/lang/String;[Lcom/kingzcheung/xime/rime/RimeCandidate;ZZZLjava/lang/String;Ljava/lang/String;)V",
             process, processCtor) &&
        load("com/kingzcheung/xime/rime/RimeComposition",
             "(Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;[Lcom/kingzcheung/xime/rime/RimeCandidate;ZZZ)V",
             composition, compositionCtor);
    if (!ok) {
        if (candidate) env->DeleteGlobalRef(candidate);
        if (process) env->DeleteGlobalRef(process);
        if (composition) env->DeleteGlobalRef(composition);
        return false;
    }
    gRimeCandidateClass = candidate;
    gRimeCandidateCtor = candidateCtor;
    gRimeProcessResultClass = process;
    gRimeProcessResultCtor = processCtor;
    gRimeCompositionClass = composition;
    gRimeCompositionCtor = compositionCtor;
    return true;
}

// 运行时切换 verbose 日志（仅 Debug 构建生效，Release 下为空操作）
JNIEXPORT void JNICALL
Java_com_kingzcheung_xime_rime_RimeEngine_nativeSetVerboseLogging(
    JNIEnv* env,
    jobject thiz,
    jboolean enabled
) {
#if RIME_JNI_VERBOSE_LOGGING == 1
    g_rime_jni_verbose_logging = enabled;
#else
    (void)env;
    (void)thiz;
    (void)enabled;
#endif
}

// 预读词库和词组模型：引擎按页读这些映射文件，冷页要等存储读入（平板九键慢键多在等这个）。
// 只把还不在内存里的页交给内核异步读入；已在内存的页不再读，所以热的时候几乎不花时间。
// 返回交给内核去读的 KB 数，打不开返回 -1。
JNIEXPORT jlong JNICALL
Java_com_kingzcheung_xime_rime_RimeEngine_nativePrefetchFile(
    JNIEnv* env,
    jobject thiz,
    jstring path
) {
    (void)thiz;
    if (!path) return -1;
    const std::string p = CandidateUtf8(env, path);
    if (env->ExceptionCheck() || p.empty() || JniHasNullByte(p)) return -1;
    const int fd = open(p.c_str(), O_RDONLY | O_CLOEXEC);
    if (fd < 0) return -1;
    struct stat st;
    if (fstat(fd, &st) != 0) { close(fd); return -1; }
    if (st.st_size <= 0) { close(fd); return 0; }
    const size_t size = static_cast<size_t>(st.st_size);
    const size_t page = static_cast<size_t>(sysconf(_SC_PAGESIZE));
    const size_t pages = (size + page - 1) / page;
    void* map = mmap(nullptr, size, PROT_READ, MAP_SHARED, fd, 0);
    std::vector<unsigned char> resident(pages, 0);
    const bool known = map != MAP_FAILED && mincore(map, size, resident.data()) == 0;
    if (map != MAP_FAILED) munmap(map, size);
    // The kernel caps one WILLNEED request at its readahead window, so a long range goes in pieces.
    static constexpr size_t kChunk = 2 << 20;
    auto willneed = [fd](size_t offset, size_t length) {
        for (size_t at = offset; at < offset + length; at += kChunk)
            posix_fadvise(fd, static_cast<off_t>(at), static_cast<off_t>(std::min(kChunk, offset + length - at)),
                          POSIX_FADV_WILLNEED);
    };
    if (!known) {
        // Residency unknown: ask for the whole file, the kernel skips what is cached.
        willneed(0, size);
        close(fd);
        return static_cast<jlong>(size / 1024);
    }
    // Runs of missing pages, joined across short resident gaps to keep the calls few.
    constexpr size_t kJoinGap = 32;
    size_t requested = 0;
    size_t i = 0;
    while (i < pages) {
        if (resident[i] & 1) { ++i; continue; }
        size_t end = i + 1, gap = 0;
        for (size_t j = end; j < pages && gap <= kJoinGap; ++j) {
            if (resident[j] & 1) { ++gap; continue; }
            end = j + 1;
            gap = 0;
        }
        willneed(i * page, (end - i) * page);
        requested += end - i;
        i = end;
    }
    close(fd);
    return static_cast<jlong>(requested * page / 1024);
}

// 当前方案不用九键词组模型时（九键换回 26 键后收起键盘），把模型已读进本进程的页放掉。
// 文件页仍在系统缓存，下次九键打字时取回；映射本身不动，别的线程正在读也安全。
JNIEXPORT void JNICALL
Java_com_kingzcheung_xime_rime_RimeEngine_nativeReleaseT9ModelPages(
    JNIEnv* env,
    jobject thiz
) {
    (void)env;
    (void)thiz;
    T9NgramModel::ReleaseResidentPages();
}

JNIEXPORT void JNICALL
Java_com_kingzcheung_xime_rime_RimeEngine_nativeSetProcProfileEnabled(
    JNIEnv* env,
    jobject thiz,
    jboolean enabled
) {
    (void)env;
    (void)thiz;
    rime::proc_profile::SetEnabled(enabled == JNI_TRUE);
}

JNIEXPORT jlongArray JNICALL
Java_com_kingzcheung_xime_rime_RimeEngine_nativeGetLastProcBreakdown(
    JNIEnv* env,
    jobject thiz
) {
    (void)thiz;
    uint64_t slots[rime::proc_profile::kCount] = {};
    rime::proc_profile::Snapshot(slots);
    jlongArray arr = env->NewLongArray(rime::proc_profile::kCount);
    if (!arr) return nullptr;
    jlong values[rime::proc_profile::kCount];
    for (int i = 0; i < rime::proc_profile::kCount; ++i) values[i] = static_cast<jlong>(slots[i]);
    env->SetLongArrayRegion(arr, 0, rime::proc_profile::kCount, values);
    return arr;
}

// 词组模型在运行期间安装、替换或删除时清掉进程内路径与句柄缓存，下次按键立即重新打开 t9_ngram.lm。
JNIEXPORT void JNICALL
Java_com_kingzcheung_xime_rime_RimeEngine_nativeClearT9ModelCache(
    JNIEnv* env,
    jobject thiz
) {
    (void)env;
    (void)thiz;
    T9NgramModel::ClearCache();
    rime::T9ClearResolvedCache();
    rime::T9ReleaseSentenceScorer();
}

// 抽查文件有多少页在内存里：每 stride 页查一页，返回 0~1，打不开返回 -1。
JNIEXPORT jfloat JNICALL
Java_com_kingzcheung_xime_rime_RimeEngine_nativeResidentFraction(
    JNIEnv* env,
    jobject thiz,
    jstring path,
    jint stride
) {
    (void)thiz;
    if (!path) return -1;
    const std::string p = CandidateUtf8(env, path);
    if (env->ExceptionCheck() || p.empty() || JniHasNullByte(p)) return -1;
    const int fd = open(p.c_str(), O_RDONLY | O_CLOEXEC);
    if (fd < 0) return -1;
    struct stat st;
    if (fstat(fd, &st) != 0 || st.st_size <= 0) { close(fd); return -1; }
    const size_t size = static_cast<size_t>(st.st_size);
    const size_t page = static_cast<size_t>(sysconf(_SC_PAGESIZE));
    void* map = mmap(nullptr, size, PROT_READ, MAP_SHARED, fd, 0);
    close(fd);
    if (map == MAP_FAILED) return -1;
    const size_t step = static_cast<size_t>(std::max(1, static_cast<int>(stride)));
    size_t sampled = 0, resident = 0;
    bool ok = true;
    for (size_t at = 0; at < size; at += step * page) {
        unsigned char v = 0;
        if (mincore(static_cast<char*>(map) + at, 1, &v) != 0) { ok = false; break; }
        ++sampled;
        resident += v & 1;
    }
    munmap(map, size);
    return ok && sampled ? static_cast<jfloat>(resident) / static_cast<jfloat>(sampled) : -1;
}

// 初始化 Rime 引擎
JNIEXPORT void JNICALL
Java_com_kingzcheung_xime_rime_RimeEngine_nativeInitialize(
    JNIEnv* env,
    jobject thiz,
    jstring user_data_dir,
    jstring shared_data_dir,
    jstring distribution_version
) {
    if (!user_data_dir || !shared_data_dir) return;
    const std::string user_dir = CandidateUtf8(env, user_data_dir);
    if (env->ExceptionCheck() || user_dir.empty() || JniHasNullByte(user_dir)) return;
    const std::string shared_dir = CandidateUtf8(env, shared_data_dir);
    if (env->ExceptionCheck() || shared_dir.empty() || JniHasNullByte(shared_dir)) return;
    std::string dist_ver;
    if (distribution_version) {
        dist_ver = CandidateUtf8(env, distribution_version);
        if (env->ExceptionCheck() || JniHasNullByte(dist_ver)) return;
    }

    LOGI("Initializing Rime engine with user_dir=%s, shared_dir=%s, version=%s",
         user_dir.c_str(), shared_dir.c_str(), dist_ver.c_str());
    Rime::Instance().startup(user_dir.c_str(), shared_dir.c_str(),
                             distribution_version ? dist_ver.c_str() : nullptr);

    // 初始化 T9 数字序列用户词典持久化路径（全局唯一，不依赖 schema 部署）。
    // SetFilePath 内部 loaded_ 标志防重复 Open。
    {
        static bool t9_db_initialized = false;
        if (!t9_db_initialized) {
            rime::T9DigitUserDict::SetFilePath(user_dir + "/t9_digit.userdb");
            t9_db_initialized = true;
        }
    }
}

// 创建会话（startup 只初始化引擎，session 延迟创建）
JNIEXPORT jboolean JNICALL
Java_com_kingzcheung_xime_rime_RimeEngine_nativeCreateSession(
    JNIEnv* env,
    jobject thiz
) {
    return Rime::Instance().createSession() ? JNI_TRUE : JNI_FALSE;
}

// 检查会话是否存在
JNIEXPORT jboolean JNICALL
Java_com_kingzcheung_xime_rime_RimeEngine_nativeHasSession(
    JNIEnv* env,
    jobject thiz
) {
    return Rime::Instance().hasSession() ? JNI_TRUE : JNI_FALSE;
}

// 检查是否正在维护
JNIEXPORT jboolean JNICALL
Java_com_kingzcheung_xime_rime_RimeEngine_nativeIsMaintaining(
    JNIEnv* env,
    jobject thiz
) {
    return Rime::Instance().isMaintaining() ? JNI_TRUE : JNI_FALSE;
}

// 获取当前方案
JNIEXPORT jstring JNICALL
Java_com_kingzcheung_xime_rime_RimeEngine_nativeGetCurrentSchema(
    JNIEnv* env,
    jobject thiz
) {
    std::string schema = Rime::Instance().getCurrentSchema();
    return CandidateString(env, schema);
}

// 处理按键输入
JNIEXPORT jboolean JNICALL
Java_com_kingzcheung_xime_rime_RimeEngine_nativeProcessKey(
    JNIEnv* env,
    jobject thiz,
    jint keycode,
    jint mask
) {
    return Rime::Instance().processKey(keycode, mask) ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jobject JNICALL
Java_com_kingzcheung_xime_rime_RimeEngine_nativeProcessKeyAndGetResult(
    JNIEnv* env,
    jobject thiz,
    jint keycode,
    jint mask
) {
    if (!ensureJniCache(env)) return nullptr;

    ProcessResult result = Rime::Instance().processKeyAndGetResult(keycode, mask);

    jobjectArray candidateArray = env->NewObjectArray(
        static_cast<jsize>(result.candidates.size()), gRimeCandidateClass, nullptr);
    if (!candidateArray || env->ExceptionCheck()) return nullptr;

    for (size_t i = 0; i < result.candidates.size(); ++i) {
        jstring text = CandidateString(env, result.candidates[i].first);
        if (!text || env->ExceptionCheck()) return nullptr;
        jstring comment = CandidateString(env, result.candidates[i].second);
        if (!comment || env->ExceptionCheck()) { env->DeleteLocalRef(text); return nullptr; }
        jstring correction = i < result.corrections.size()
            ? CandidateString(env, result.corrections[i])
            : env->NewStringUTF("");
        if (!correction || env->ExceptionCheck()) {
            env->DeleteLocalRef(text);
            env->DeleteLocalRef(comment);
            return nullptr;
        }
        jobject candidate = env->NewObject(gRimeCandidateClass, gRimeCandidateCtor, text, comment,
            static_cast<jboolean>(i < result.learned.size() && result.learned[i]), correction,
            static_cast<jboolean>(i < result.compactCorrections.size() && result.compactCorrections[i]));
        env->DeleteLocalRef(text);
        env->DeleteLocalRef(comment);
        env->DeleteLocalRef(correction);
        if (!candidate || env->ExceptionCheck()) return nullptr;
        env->SetObjectArrayElement(candidateArray, static_cast<jsize>(i), candidate);
        env->DeleteLocalRef(candidate);
        if (env->ExceptionCheck()) return nullptr;
    }

    jstring jCommitted = CandidateString(env, result.committedText);
    if (!jCommitted || env->ExceptionCheck()) return nullptr;
    jstring jInput = CandidateString(env, result.inputText);
    if (!jInput || env->ExceptionCheck()) return nullptr;
    jstring jPreedit = CandidateString(env, result.preeditText);
    if (!jPreedit || env->ExceptionCheck()) return nullptr;
    jstring jT9Panel = CandidateString(env, result.t9PanelState);
    if (!jT9Panel || env->ExceptionCheck()) return nullptr;
    jstring jT9Options = CandidateString(env, result.t9SyllableOptions);
    if (!jT9Options || env->ExceptionCheck()) return nullptr;

    jobject jResult = env->NewObject(gRimeProcessResultClass, gRimeProcessResultCtor,
        result.processed ? JNI_TRUE : JNI_FALSE,
        jCommitted,
        jInput,
        jPreedit,
        candidateArray,
        result.isAsciiMode ? JNI_TRUE : JNI_FALSE,
        result.hasNextPage ? JNI_TRUE : JNI_FALSE,
        result.hasPrevPage ? JNI_TRUE : JNI_FALSE,
        jT9Panel,
        jT9Options);

    env->DeleteLocalRef(jCommitted);
    env->DeleteLocalRef(jInput);
    env->DeleteLocalRef(jPreedit);
    env->DeleteLocalRef(jT9Panel);
    env->DeleteLocalRef(jT9Options);
    env->DeleteLocalRef(candidateArray);

    return jResult;
}

JNIEXPORT jobject JNICALL
Java_com_kingzcheung_xime_rime_RimeEngine_nativeGetProcessResult(
    JNIEnv* env,
    jobject thiz,
    jboolean processed
) {
    if (!ensureJniCache(env)) return nullptr;

    ProcessResult result = Rime::Instance().readResult(processed);

    jobjectArray candidateArray = env->NewObjectArray(
        static_cast<jsize>(result.candidates.size()), gRimeCandidateClass, nullptr);
    if (!candidateArray || env->ExceptionCheck()) return nullptr;

    for (size_t i = 0; i < result.candidates.size(); ++i) {
        jstring text = CandidateString(env, result.candidates[i].first);
        if (!text || env->ExceptionCheck()) return nullptr;
        jstring comment = CandidateString(env, result.candidates[i].second);
        if (!comment || env->ExceptionCheck()) { env->DeleteLocalRef(text); return nullptr; }
        jstring correction = i < result.corrections.size()
            ? CandidateString(env, result.corrections[i])
            : env->NewStringUTF("");
        if (!correction || env->ExceptionCheck()) {
            env->DeleteLocalRef(text);
            env->DeleteLocalRef(comment);
            return nullptr;
        }
        jobject candidate = env->NewObject(gRimeCandidateClass, gRimeCandidateCtor, text, comment,
            static_cast<jboolean>(i < result.learned.size() && result.learned[i]), correction,
            static_cast<jboolean>(i < result.compactCorrections.size() && result.compactCorrections[i]));
        env->DeleteLocalRef(text);
        env->DeleteLocalRef(comment);
        env->DeleteLocalRef(correction);
        if (!candidate || env->ExceptionCheck()) return nullptr;
        env->SetObjectArrayElement(candidateArray, static_cast<jsize>(i), candidate);
        env->DeleteLocalRef(candidate);
        if (env->ExceptionCheck()) return nullptr;
    }

    jstring jCommitted = CandidateString(env, result.committedText);
    if (!jCommitted || env->ExceptionCheck()) return nullptr;
    jstring jInput = CandidateString(env, result.inputText);
    if (!jInput || env->ExceptionCheck()) return nullptr;
    jstring jPreedit = CandidateString(env, result.preeditText);
    if (!jPreedit || env->ExceptionCheck()) return nullptr;
    jstring jT9Panel = CandidateString(env, result.t9PanelState);
    if (!jT9Panel || env->ExceptionCheck()) return nullptr;
    jstring jT9Options = CandidateString(env, result.t9SyllableOptions);
    if (!jT9Options || env->ExceptionCheck()) return nullptr;

    jobject jResult = env->NewObject(gRimeProcessResultClass, gRimeProcessResultCtor,
        result.processed ? JNI_TRUE : JNI_FALSE,
        jCommitted,
        jInput,
        jPreedit,
        candidateArray,
        result.isAsciiMode ? JNI_TRUE : JNI_FALSE,
        result.hasNextPage ? JNI_TRUE : JNI_FALSE,
        result.hasPrevPage ? JNI_TRUE : JNI_FALSE,
        jT9Panel,
        jT9Options);

    env->DeleteLocalRef(jCommitted);
    env->DeleteLocalRef(jInput);
    env->DeleteLocalRef(jPreedit);
    env->DeleteLocalRef(jT9Panel);
    env->DeleteLocalRef(jT9Options);
    env->DeleteLocalRef(candidateArray);

    return jResult;
}

JNIEXPORT jstring JNICALL
Java_com_kingzcheung_xime_rime_RimeEngine_nativeConversionPreview(JNIEnv* env, jobject) {
    return CandidateString(env, Rime::Instance().conversionPreview());
}
JNIEXPORT jboolean JNICALL
Java_com_kingzcheung_xime_rime_RimeEngine_nativeHighlightCandidate(JNIEnv*, jobject, jint index) {
    return Rime::Instance().highlightCandidate(index) ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jobjectArray JNICALL
Java_com_kingzcheung_xime_rime_RimeEngine_nativeSentenceEditSnapshot(JNIEnv* env, jobject) {
    const auto values = Rime::Instance().sentenceEditSnapshot();
    jclass stringClass = env->FindClass("java/lang/String");
    if (!stringClass) return nullptr;
    auto result = env->NewObjectArray(static_cast<jsize>(values.size()), stringClass, nullptr);
    env->DeleteLocalRef(stringClass);
    if (!result || env->ExceptionCheck()) return nullptr;
    for (size_t i = 0; i < values.size(); ++i) {
        auto value = CandidateString(env, values[i]);
        if (!value || env->ExceptionCheck()) return nullptr;
        env->SetObjectArrayElement(result, static_cast<jsize>(i), value);
        env->DeleteLocalRef(value);
        if (env->ExceptionCheck()) return nullptr;
    }
    return result;
}

JNIEXPORT jobjectArray JNICALL
Java_com_kingzcheung_xime_rime_RimeEngine_nativeSentenceEditCandidates(JNIEnv* env, jobject, jstring code, jintArray selected,
    jint originalBegin, jint originalEnd) {
    std::string raw;
    if (code) {
        raw = CandidateUtf8(env, code);
        if (env->ExceptionCheck()) return nullptr;
    }
    std::vector<int> selections;
    if (selected) {
        const auto count = env->GetArrayLength(selected);
        if (env->ExceptionCheck() || count < 0) return nullptr;
        selections.resize(static_cast<size_t>(count));
        if (count > 0) {
            env->GetIntArrayRegion(selected, 0, count, selections.data());
            if (env->ExceptionCheck()) return nullptr;
        }
    }
    const auto values = code ? Rime::Instance().sentenceEditCandidates(raw, selections, originalBegin, originalEnd) : std::vector<std::string>{};
    jclass stringClass = env->FindClass("java/lang/String");
    if (!stringClass) return nullptr;
    auto result = env->NewObjectArray(static_cast<jsize>(values.size()), stringClass, nullptr);
    env->DeleteLocalRef(stringClass);
    if (!result || env->ExceptionCheck()) return nullptr;
    for (size_t i = 0; i < values.size(); ++i) {
        auto value = CandidateString(env, values[i]);
        if (!value || env->ExceptionCheck()) return nullptr;
        env->SetObjectArrayElement(result, static_cast<jsize>(i), value);
        env->DeleteLocalRef(value);
        if (env->ExceptionCheck()) return nullptr;
    }
    return result;
}

JNIEXPORT jboolean JNICALL
Java_com_kingzcheung_xime_rime_RimeEngine_nativeApplySentenceEdit(JNIEnv* env, jobject,
    jstring input, jstring sentence, jint begin, jint end, jstring code, jstring replacement, jintArray sizes, jintArray choices) {
    if (!input || !sentence || !code || !replacement || !sizes || !choices || begin < 0 || end < 0) return JNI_FALSE;
    const auto count = env->GetArrayLength(sizes);
    if (env->ExceptionCheck() || count < 0) return JNI_FALSE;
    std::vector<int> lengths(static_cast<size_t>(count));
    if (count > 0) {
        env->GetIntArrayRegion(sizes, 0, count, lengths.data());
        if (env->ExceptionCheck()) return JNI_FALSE;
    }
    const auto choiceCount = env->GetArrayLength(choices);
    if (env->ExceptionCheck() || choiceCount < 0) return JNI_FALSE;
    std::vector<int> selections(static_cast<size_t>(choiceCount));
    if (choiceCount > 0) {
        env->GetIntArrayRegion(choices, 0, choiceCount, selections.data());
        if (env->ExceptionCheck()) return JNI_FALSE;
    }
    const auto rawInput = CandidateUtf8(env, input);
    if (env->ExceptionCheck()) return JNI_FALSE;
    const auto rawSentence = CandidateUtf8(env, sentence);
    if (env->ExceptionCheck()) return JNI_FALSE;
    const auto rawCode = CandidateUtf8(env, code);
    if (env->ExceptionCheck()) return JNI_FALSE;
    const auto rawReplacement = CandidateUtf8(env, replacement);
    if (env->ExceptionCheck()) return JNI_FALSE;
    return Rime::Instance().applySentenceEdit(rawInput, rawSentence, begin, end, rawCode, rawReplacement, lengths, selections)
        ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jboolean JNICALL
Java_com_kingzcheung_xime_rime_RimeEngine_nativeAdvanceConfirmedSentenceEdit(JNIEnv*, jobject) {
    return Rime::Instance().advanceConfirmedSentenceEdit() ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jobjectArray JNICALL
Java_com_kingzcheung_xime_rime_RimeEngine_nativePinyinEditSnapshot(JNIEnv* env, jobject) {
    auto values = Rime::Instance().pinyinEditSnapshot();
    jclass stringClass = env->FindClass("java/lang/String");
    if (!stringClass) return nullptr;
    auto result = env->NewObjectArray(static_cast<jsize>(values.size()), stringClass, nullptr);
    env->DeleteLocalRef(stringClass);
    if (!result || env->ExceptionCheck()) return nullptr;
    for (size_t i = 0; i < values.size(); ++i) {
        auto value = CandidateString(env, values[i]);
        if (!value || env->ExceptionCheck()) return nullptr;
        env->SetObjectArrayElement(result, static_cast<jsize>(i), value);
        env->DeleteLocalRef(value);
        if (env->ExceptionCheck()) return nullptr;
    }
    return result;
}

JNIEXPORT jboolean JNICALL
Java_com_kingzcheung_xime_rime_RimeEngine_nativeInsertGlideCode(JNIEnv* env, jobject, jstring code) {
    if (!code) return JNI_FALSE;
    const auto raw = CandidateUtf8(env, code);
    if (env->ExceptionCheck() || raw.empty()) return JNI_FALSE;
    return Rime::Instance().insertGlideCode(raw) ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jobjectArray JNICALL
Java_com_kingzcheung_xime_rime_RimeEngine_nativeGlidePreview(JNIEnv* env, jobject, jstring code) {
    if (!code) return nullptr;
    const auto raw = CandidateUtf8(env, code);
    if (env->ExceptionCheck()) return nullptr;
    const auto values = Rime::Instance().glidePreview(raw);
    jclass stringClass = env->FindClass("java/lang/String");
    if (!stringClass) return nullptr;
    auto result = env->NewObjectArray(static_cast<jsize>(values.size()), stringClass, nullptr);
    env->DeleteLocalRef(stringClass);
    if (!result || env->ExceptionCheck()) return nullptr;
    for (size_t i = 0; i < values.size(); ++i) {
        auto value = CandidateString(env, values[i]);
        if (!value || env->ExceptionCheck()) return nullptr;
        env->SetObjectArrayElement(result, static_cast<jsize>(i), value);
        env->DeleteLocalRef(value);
        if (env->ExceptionCheck()) return nullptr;
    }
    return result;
}

JNIEXPORT jboolean JNICALL
Java_com_kingzcheung_xime_rime_RimeEngine_nativeSaveClearUndo(JNIEnv*, jobject) {
    return Rime::Instance().saveClearUndo() ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jboolean JNICALL
Java_com_kingzcheung_xime_rime_RimeEngine_nativeRestoreClearUndo(JNIEnv*, jobject) {
    return Rime::Instance().restoreClearUndo() ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT void JNICALL
Java_com_kingzcheung_xime_rime_RimeEngine_nativeDiscardClearUndo(JNIEnv*, jobject) {
    Rime::Instance().discardClearUndo();
}

JNIEXPORT void JNICALL
Java_com_kingzcheung_xime_rime_RimeEngine_nativeSetCaret(JNIEnv*, jobject, jint caret) {
    Rime::Instance().setCaret(caret);
}

JNIEXPORT jobjectArray JNICALL
Java_com_kingzcheung_xime_rime_RimeEngine_nativePinyinSyllableOptions(JNIEnv* env, jobject) {
    const auto values = Rime::Instance().pinyinSyllableOptions();
    jclass stringClass = env->FindClass("java/lang/String");
    if (!stringClass) return nullptr;
    auto result = env->NewObjectArray(values.size(), stringClass, nullptr);
    if (result) {
        for (size_t i = 0; i < values.size(); ++i) {
            auto value = CandidateString(env, values[i]);
            if (!value) break;
            env->SetObjectArrayElement(result, i, value);
            env->DeleteLocalRef(value);
            if (env->ExceptionCheck()) break;
        }
    }
    env->DeleteLocalRef(stringClass);
    return result;
}

JNIEXPORT jboolean JNICALL
Java_com_kingzcheung_xime_rime_RimeEngine_nativeSelectPinyinSyllable(
        JNIEnv* env, jobject, jstring expectedInput, jstring expectedSchema,
        jint start, jint end, jint syllableId) {
    if (!expectedInput || !expectedSchema) return JNI_FALSE;
    const auto input = CandidateUtf8(env, expectedInput);
    if (env->ExceptionCheck()) return JNI_FALSE;
    const auto schema = CandidateUtf8(env, expectedSchema);
    if (env->ExceptionCheck()) return JNI_FALSE;
    return Rime::Instance().selectPinyinSyllable(input, schema, start, end, syllableId) ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jint JNICALL
Java_com_kingzcheung_xime_rime_RimeEngine_nativePinyinSyllablesChosen(JNIEnv*, jobject) {
    return Rime::Instance().pinyinSyllablesChosen();
}

JNIEXPORT jstring JNICALL
Java_com_kingzcheung_xime_rime_RimeEngine_nativeLastChosenPinyinSyllable(JNIEnv* env, jobject) {
    const auto pinyin = Rime::Instance().lastChosenPinyinSyllable();
    return pinyin.empty() ? nullptr : CandidateString(env, pinyin);
}

JNIEXPORT jboolean JNICALL
Java_com_kingzcheung_xime_rime_RimeEngine_nativeUndoPinyinSyllable(
        JNIEnv* env, jobject, jstring expectedInput, jstring expectedSchema) {
    if (!expectedInput || !expectedSchema) return JNI_FALSE;
    const auto input = CandidateUtf8(env, expectedInput);
    if (env->ExceptionCheck()) return JNI_FALSE;
    const auto schema = CandidateUtf8(env, expectedSchema);
    if (env->ExceptionCheck()) return JNI_FALSE;
    return Rime::Instance().undoPinyinSyllable(input, schema) ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jboolean JNICALL
Java_com_kingzcheung_xime_rime_RimeEngine_nativeT9ReplaceEditableSuffix(JNIEnv* env, jobject, jstring input) {
    auto processor = rime::T9ProcessorRequire();
    if (!processor || !input) return JNI_FALSE;
    const auto value = CandidateUtf8(env, input);
    if (env->ExceptionCheck()) return JNI_FALSE;
    return processor->ReplaceEditableSuffix(value) ? JNI_TRUE : JNI_FALSE;
}

// 设置输入字符串（替代逐字符 processKey，减少 JNI 调用次数）
JNIEXPORT jboolean JNICALL
Java_com_kingzcheung_xime_rime_RimeEngine_nativeSetInput(
    JNIEnv* env,
    jobject thiz,
    jstring input
) {
    if (!input) {
        LOGE("nativeSetInput: null input");
        return JNI_FALSE;
    }
    const auto input_str = CandidateUtf8(env, input);
    if (env->ExceptionCheck()) return JNI_FALSE;
    return Rime::Instance().setInput(input_str.c_str()) ? JNI_TRUE : JNI_FALSE;
}

// 强制重算当前未确认合成（不改输入串，刷新 translator/filter 候选）
JNIEXPORT jboolean JNICALL
Java_com_kingzcheung_xime_rime_RimeEngine_nativeRefreshComposition(
    JNIEnv* env,
    jobject thiz
) {
    return Rime::Instance().refreshComposition() ? JNI_TRUE : JNI_FALSE;
}

// 一次性获取当前 composition 全部信息：input/preedit/commit/candidates/paging/ascii_mode
// 将 updateUI 所需的多次 JNI 查询合并为一次，减少 JNI 往返开销。
JNIEXPORT jobject JNICALL
Java_com_kingzcheung_xime_rime_RimeEngine_nativeGetComposition(
    JNIEnv* env,
    jobject thiz
) {
    if (!ensureJniCache(env)) return nullptr;

    CompositionResult result = Rime::Instance().getComposition();

    jobjectArray candidateArray = env->NewObjectArray(
        static_cast<jsize>(result.candidates.size()), gRimeCandidateClass, nullptr);
    if (!candidateArray || env->ExceptionCheck()) return nullptr;

    for (size_t i = 0; i < result.candidates.size(); ++i) {
        jstring text = CandidateString(env, result.candidates[i].first);
        if (!text || env->ExceptionCheck()) return nullptr;
        jstring comment = CandidateString(env, result.candidates[i].second);
        if (!comment || env->ExceptionCheck()) { env->DeleteLocalRef(text); return nullptr; }
        jstring correction = i < result.corrections.size()
            ? CandidateString(env, result.corrections[i])
            : env->NewStringUTF("");
        if (!correction || env->ExceptionCheck()) {
            env->DeleteLocalRef(text);
            env->DeleteLocalRef(comment);
            return nullptr;
        }
        jobject candidate = env->NewObject(gRimeCandidateClass, gRimeCandidateCtor, text, comment,
            static_cast<jboolean>(i < result.learned.size() && result.learned[i]), correction,
            static_cast<jboolean>(i < result.compactCorrections.size() && result.compactCorrections[i]));
        env->DeleteLocalRef(text);
        env->DeleteLocalRef(comment);
        env->DeleteLocalRef(correction);
        if (!candidate || env->ExceptionCheck()) return nullptr;
        env->SetObjectArrayElement(candidateArray, static_cast<jsize>(i), candidate);
        env->DeleteLocalRef(candidate);
        if (env->ExceptionCheck()) return nullptr;
    }

    jstring jInput = CandidateString(env, result.input);
    if (!jInput || env->ExceptionCheck()) return nullptr;
    jstring jPreedit = CandidateString(env, result.preedit);
    if (!jPreedit || env->ExceptionCheck()) return nullptr;
    jstring jCommitted = CandidateString(env, result.committedText);
    if (!jCommitted || env->ExceptionCheck()) return nullptr;

    jobject jComposition = env->NewObject(gRimeCompositionClass, gRimeCompositionCtor,
        jInput,
        jPreedit,
        jCommitted,
        candidateArray,
        result.hasNextPage ? JNI_TRUE : JNI_FALSE,
        result.hasPrevPage ? JNI_TRUE : JNI_FALSE,
        result.isAsciiMode ? JNI_TRUE : JNI_FALSE);

    env->DeleteLocalRef(jInput);
    env->DeleteLocalRef(jPreedit);
    env->DeleteLocalRef(jCommitted);
    env->DeleteLocalRef(candidateArray);

    return jComposition;
}

// 获取候选词列表
JNIEXPORT jobjectArray JNICALL
Java_com_kingzcheung_xime_rime_RimeEngine_nativeGetCandidates(
    JNIEnv* env,
    jobject thiz
) {
    std::vector<std::string> candidates;
    Rime::Instance().getCandidates(candidates);
    
    jclass stringClass = env->FindClass("java/lang/String");
    if (!stringClass) return nullptr;
    jobjectArray result = env->NewObjectArray(static_cast<jsize>(candidates.size()), stringClass, nullptr);
    env->DeleteLocalRef(stringClass);
    if (!result || env->ExceptionCheck()) return nullptr;

    for (size_t i = 0; i < candidates.size(); ++i) {
        jstring str = CandidateString(env, candidates[i]);
        if (!str || env->ExceptionCheck()) return nullptr;
        env->SetObjectArrayElement(result, static_cast<jsize>(i), str);
        env->DeleteLocalRef(str);
        if (env->ExceptionCheck()) return nullptr;
    }

    return result;
}

// 获取候选词列表（包含编码注释）
JNIEXPORT jobjectArray JNICALL
Java_com_kingzcheung_xime_rime_RimeEngine_nativeGetCandidatesWithComments(
    JNIEnv* env,
    jobject thiz
) {
    std::vector<std::pair<std::string, std::string>> candidates;
    Rime::Instance().getCandidatesWithComments(candidates);

    jclass stringClass = env->FindClass("java/lang/String");
    if (!stringClass) return nullptr;
    jclass stringArrayClass = env->FindClass("[Ljava/lang/String;");
    if (!stringArrayClass) { env->DeleteLocalRef(stringClass); return nullptr; }

    jobjectArray result = env->NewObjectArray(static_cast<jsize>(candidates.size()), stringArrayClass, nullptr);
    env->DeleteLocalRef(stringArrayClass);
    if (!result || env->ExceptionCheck()) { env->DeleteLocalRef(stringClass); return nullptr; }

    for (size_t i = 0; i < candidates.size(); ++i) {
        jobjectArray pair = env->NewObjectArray(2, stringClass, nullptr);
        if (!pair || env->ExceptionCheck()) { env->DeleteLocalRef(stringClass); return nullptr; }
        jstring text = CandidateString(env, candidates[i].first);
        if (!text || env->ExceptionCheck()) { env->DeleteLocalRef(pair); env->DeleteLocalRef(stringClass); return nullptr; }
        jstring comment = CandidateString(env, candidates[i].second);
        if (!comment || env->ExceptionCheck()) { env->DeleteLocalRef(text); env->DeleteLocalRef(pair); env->DeleteLocalRef(stringClass); return nullptr; }
        env->SetObjectArrayElement(pair, 0, text);
        env->SetObjectArrayElement(pair, 1, comment);
        env->SetObjectArrayElement(result, static_cast<jsize>(i), pair);
        env->DeleteLocalRef(text);
        env->DeleteLocalRef(comment);
        env->DeleteLocalRef(pair);
        if (env->ExceptionCheck()) { env->DeleteLocalRef(stringClass); return nullptr; }
    }
    env->DeleteLocalRef(stringClass);
    return result;
}

// 获取输入文本
JNIEXPORT jstring JNICALL
Java_com_kingzcheung_xime_rime_RimeEngine_nativeGetInput(
    JNIEnv* env,
    jobject thiz
) {
    const char* input = Rime::Instance().getInput();
    return input ? CandidateString(env, input) : env->NewStringUTF("");
}

// 选择候选词
JNIEXPORT jboolean JNICALL
Java_com_kingzcheung_xime_rime_RimeEngine_nativeSelectCandidate(
    JNIEnv* env,
    jobject thiz,
    jint index
) {
    return Rime::Instance().selectCandidate(index) ? JNI_TRUE : JNI_FALSE;
}

// 获取全量候选列表（跨页遍历，含编码注释），maxCount 为收集上限
JNIEXPORT jobjectArray JNICALL
Java_com_kingzcheung_xime_rime_RimeEngine_nativeGetAllCandidates(
    JNIEnv* env,
    jobject thiz,
    jint maxCount
) {
    std::vector<std::pair<std::string, std::string>> candidates;
    if (maxCount > 0) {
        Rime::Instance().getAllCandidates(candidates, static_cast<size_t>(maxCount));
    }

    jclass stringClass = env->FindClass("java/lang/String");
    if (!stringClass) return nullptr;
    jclass stringArrayClass = env->FindClass("[Ljava/lang/String;");
    if (!stringArrayClass) { env->DeleteLocalRef(stringClass); return nullptr; }

    jobjectArray result = env->NewObjectArray(static_cast<jsize>(candidates.size()), stringArrayClass, nullptr);
    env->DeleteLocalRef(stringArrayClass);
    if (!result || env->ExceptionCheck()) { env->DeleteLocalRef(stringClass); return nullptr; }

    for (size_t i = 0; i < candidates.size(); ++i) {
        jobjectArray pair = env->NewObjectArray(2, stringClass, nullptr);
        if (!pair || env->ExceptionCheck()) { env->DeleteLocalRef(stringClass); return nullptr; }
        jstring text = CandidateString(env, candidates[i].first);
        if (!text || env->ExceptionCheck()) { env->DeleteLocalRef(pair); env->DeleteLocalRef(stringClass); return nullptr; }
        jstring comment = CandidateString(env, candidates[i].second);
        if (!comment || env->ExceptionCheck()) { env->DeleteLocalRef(text); env->DeleteLocalRef(pair); env->DeleteLocalRef(stringClass); return nullptr; }
        env->SetObjectArrayElement(pair, 0, text);
        env->SetObjectArrayElement(pair, 1, comment);
        env->SetObjectArrayElement(result, static_cast<jsize>(i), pair);
        env->DeleteLocalRef(text);
        env->DeleteLocalRef(comment);
        env->DeleteLocalRef(pair);
        if (env->ExceptionCheck()) { env->DeleteLocalRef(stringClass); return nullptr; }
    }
    env->DeleteLocalRef(stringClass);
    return result;
}

JNIEXPORT jobjectArray JNICALL
Java_com_kingzcheung_xime_rime_RimeEngine_nativeGetCandidateBatch(
    JNIEnv* env,
    jobject thiz,
    jint offset,
    jint maxCount
) {
    std::vector<std::pair<std::string, std::string>> candidates;
    if (offset >= 0 && maxCount > 0) {
        Rime::Instance().getAllCandidates(candidates, static_cast<size_t>(maxCount), offset);
    }

    jclass stringClass = env->FindClass("java/lang/String");
    if (!stringClass) return nullptr;
    jclass stringArrayClass = env->FindClass("[Ljava/lang/String;");
    if (!stringArrayClass) { env->DeleteLocalRef(stringClass); return nullptr; }

    jobjectArray result = env->NewObjectArray(static_cast<jsize>(candidates.size()), stringArrayClass, nullptr);
    env->DeleteLocalRef(stringArrayClass);
    if (!result || env->ExceptionCheck()) { env->DeleteLocalRef(stringClass); return nullptr; }

    for (size_t i = 0; i < candidates.size(); ++i) {
        jobjectArray pair = env->NewObjectArray(2, stringClass, nullptr);
        if (!pair || env->ExceptionCheck()) { env->DeleteLocalRef(stringClass); return nullptr; }
        jstring text = CandidateString(env, candidates[i].first);
        if (!text || env->ExceptionCheck()) { env->DeleteLocalRef(pair); env->DeleteLocalRef(stringClass); return nullptr; }
        jstring comment = CandidateString(env, candidates[i].second);
        if (!comment || env->ExceptionCheck()) { env->DeleteLocalRef(text); env->DeleteLocalRef(pair); env->DeleteLocalRef(stringClass); return nullptr; }
        env->SetObjectArrayElement(pair, 0, text);
        env->SetObjectArrayElement(pair, 1, comment);
        env->SetObjectArrayElement(result, static_cast<jsize>(i), pair);
        env->DeleteLocalRef(text);
        env->DeleteLocalRef(comment);
        env->DeleteLocalRef(pair);
        if (env->ExceptionCheck()) { env->DeleteLocalRef(stringClass); return nullptr; }
    }
    env->DeleteLocalRef(stringClass);
    return result;
}

JNIEXPORT jobjectArray JNICALL
Java_com_kingzcheung_xime_rime_RimeEngine_nativeInspectCandidates(JNIEnv* env, jobject, jint limit) {
    auto rows = Rime::Instance().inspectCandidates(static_cast<size_t>(std::max(0, std::min(500, (int)limit))));
    auto strings = env->FindClass("java/lang/String");
    if (!strings) return nullptr;
    auto arrays = env->FindClass("[Ljava/lang/String;");
    if (!arrays) { env->DeleteLocalRef(strings); return nullptr; }
    auto result = env->NewObjectArray(static_cast<jsize>(rows.size()), arrays, nullptr);
    env->DeleteLocalRef(arrays);
    if (!result || env->ExceptionCheck()) { env->DeleteLocalRef(strings); return nullptr; }
    for (size_t i = 0; i < rows.size(); ++i) {
        auto row = env->NewObjectArray(static_cast<jsize>(rows[i].size()), strings, nullptr);
        if (!row || env->ExceptionCheck()) { env->DeleteLocalRef(strings); return nullptr; }
        for (size_t j = 0; j < rows[i].size(); ++j) {
            auto value = CandidateString(env, rows[i][j]);
            if (!value || env->ExceptionCheck()) { env->DeleteLocalRef(row); env->DeleteLocalRef(strings); return nullptr; }
            env->SetObjectArrayElement(row, static_cast<jsize>(j), value);
            env->DeleteLocalRef(value);
            if (env->ExceptionCheck()) { env->DeleteLocalRef(row); env->DeleteLocalRef(strings); return nullptr; }
        }
        env->SetObjectArrayElement(result, static_cast<jsize>(i), row);
        env->DeleteLocalRef(row);
        if (env->ExceptionCheck()) { env->DeleteLocalRef(strings); return nullptr; }
    }
    env->DeleteLocalRef(strings);
    return result;
}

// 按候选列表全局索引选词（跨页，供展开页本地分页点选）
JNIEXPORT jboolean JNICALL
Java_com_kingzcheung_xime_rime_RimeEngine_nativeSelectCandidateByGlobalIndex(
    JNIEnv* env,
    jobject thiz,
    jint index
) {
    return Rime::Instance().selectCandidateByGlobalIndex(index) ? JNI_TRUE : JNI_FALSE;
}

// 删除当前页候选（长按候选栏删除自造词）：标准 C API
// delete_candidate_on_current_page，index 为当前页内索引。
JNIEXPORT jboolean JNICALL
Java_com_kingzcheung_xime_rime_RimeEngine_nativeDeleteCandidateOnCurrentPage(
    JNIEnv* env,
    jobject thiz,
    jint index
) {
    return Rime::Instance().deleteCandidateOnCurrentPage(index) ? JNI_TRUE : JNI_FALSE;
}

// 按候选列表全局索引删除（跨页，供候选展开页长按删除自造词）
JNIEXPORT jboolean JNICALL
Java_com_kingzcheung_xime_rime_RimeEngine_nativeDeleteCandidateByGlobalIndex(
    JNIEnv* env,
    jobject thiz,
    jint index
) {
    return Rime::Instance().deleteCandidateByGlobalIndex(index) ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jint JNICALL
Java_com_kingzcheung_xime_rime_RimeEngine_nativeForgetCandidate(
    JNIEnv*, jobject, jint index, jboolean global) {
    return Rime::Instance().forgetCandidate(index, global);
}

JNIEXPORT jint JNICALL
Java_com_kingzcheung_xime_rime_RimeEngine_nativeCandidatePinState(JNIEnv* env, jobject, jstring text) {
    if (!text) return -1;
    return Rime::Instance().candidatePinState(CandidateUtf8(env, text));
}

JNIEXPORT jboolean JNICALL
Java_com_kingzcheung_xime_rime_RimeEngine_nativeSetCandidatePinned(
    JNIEnv* env, jobject, jstring text, jboolean pinned) {
    if (!text) return JNI_FALSE;
    return Rime::Instance().setCandidatePinned(CandidateUtf8(env, text), pinned == JNI_TRUE) ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jintArray JNICALL
Java_com_kingzcheung_xime_rime_RimeEngine_nativeCandidatePinInfo(JNIEnv* env, jobject, jstring text) {
    const auto info = text ? Rime::Instance().candidatePinInfo(CandidateUtf8(env, text)) : std::vector<int>{-1, 0, 0};
    auto result = env->NewIntArray(static_cast<jsize>(info.size()));
    if (!result) return nullptr;
    std::vector<jint> values(info.begin(), info.end());
    env->SetIntArrayRegion(result, 0, static_cast<jsize>(values.size()), values.data());
    return result;
}

JNIEXPORT jboolean JNICALL
Java_com_kingzcheung_xime_rime_RimeEngine_nativeSetCandidatePinnedAt(JNIEnv* env, jobject, jstring text, jint place) {
    if (!text) return JNI_FALSE;
    return Rime::Instance().setCandidatePinnedAt(CandidateUtf8(env, text), place) ? JNI_TRUE : JNI_FALSE;
}

// 设置页（我的短语）：按编码固定或取消固定，不需要正在组词。place 0 排第一，1… 第几位。
JNIEXPORT jboolean JNICALL
Java_com_kingzcheung_xime_rime_RimeEngine_nativePinCode(JNIEnv* env, jobject, jstring code, jstring text, jint place) {
    if (!code || !text) return JNI_FALSE;
    return cyime::pins::PinCode(CandidateUtf8(env, code), CandidateUtf8(env, text), place) ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jboolean JNICALL
Java_com_kingzcheung_xime_rime_RimeEngine_nativeUnpinCode(JNIEnv* env, jobject, jstring code, jstring text) {
    if (!code || !text) return JNI_FALSE;
    return cyime::pins::UnpinCode(CandidateUtf8(env, code), CandidateUtf8(env, text)) ? JNI_TRUE : JNI_FALSE;
}

// 所有固定，一条一行："编码<TAB>词<TAB>第几位（0 排第一）"。
JNIEXPORT jobjectArray JNICALL
Java_com_kingzcheung_xime_rime_RimeEngine_nativeListPins(JNIEnv* env, jobject) {
    const auto pins = cyime::pins::All();
    auto strings = env->FindClass("java/lang/String");
    if (!strings) return nullptr;
    auto result = env->NewObjectArray(static_cast<jsize>(pins.size()), strings, nullptr);
    env->DeleteLocalRef(strings);
    if (!result || env->ExceptionCheck()) return nullptr;
    for (size_t i = 0; i < pins.size(); ++i) {
        auto line = CandidateString(env, pins[i].code + "\t" + pins[i].text + "\t" + std::to_string(pins[i].place));
        if (!line || env->ExceptionCheck()) return nullptr;
        env->SetObjectArrayElement(result, static_cast<jsize>(i), line);
        env->DeleteLocalRef(line);
        if (env->ExceptionCheck()) return nullptr;
    }
    return result;
}

// 旧版本 26 键长按“屏蔽”的候选（cyime-hidden-candidates.txt），只供设置页恢复。
JNIEXPORT jobjectArray JNICALL
Java_com_kingzcheung_xime_rime_RimeEngine_nativeGetHiddenCandidates(JNIEnv* env, jobject) {
    const auto words = cyime::HiddenCandidates();
    auto strings = env->FindClass("java/lang/String");
    if (!strings) return nullptr;
    auto result = env->NewObjectArray(static_cast<jsize>(words.size()), strings, nullptr);
    env->DeleteLocalRef(strings);
    if (!result || env->ExceptionCheck()) return nullptr;
    for (size_t i = 0; i < words.size(); ++i) {
        auto text = CandidateString(env, words[i]);
        if (!text || env->ExceptionCheck()) return nullptr;
        env->SetObjectArrayElement(result, static_cast<jsize>(i), text);
        env->DeleteLocalRef(text);
        if (env->ExceptionCheck()) return nullptr;
    }
    return result;
}

JNIEXPORT jboolean JNICALL
Java_com_kingzcheung_xime_rime_RimeEngine_nativeRestoreHiddenCandidate(JNIEnv* env, jobject, jstring text) {
    if (!text) return JNI_FALSE;
    return cyime::RestoreCandidate(CandidateUtf8(env, text)) ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jboolean JNICALL
Java_com_kingzcheung_xime_rime_RimeEngine_nativeDemoteZhCandidate(JNIEnv* env, jobject, jstring text) {
    if (!text) return JNI_FALSE;
    return Rime::Instance().demoteZhCandidate(CandidateUtf8(env, text)) ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jboolean JNICALL
Java_com_kingzcheung_xime_rime_RimeEngine_nativeUndemoteZhCandidate(JNIEnv* env, jobject, jstring text) {
    if (!text) return JNI_FALSE;
    return cyime::UndemoteZhCandidate(CandidateUtf8(env, text)) ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jboolean JNICALL
Java_com_kingzcheung_xime_rime_RimeEngine_nativeRestoreSuppressedCandidate(
    JNIEnv* env, jobject, jstring text) {
    if (!text) return JNI_FALSE;
    return Rime::Instance().restoreSuppressedCandidate(CandidateUtf8(env, text)) ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jobjectArray JNICALL
Java_com_kingzcheung_xime_rime_RimeEngine_nativeGetSuppressedCandidates(JNIEnv* env, jobject) {
    const auto words = rime::GetT9SuppressionStore()->List("t9_pinyin");
    auto strings = env->FindClass("java/lang/String");
    if (!strings) return nullptr;
    auto result = env->NewObjectArray(static_cast<jsize>(words.size()), strings, nullptr);
    env->DeleteLocalRef(strings);
    if (!result || env->ExceptionCheck()) return nullptr;
    for (size_t i = 0; i < words.size(); ++i) {
        auto text = CandidateString(env, words[i]);
        if (!text || env->ExceptionCheck()) return nullptr;
        env->SetObjectArrayElement(result, static_cast<jsize>(i), text);
        env->DeleteLocalRef(text);
        if (env->ExceptionCheck()) return nullptr;
    }
    return result;
}

JNIEXPORT jstring JNICALL
Java_com_kingzcheung_xime_rime_RimeEngine_nativeT9ScoringStatus(JNIEnv* env, jobject) {
    return CandidateString(env, rime::T9ScoringStatus());
}

// 翻页 - 下一页
JNIEXPORT jboolean JNICALL
Java_com_kingzcheung_xime_rime_RimeEngine_nativePageDown(
    JNIEnv* env,
    jobject thiz
) {
    return Rime::Instance().pageDown() ? JNI_TRUE : JNI_FALSE;
}

// 翻页 - 上一页
JNIEXPORT jboolean JNICALL
Java_com_kingzcheung_xime_rime_RimeEngine_nativePageUp(
    JNIEnv* env,
    jobject thiz
) {
    return Rime::Instance().pageUp() ? JNI_TRUE : JNI_FALSE;
}

// 是否有下一页
JNIEXPORT jboolean JNICALL
Java_com_kingzcheung_xime_rime_RimeEngine_nativeHasNextPage(
    JNIEnv* env,
    jobject thiz
) {
    return Rime::Instance().hasNextPage() ? JNI_TRUE : JNI_FALSE;
}

// 是否有上一页
JNIEXPORT jboolean JNICALL
Java_com_kingzcheung_xime_rime_RimeEngine_nativeHasPrevPage(
    JNIEnv* env,
    jobject thiz
) {
    return Rime::Instance().hasPrevPage() ? JNI_TRUE : JNI_FALSE;
}

// 提交文本
JNIEXPORT jstring JNICALL
Java_com_kingzcheung_xime_rime_RimeEngine_nativeCommit(
    JNIEnv* env,
    jobject thiz
) {
    std::string text = Rime::Instance().commit();
    return CandidateString(env, text);
}

// 清除组合
JNIEXPORT void JNICALL
Java_com_kingzcheung_xime_rime_RimeEngine_nativeClearComposition(
    JNIEnv* env,
    jobject thiz
) {
    Rime::Instance().clearComposition();
}

// 切换中英文模式（ascii_mode）
JNIEXPORT jboolean JNICALL
Java_com_kingzcheung_xime_rime_RimeEngine_nativeToggleAsciiMode(
    JNIEnv* env,
    jobject thiz
) {
    return Rime::Instance().toggleAsciiMode() ? JNI_TRUE : JNI_FALSE;
}

// 获取当前是否为英文模式
JNIEXPORT jboolean JNICALL
Java_com_kingzcheung_xime_rime_RimeEngine_nativeIsAsciiMode(
    JNIEnv* env,
    jobject thiz
) {
    return Rime::Instance().isAsciiMode() ? JNI_TRUE : JNI_FALSE;
}

// 切换输入方案
JNIEXPORT jboolean JNICALL
Java_com_kingzcheung_xime_rime_RimeEngine_nativeSwitchSchema(
    JNIEnv* env,
    jobject thiz,
    jstring schema_id
) {
    if (!schema_id) return JNI_FALSE;
    const auto schema = CandidateUtf8(env, schema_id);
    if (env->ExceptionCheck() || schema.empty()) return JNI_FALSE;
    return Rime::Instance().switchSchema(schema.c_str()) ? JNI_TRUE : JNI_FALSE;
}

// 确保个人词库源文件存在（pack_name 形如 user_t9 -> user_t9.dict.yaml）。
// 使用排他创建避免覆盖已有个人词库。
static bool EnsureT9PackDictFile(const std::string& user_data_dir,
                                 const std::string& pack_name) {
    if (pack_name.empty()) return false;
    std::string path = user_data_dir + "/" + pack_name + ".dict.yaml";
    int fd = open(path.c_str(), O_WRONLY | O_CREAT | O_EXCL, 0644);
    if (fd < 0) {
        if (errno == EEXIST) return true;
        LOGE("T9Patches: failed to create pack dict file '%s' errno=%d", path.c_str(), errno);
        return false;
    }
    FILE* f = fdopen(fd, "wb");
    if (!f) {
        const int error = errno;
        close(fd);
        unlink(path.c_str());
        LOGE("T9Patches: fdopen pack dict failed '%s' errno=%d", path.c_str(), error);
        return false;
    }
    const std::string header =
        "# Rime dict\n"
        "---\n"
        "name: " + pack_name + "\n"
        "version: '1.0'\n"
        "sort: original\n"
        "use_preset_vocabulary: false\n"
        "...\n";
    bool ok = fwrite(header.data(), 1, header.size(), f) == header.size();
    if (fflush(f) != 0) ok = false;
    if (ok && fsync(fileno(f)) != 0) ok = false;
    if (fclose(f) != 0) ok = false;
    if (!ok) {
        unlink(path.c_str());
        LOGE("T9Patches: failed to flush pack dict file '%s'", path.c_str());
        return false;
    }
    LOGI("T9Patches: created pack dict file '%s'", path.c_str());
    return true;
}

static bool WriteFileAtomically(const std::string& path, const std::string& content) {
    std::string tmp = path + ".tmp.XXXXXX";
    int fd = mkstemp(tmp.data());
    if (fd < 0) {
        LOGE("T9Patches: mkstemp failed errno=%d", errno);
        return false;
    }
    fchmod(fd, 0644);
    FILE* f = fdopen(fd, "wb");
    if (!f) {
        const int error = errno;
        close(fd);
        unlink(tmp.c_str());
        LOGE("T9Patches: fdopen failed errno=%d", error);
        return false;
    }
    bool ok = true;
    int error = 0;
    if (!content.empty() && fwrite(content.data(), 1, content.size(), f) != content.size()) {
        ok = false;
        error = errno;
    }
    if (fflush(f) != 0) {
        if (ok) error = errno;
        ok = false;
    }
    if (ok && fsync(fileno(f)) != 0) {
        error = errno;
        ok = false;
    }
    if (fclose(f) != 0) {
        if (ok) error = errno;
        ok = false;
    }
    if (!ok) {
        unlink(tmp.c_str());
        LOGE("T9Patches: write failed errno=%d", error);
        return false;
    }
    if (rename(tmp.c_str(), path.c_str()) != 0) {
        error = errno;
        unlink(tmp.c_str());
        LOGE("T9Patches: rename failed errno=%d", error);
        return false;
    }
    return true;
}

// 判断个人词库是否尚未编译（build/<pack_name>.table.bin 缺失）。
// 用于「补丁写入后词库未编译 → 需要部署」的幂等判定：
// 编译完成后 table.bin 存在，后续不再触发部署。
static bool T9PackTableBinMissing(const std::string& user_data_dir,
                                  const std::string& pack_name) {
    if (pack_name.empty()) return false;
    std::string path = user_data_dir + "/build/" + pack_name + ".table.bin";
    FILE* f = fopen(path.c_str(), "r");
    if (f) {
        fclose(f);
        return false;
    }
    return true;
}

enum class FileReadResult { Ok, Missing, Error };

static FileReadResult ReadFileToString(const std::string& path, std::string& out) {
    FILE* f = fopen(path.c_str(), "rb");
    if (!f) {
        return errno == ENOENT ? FileReadResult::Missing : FileReadResult::Error;
    }
    std::string tmp;
    char buf[8192];
    size_t n;
    while ((n = fread(buf, 1, sizeof(buf), f)) > 0) {
        tmp.append(buf, n);
    }
    const bool readError = ferror(f) != 0;
    const bool closeError = fclose(f) != 0;
    if (readError || closeError) return FileReadResult::Error;
    out = std::move(tmp);
    return FileReadResult::Ok;
}

// 从文本中剔除含任一 needle 的行。
static std::string StripLinesContaining(const std::string& text,
                                        const std::vector<std::string>& needles) {
    std::string result;
    size_t start = 0;
    while (start < text.size()) {
        size_t nl = text.find('\n', start);
        if (nl == std::string::npos) nl = text.size();
        std::string line = text.substr(start, nl - start);
        bool drop = false;
        for (const auto& needle : needles) {
            if (line.find(needle) != std::string::npos) {
                drop = true;
                break;
            }
        }
        if (!drop) {
            result += line;
            result += '\n';
        }
        if (nl == text.size()) break;
        start = nl + 1;
    }
    return result;
}

// A dictionary pack is a Rime resource, not necessarily a generated user_* pack.
// Parse the YAML list before applying the legacy malformed-name migration, so
// ordinary named packs, block lists and an explicit empty list remain untouched.
static std::optional<std::vector<std::string>> ConfiguredDictionaryPacks(
    const std::string& yaml) {
    rime::ConfigData config;
    std::istringstream input(yaml);
    if (!config.LoadFromStream(input)) return std::nullopt;
    auto root = rime::As<rime::ConfigMap>(config.root);
    auto patch = root ? rime::As<rime::ConfigMap>(root->Get("patch")) : nullptr;
    auto packs = patch ? rime::As<rime::ConfigList>(patch->Get("translator/packs")) : nullptr;
    if (!packs) return std::nullopt;
    std::vector<std::string> names;
    for (const auto& item : *packs) {
        auto value = rime::As<rime::ConfigValue>(item);
        if (!value || value->str().empty()) return std::nullopt;
        const auto& name = value->str();
        // Only the known broken legacy user_ token is eligible for migration.
        if (name == "user_" || name.find('"') != std::string::npos) return std::nullopt;
        names.push_back(name);
    }
    return names;
}

// 确保 T9 方案 schema 补丁已注入到 custom.yaml（幂等）。
//   - 判定 T9 方案：schema_id 含 "t9"，或 schema.yaml 的 schema_id 字段含 "t9"。
//   - 补齐缺失组件：t9_processor / t9_filter / t9_date_translator /
//     t9/isDisplayOriginalPreedit / t9/enable_date_translator（schema 已有则尊重）。
//   - 修复畸形 translator/packs（个人词库），合法补丁尊重、缺失交由 PersonalDictManager。
// 返回 true 表示写入后词库/补丁尚未编译，调用方可据此触发部署。
static std::mutex gT9PatchMutex;

static jboolean DoEnsureT9SchemaPatches(
    JNIEnv* env,
    const char* schema,
    const std::string& user_data_dir,
    const std::string& shared_data_dir) {
    (void)env;
    std::lock_guard<std::mutex> lock(gT9PatchMutex);
    if (!schema || !*schema) return JNI_FALSE;
    // 读 schema.yaml（先 user_data_dir 后 shared_data_dir，兼容 .schema.yaml/.yaml）。
    std::string schema_content;
    for (const auto& ext : {".schema.yaml", ".yaml"}) {
        const auto userRes = ReadFileToString(user_data_dir + "/" + schema + ext, schema_content);
        if (userRes == FileReadResult::Ok) break;
        if (userRes == FileReadResult::Error) return JNI_FALSE;
        const auto sharedRes = ReadFileToString(shared_data_dir + "/" + schema + ext, schema_content);
        if (sharedRes == FileReadResult::Ok) break;
        if (sharedRes == FileReadResult::Error) return JNI_FALSE;
        schema_content.clear();
    }

    // 判定 T9 方案：JNI schema_id 含 "t9"，或 schema.yaml 的 schema_id 字段含 "t9"。
    bool is_t9_schema = false;
    std::string sid(schema);
    for (auto& c : sid) c = static_cast<char>(tolower(c));
    if (sid.find("t9") != std::string::npos) {
        is_t9_schema = true;
    }
    if (!is_t9_schema && !schema_content.empty()) {
        auto pos = schema_content.find("schema_id:");
        if (pos != std::string::npos) {
            auto line_end = schema_content.find('\n', pos);
            auto line = schema_content.substr(
                pos, line_end == std::string::npos ? line_end : line_end - pos);
            for (auto& c : line) c = static_cast<char>(tolower(c));
            if (line.find("t9") != std::string::npos) {
                is_t9_schema = true;
            }
        }
    }
    if (!is_t9_schema) {
        return JNI_FALSE;
    }
    // 未找到 schema 文件 → 方案可能已卸载，不写补丁。
    if (schema_content.empty()) {
        LOGI("T9Patches: schema file for '%s' not found on disk, skip", schema);
        return JNI_FALSE;
    }

    // 读 custom.yaml 已有补丁；仅文件确实不存在时才按空补丁继续，读取失败直接中止避免覆盖旧补丁。
    std::string custom_path = user_data_dir + "/" + schema + ".custom.yaml";
    std::string existing_content;
    const auto existingRes = ReadFileToString(custom_path, existing_content);
    if (existingRes == FileReadResult::Error) {
        LOGE("T9Patches: failed to read existing custom.yaml '%s'", custom_path.c_str());
        return JNI_FALSE;
    }

    // 收集需要追加的补丁行（幂等：schema 或 custom 已含该组件则跳过）。
    std::vector<std::string> patch_lines;

    // 方案自带 preedit 管理型 lua filter（如带声调方案的 super_comment_preedit，
    // HasPreeditLuaFilter 判定）→ 默认 isDisplayOriginalPreedit: true（透传，
    // 让方案 lua 管理 preedit）；否则（t9_pinyin 无声调方案）默认 false。
    // schema/custom 显式声明的 isDisplayOriginalPreedit 始终优先（下方补丁跳过）。
    const bool has_schema_preedit_filter =
        rime::t9_patch_utils::HasPreeditLuaFilter(schema_content) ||
        rime::t9_patch_utils::HasPreeditLuaFilter(existing_content);
    if (schema_content.find("t9_processor") == std::string::npos &&
        existing_content.find("t9_processor") == std::string::npos) {
        patch_lines.push_back("  \"engine/processors/@before 0\": t9_processor");
    }
    if (schema_content.find("t9_filter") == std::string::npos &&
        existing_content.find("t9_filter") == std::string::npos) {
        patch_lines.push_back("  \"engine/filters/@before 0\": t9_filter");
    }
    if (schema_content.find("isDisplayOriginalPreedit") == std::string::npos &&
        existing_content.find("isDisplayOriginalPreedit") == std::string::npos) {
        // 透传 true：避免 t9_filter 转换与方案 lua 的 preedit 管理冲突；
        // 默认 false：t9_filter 管理 preedit（无声调方案）。
        const char* preedit_default = has_schema_preedit_filter ? "true" : "false";
        patch_lines.push_back(
            std::string("  \"t9/isDisplayOriginalPreedit\": ") + preedit_default);
    }
    // t9_user_translator 已废弃（自造词调频/召回统一走 librime userdb，
    // 召回由 script_translator 的 UserDictionary 查询承担）：
    // 不再注入新补丁；老设备 custom.yaml 中的历史注入行必须清除，
    // 否则运行时每次会话都报 "error creating translator" 并跳过该组件。
    const bool has_user_translator_patch =
        existing_content.find("t9_user_translator") != std::string::npos;
    // 旧版 t9_date_translator 注入在 @before 0（曾与 user translator 抢占
    // 首位冲突，迁移到 @after 0）。
    const bool legacy_date_before0 =
        existing_content.find("\"engine/translators/@before 0\": t9_date_translator") != std::string::npos;
    if (schema_content.find("t9_date_translator") == std::string::npos &&
        (existing_content.find("t9_date_translator") == std::string::npos ||
         legacy_date_before0)) {
        patch_lines.push_back("  \"engine/translators/@after 0\": t9_date_translator");
    }
    if (schema_content.find("t9/enable_date_translator") == std::string::npos &&
        existing_content.find("t9/enable_date_translator") == std::string::npos) {
        patch_lines.push_back("  \"t9/enable_date_translator\": true");
    }

    // 清理已废弃的 enable_abbrev_recall 产物
    const bool has_derive = existing_content.find("derive/^([a-z])") != std::string::npos;
    const bool has_abbrev_custom = existing_content.find("enable_abbrev_recall") != std::string::npos;
    bool need_remove_derive = has_derive || has_abbrev_custom;

    // translator/packs 个人词库：合法保留 / 畸形修复 / 缺失交由 PersonalDictManager。
    const std::string packs_name = "user_" + rime::t9_patch_utils::SanitizePackName(schema);
    bool need_packs_patch = false;
    std::string actual_pack_name;  // 实际生效的个人词库名（用于词库编译判定）
    const auto configured_packs = ConfiguredDictionaryPacks(existing_content);
    if (configured_packs) {
        if (!configured_packs->empty()) actual_pack_name = configured_packs->front();
    } else if (!packs_name.empty()) {
        switch (rime::t9_patch_utils::EvaluatePacksState(existing_content, &actual_pack_name)) {
          case rime::t9_patch_utils::PacksState::kKeep:
          case rime::t9_patch_utils::PacksState::kMissing:
            break;
          case rime::t9_patch_utils::PacksState::kRepair:
            existing_content = rime::t9_patch_utils::StripPacksLines(existing_content);
            need_packs_patch = true;
            break;
        }
    }
    if (need_packs_patch) {
        patch_lines.push_back("  \"translator/packs\": [\"" + packs_name + "\"]");
    }

    // 无改动 → 仅判断词库是否仍需编译。
    if (patch_lines.empty() && !need_remove_derive && !has_user_translator_patch) {
        const bool need_deploy = T9PackTableBinMissing(user_data_dir, actual_pack_name);
        return need_deploy ? JNI_TRUE : JNI_FALSE;
    }

    // 清理废弃的 enable_abbrev_recall 产物：移除 derive 简拼行和开关行。
    std::string base = existing_content;
    if (need_remove_derive) {
        base = StripLinesContaining(base, {"derive/^([a-z])", "derive/^([zcs]h)", "enable_abbrev_recall"});
    }
    // 迁移旧版 translators/@before 0 的 date 行（与 user 冲突）
    if (legacy_date_before0) {
        base = StripLinesContaining(base, {"engine/translators/@before 0"});
    }
    // 迁移：清除已废弃 t9_user_translator 的历史注入行（组件已从模块移除）。
    if (has_user_translator_patch) {
        base = StripLinesContaining(base, {"t9_user_translator"});
    }

    // 剥离末尾 "..." 与空白，使追加的 patch 被 RIME 正常解析。
    while (!base.empty() && (base.back() == '\n' || base.back() == '\r' || base.back() == ' ')) {
        base.pop_back();
    }
    if (base.size() >= 3 && base.substr(base.size() - 3) == "...") {
        base.resize(base.size() - 3);
        while (!base.empty() && (base.back() == '\n' || base.back() == '\r' || base.back() == ' ')) {
            base.pop_back();
        }
    }

    std::string patch_content;
    for (const auto& line : patch_lines) {
        patch_content += line;
        patch_content += '\n';
    }

    std::string new_content;
    if (base.empty()) {
        new_content = "patch:\n" + patch_content;
    } else if (base.find("\npatch:") != std::string::npos || base.find("patch:") == 0) {
        new_content = base;
        if (new_content.back() != '\n') new_content += '\n';
        new_content += patch_content;
    } else {
        new_content = base;
        if (new_content.back() != '\n') new_content += '\n';
        new_content += "\n\npatch:\n" + patch_content;
    }

    // 需要新建个人词库时先确保词库源文件存在，再原子发布引用它的 custom.yaml。
    if (need_packs_patch) {
        if (!EnsureT9PackDictFile(user_data_dir, packs_name)) {
            return JNI_FALSE;
        }
        actual_pack_name = packs_name;
    }

    if (!WriteFileAtomically(custom_path, new_content)) {
        LOGE("T9Patches: atomic write failed '%s'", custom_path.c_str());
        return JNI_FALSE;
    }

    LOGI("T9Patches: applied '%s' (packs=%s)", schema,
         actual_pack_name.c_str());

    // 返回 true 表示词库/补丁尚未编译，调用方可据此触发部署。
    const bool need_deploy =
        T9PackTableBinMissing(user_data_dir, actual_pack_name);
    return need_deploy ? JNI_TRUE : JNI_FALSE;
}

// 引擎已初始化路径：目录取自 Rime::Instance()
JNIEXPORT jboolean JNICALL
Java_com_kingzcheung_xime_rime_RimeEngine_nativeEnsureT9SchemaPatches(
    JNIEnv* env,
    jobject thiz,
    jstring schema_id
) {
    if (!schema_id) return JNI_FALSE;
    const auto schema = CandidateUtf8(env, schema_id);
    if (env->ExceptionCheck() || schema.empty()) return JNI_FALSE;
    return DoEnsureT9SchemaPatches(env, schema.c_str(),
        Rime::Instance().get_user_data_dir(),
        Rime::Instance().get_shared_data_dir());
}

// 获取可用方案列表
JNIEXPORT jobjectArray JNICALL
Java_com_kingzcheung_xime_rime_RimeEngine_nativeGetAvailableSchemas(
    JNIEnv* env,
    jobject thiz
) {
    std::vector<std::pair<std::string, std::string>> schemas;
    Rime::Instance().getAvailableSchemas(schemas);
    
    jclass stringClass = env->FindClass("java/lang/String");
    if (!stringClass) return nullptr;
    
    jobjectArray result = env->NewObjectArray(static_cast<jsize>(schemas.size()), stringClass, nullptr);
    env->DeleteLocalRef(stringClass);
    if (!result || env->ExceptionCheck()) return nullptr;
    
    for (size_t i = 0; i < schemas.size(); ++i) {
        jstring str = CandidateString(env, schemas[i].first);
        if (!str || env->ExceptionCheck()) return nullptr;
        env->SetObjectArrayElement(result, static_cast<jsize>(i), str);
        env->DeleteLocalRef(str);
        if (env->ExceptionCheck()) return nullptr;
    }
    
    return result;
}

// 读取方案配置列表项（schema + custom.yaml patch 合并后的最终值）
JNIEXPORT jobjectArray JNICALL
Java_com_kingzcheung_xime_rime_RimeEngine_nativeGetSchemaList(
    JNIEnv* env,
    jobject thiz,
    jstring schema_id,
    jstring key
) {
    if (!schema_id || !key) return nullptr;
    const auto schema = CandidateUtf8(env, schema_id);
    if (env->ExceptionCheck()) return nullptr;
    const auto key_str = CandidateUtf8(env, key);
    if (env->ExceptionCheck()) return nullptr;
    std::vector<std::string> items = Rime::Instance().getSchemaList(schema.c_str(), key_str.c_str());

    jclass stringClass = env->FindClass("java/lang/String");
    if (!stringClass) return nullptr;

    jobjectArray result = env->NewObjectArray(static_cast<jsize>(items.size()), stringClass, nullptr);
    env->DeleteLocalRef(stringClass);
    if (!result || env->ExceptionCheck()) return nullptr;

    for (size_t i = 0; i < items.size(); ++i) {
        jstring str = CandidateString(env, items[i]);
        if (!str || env->ExceptionCheck()) return nullptr;
        env->SetObjectArrayElement(result, static_cast<jsize>(i), str);
        env->DeleteLocalRef(str);
        if (env->ExceptionCheck()) return nullptr;
    }
    return result;
}

// 读取方案配置字符串项（schema + custom.yaml patch 合并后的最终值）
JNIEXPORT jstring JNICALL
Java_com_kingzcheung_xime_rime_RimeEngine_nativeGetSchemaString(
    JNIEnv* env,
    jobject thiz,
    jstring schema_id,
    jstring key
) {
    if (!schema_id || !key) return nullptr;
    const auto schema = CandidateUtf8(env, schema_id);
    if (env->ExceptionCheck()) return nullptr;
    const auto key_str = CandidateUtf8(env, key);
    if (env->ExceptionCheck()) return nullptr;
    std::string value = Rime::Instance().getSchemaString(schema.c_str(), key_str.c_str());
    return value.empty() ? nullptr : CandidateString(env, value);
}

// 读取 user.yaml 用户状态字符串
JNIEXPORT jstring JNICALL
Java_com_kingzcheung_xime_rime_RimeEngine_nativeGetUserConfigString(
    JNIEnv* env,
    jobject thiz,
    jstring key
) {
    if (!key) return nullptr;
    const auto key_str = CandidateUtf8(env, key);
    if (env->ExceptionCheck()) return nullptr;
    std::string value = Rime::Instance().getUserConfigString(key_str.c_str());
    return value.empty() ? nullptr : CandidateString(env, value);
}

// 读取 user.yaml 用户状态布尔值
JNIEXPORT jboolean JNICALL
Java_com_kingzcheung_xime_rime_RimeEngine_nativeGetUserConfigBool(
    JNIEnv* env,
    jobject thiz,
    jstring key
) {
    if (!key) return JNI_FALSE;
    const auto key_str = CandidateUtf8(env, key);
    if (env->ExceptionCheck()) return JNI_FALSE;
    return Rime::Instance().getUserConfigBool(key_str.c_str()) ? JNI_TRUE : JNI_FALSE;
}

// 写 user.yaml 用户状态字符串
JNIEXPORT jboolean JNICALL
Java_com_kingzcheung_xime_rime_RimeEngine_nativeSetUserConfigString(
    JNIEnv* env,
    jobject thiz,
    jstring key,
    jstring value
) {
    if (!key || !value) return JNI_FALSE;
    const auto key_str = CandidateUtf8(env, key);
    if (env->ExceptionCheck()) return JNI_FALSE;
    const auto value_str = CandidateUtf8(env, value);
    if (env->ExceptionCheck()) return JNI_FALSE;
    return Rime::Instance().setUserConfigString(key_str.c_str(), value_str.c_str()) ? JNI_TRUE : JNI_FALSE;
}

// 写 user.yaml 用户状态布尔值
JNIEXPORT jboolean JNICALL
Java_com_kingzcheung_xime_rime_RimeEngine_nativeSetUserConfigBool(
    JNIEnv* env,
    jobject thiz,
    jstring key,
    jboolean value
) {
    if (!key) return JNI_FALSE;
    const auto key_str = CandidateUtf8(env, key);
    if (env->ExceptionCheck()) return JNI_FALSE;
    return Rime::Instance().setUserConfigBool(key_str.c_str(), value == JNI_TRUE) ? JNI_TRUE : JNI_FALSE;
}

// 设置 Rime 选项
JNIEXPORT void JNICALL
Java_com_kingzcheung_xime_rime_RimeEngine_nativeSetOption(
    JNIEnv* env,
    jobject thiz,
    jstring option,
    jboolean value
) {
    if (!option) return;
    const auto option_str = CandidateUtf8(env, option);
    if (env->ExceptionCheck() || option_str.empty()) return;
    Rime::Instance().setOption(option_str.c_str(), value == JNI_TRUE);
}

// 无痕：不从上屏学习（主翻译器与九键用户词典），已有词库照常使用
JNIEXPORT void JNICALL
Java_com_kingzcheung_xime_rime_RimeEngine_nativeSetIncognito(
    JNIEnv* env,
    jobject thiz,
    jboolean on
) {
    Rime::Instance().setIncognito(on == JNI_TRUE);
}

// 读取 Rime 选项
JNIEXPORT void JNICALL
Java_com_kingzcheung_xime_rime_RimeEngine_nativeSetNeighborMap(JNIEnv* env, jobject, jstring value) {
    if (!value) return;
    const auto encoded = CandidateUtf8(env, value);
    if (env->ExceptionCheck()) return;
    Rime::Instance().setNeighborMap(encoded.c_str());
}

JNIEXPORT void JNICALL
Java_com_kingzcheung_xime_rime_RimeEngine_nativeSetTapSpatial(JNIEnv* env, jobject, jstring value) {
    if (!value) return;
    const auto encoded = CandidateUtf8(env, value);
    if (env->ExceptionCheck()) return;
    Rime::Instance().setTapSpatial(encoded.c_str());
}

JNIEXPORT void JNICALL
Java_com_kingzcheung_xime_rime_RimeEngine_nativeSetAuxAuto(JNIEnv* env, jobject, jbyteArray table) {
    std::string value;
    if (table) {
        const jsize length = env->GetArrayLength(table);
        if (env->ExceptionCheck() || length < 0) return;
        value.resize(static_cast<size_t>(length));
        if (length > 0) {
            env->GetByteArrayRegion(table, 0, length, reinterpret_cast<jbyte*>(&value[0]));
            if (env->ExceptionCheck()) return;
        }
    }
    Rime::Instance().setAuxAuto(std::move(value));
}

// 组词前已上屏的文字；null 表示未知（不提供上文）。
JNIEXPORT void JNICALL
Java_com_kingzcheung_xime_rime_RimeEngine_nativeSetT9LeftContext(JNIEnv* env, jobject, jstring text) {
    std::string value;
    if (text) {
        auto converted = CandidateUtf8(env, text);
        if (env->ExceptionCheck()) return;
        value = std::string("\x1e") + converted;
    }
    Rime::Instance().setT9LeftContext(value);
}

JNIEXPORT jboolean JNICALL
Java_com_kingzcheung_xime_rime_RimeEngine_nativeGetOption(
    JNIEnv* env,
    jobject thiz,
    jstring option
) {
    if (!option) return JNI_FALSE;
    const auto option_str = CandidateUtf8(env, option);
    if (env->ExceptionCheck() || option_str.empty()) return JNI_FALSE;
    return Rime::Instance().getOption(option_str.c_str()) ? JNI_TRUE : JNI_FALSE;
}

// 销毁引擎
JNIEXPORT void JNICALL
Java_com_kingzcheung_xime_rime_RimeEngine_nativeDestroy(
    JNIEnv* env,
    jobject thiz
) {
    LOGI("Destroying Rime engine");
    // 销毁前仅关闭 T9 数字词典并释放文件锁，避免 Compact 后重新 Open 占用备份恢复目录。
    rime::T9DigitUserDict::CloseDb();
    Rime::Instance().destroy();
}

// 部署
JNIEXPORT void JNICALL
Java_com_kingzcheung_xime_rime_RimeEngine_nativeReleaseSessionForMaintenance(JNIEnv*, jobject) {
    Rime::Instance().releaseSessionForMaintenance();
}

JNIEXPORT jboolean JNICALL
Java_com_kingzcheung_xime_rime_RimeEngine_nativeReloadSessionAfterMaintenance(JNIEnv*, jobject) {
    return Rime::Instance().reloadSessionAfterMaintenance() ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jint JNICALL
Java_com_kingzcheung_xime_rime_RimeEngine_nativeT9RefinementState(JNIEnv*, jobject) {
    return rime::T9SentenceRefinementState();
}
JNIEXPORT jboolean JNICALL
Java_com_kingzcheung_xime_rime_RimeEngine_nativeRefineOmission(JNIEnv*, jobject) {
    return Rime::Instance().refineOmission() ? JNI_TRUE : JNI_FALSE;
}

extern "C" JNIEXPORT jboolean JNICALL
Java_com_kingzcheung_xime_rime_RimeEngine_nativeRefineT9Sentences(JNIEnv*, jobject) {
    return Rime::Instance().refineT9Sentences() ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jboolean JNICALL
Java_com_kingzcheung_xime_rime_RimeEngine_nativeDeploy(
    JNIEnv* env,
    jobject thiz
) {
    LOGI("Deploying Rime engine");
    return Rime::Instance().deploy() ? JNI_TRUE : JNI_FALSE;
}

// 启动维护（词库编译/刷新），返回是否成功启动部署
JNIEXPORT jboolean JNICALL
Java_com_kingzcheung_xime_rime_RimeEngine_nativeStartMaintenance(
    JNIEnv* env,
    jobject thiz,
    jboolean full
) {
    Bool result = Rime::Instance().startMaintenance(full == JNI_TRUE);
    return result ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT void JNICALL
Java_com_kingzcheung_xime_rime_RimeEngine_nativeJoinMaintenance(JNIEnv*, jobject) {
    rime_get_api()->join_maintenance_thread();
}

JNIEXPORT jboolean JNICALL
Java_com_kingzcheung_xime_rime_RimeEngine_nativeDeploySchemaListChange(JNIEnv* env, jobject, jobjectArray added) {
    std::vector<std::string> ids;
    const jsize count = added ? env->GetArrayLength(added) : 0;
    if (env->ExceptionCheck() || count < 0) return JNI_FALSE;
    for (jsize i = 0; i < count; ++i) {
        auto item = static_cast<jstring>(env->GetObjectArrayElement(added, i));
        if (env->ExceptionCheck()) return JNI_FALSE;
        if (!item) continue;
        auto value = CandidateUtf8(env, item);
        env->DeleteLocalRef(item);
        if (env->ExceptionCheck()) return JNI_FALSE;
        if (!value.empty()) ids.push_back(std::move(value));
    }
    return Rime::Instance().deploySchemaListChange(ids) ? JNI_TRUE : JNI_FALSE;
}

// 更新 last_build_time 为当前时间，避免下次增量检测误判
JNIEXPORT void JNICALL
Java_com_kingzcheung_xime_rime_RimeEngine_nativeUpdateLastBuildTime(
    JNIEnv* env,
    jobject thiz
) {
    Rime::Instance().updateLastBuildTime();
}

// 部署单个方案
JNIEXPORT jboolean JNICALL
Java_com_kingzcheung_xime_rime_RimeEngine_nativeDeploySchema(
    JNIEnv* env,
    jobject thiz,
    jstring schema_id
) {
    if (!schema_id) return JNI_FALSE;
    const auto schema_id_str = CandidateUtf8(env, schema_id);
    if (env->ExceptionCheck() || schema_id_str.empty()) return JNI_FALSE;
    
    LOGI("Deploying schema: %s", schema_id_str.c_str());
    
    // 构建 schema 文件路径
    Rime::Instance().deploySchema(schema_id_str.c_str());
    return JNI_TRUE;
}

// 查询词汇编码
JNIEXPORT jstring JNICALL
Java_com_kingzcheung_xime_rime_RimeEngine_nativeLookupText(
    JNIEnv* env,
    jobject thiz,
    jstring text, jboolean primary_only
) {
    if (!text) return env->NewStringUTF("");
    const auto input = CandidateUtf8(env, text);
    if (env->ExceptionCheck()) return nullptr;
    std::string code;
    bool found = Rime::Instance().lookupText(input.c_str(), code, primary_only == JNI_TRUE);
    if (found && !code.empty()) {
        return CandidateString(env, code);
    }
    return env->NewStringUTF("");
}

// 语音等不经 Rime 候选的文字跟「繁体输出」走：用方案 traditionalization 同一份 OpenCC 配置整句转换，
// 和打字出的字是同一张表。与 Rime 会话无关，不占 rimeLock，单独一把锁；转换器第一次用时加载，之后常驻。
// 繁体联想要简转繁、繁转简两份配置来回用，按路径各留一个转换器，不互相挤掉重载。
// 配置加载失败时记住失败的路径，原样返回，不每个临时结果都重试。
static std::mutex g_openccMutex;
static std::map<std::string, opencc::ConverterPtr> g_openccConverters;
static std::set<std::string> g_openccFailed;

JNIEXPORT jstring JNICALL
Java_com_kingzcheung_xime_rime_RimeEngine_nativeOpenccConvert(
    JNIEnv* env,
    jobject thiz,
    jstring config_path, jstring text
) {
    const std::string path = CandidateUtf8(env, config_path);
    if (env->ExceptionCheck()) return text;
    const std::string input = CandidateUtf8(env, text);
    if (env->ExceptionCheck()) return text;
    if (path.empty() || JniHasNullByte(path) || input.empty()) return text;
    std::lock_guard<std::mutex> lock(g_openccMutex);
    if (g_openccFailed.count(path)) return text;
    try {
        opencc::ConverterPtr& converter = g_openccConverters[path];
        if (!converter) {
            opencc::Config config;
            converter = config.NewFromFile(path);
        }
        return CandidateString(env, converter->Convert(input));
    } catch (const std::exception& e) {
        LOGE("opencc convert failed (%s): %s", path.c_str(), e.what());
    } catch (...) {
        LOGE("opencc convert failed (%s)", path.c_str());
    }
    g_openccFailed.insert(path);
    g_openccConverters.erase(path);
    return text;
}

// 设置候选词每页数量
JNIEXPORT void JNICALL
Java_com_kingzcheung_xime_rime_RimeEngine_nativeSetPageSize(
    JNIEnv* env,
    jobject thiz,
    jstring schema_id,
    jint page_size
) {
    if (!schema_id) return;
    const auto schema = CandidateUtf8(env, schema_id);
    if (env->ExceptionCheck() || schema.empty()) return;
    Rime::Instance().setPageSize(schema.c_str(), page_size);
}

// 检查 Rime 模块是否已注册（用于测试插件集成）
JNIEXPORT jboolean JNICALL
Java_com_kingzcheung_xime_rime_RimeEngine_nativeIsModuleRegistered(
    JNIEnv* env,
    jobject thiz,
    jstring module_name
) {
    if (!module_name) return JNI_FALSE;
    const auto name = CandidateUtf8(env, module_name);
    if (env->ExceptionCheck() || name.empty()) return JNI_FALSE;
    
    bool found = false;
    RimeApi* api = rime_get_api();
    if (api && RIME_API_AVAILABLE(api, find_module)) {
        RimeModule* m = api->find_module(name.c_str());
        found = (m != nullptr);
    } else {
        RimeModule* m = RimeFindModule(name.c_str());
        found = (m != nullptr);
    }
    
    LOGI("Module check: '%s' -> %s", name.c_str(), found ? "FOUND" : "NOT FOUND");
    return found ? JNI_TRUE : JNI_FALSE;
  }

// ═══════════════════════════════════════════════════════════
// T9 Processor JNI 接口
// ═══════════════════════════════════════════════════════════

// 右选候选：根据候选拼音与文本长度执行右侧选词（消费计算）。
// 委托给 T9RightCommitHandler 三层消费算法（设计稿 §6.2）。
// 注：传入候选拼音注释（comment）、候选文本与候选词字数，而非索引，避免翻页后索引错位。
// 用户词典调频不在此处进行——由 Kotlin 在 full commit 上屏后经 nativeT9Memorize 单独调用。
JNIEXPORT jboolean JNICALL
Java_com_kingzcheung_xime_rime_RimeEngine_nativeT9SelectCandidate(
    JNIEnv* env,
    jobject thiz,
    jstring pinyin,
    jstring text,
    jint text_length
) {
    rime::T9Processor* proc = rime::T9ProcessorRequire();
    if (!proc) {
        LOGE("nativeT9SelectCandidate: no active T9Processor");
        return JNI_FALSE;
    }
    if (!pinyin) return JNI_FALSE;
    const auto p = CandidateUtf8(env, pinyin);
    if (env->ExceptionCheck()) return JNI_FALSE;
    const auto candidate_text = CandidateUtf8(env, text);
    if (env->ExceptionCheck()) return JNI_FALSE;
    return proc->SelectCandidate(p, candidate_text, text_length) ? JNI_TRUE : JNI_FALSE;
}

// T9 用户词典写入/回滚公共实现（memorize=true → commits=+1；false → commits=-1）。
// 调频文本与拼音由 Kotlin 在 full commit 上屏后传入（Kotlin 上屏路径为唯一真相源）。
static jboolean T9DictUpdate(JNIEnv* env, jstring text, jstring pinyin, bool memorize) {
    rime::T9Processor* proc = rime::T9ProcessorRequire();
    if (!proc) {
        LOGE("T9DictUpdate: no active T9Processor");
        return JNI_FALSE;
    }
    const auto t = CandidateUtf8(env, text);
    if (env->ExceptionCheck() || t.empty()) return JNI_FALSE;
    std::string p;
    if (pinyin) {
        p = CandidateUtf8(env, pinyin);
        if (env->ExceptionCheck()) return JNI_FALSE;
    }
    bool result = memorize ? proc->MemorizeEntry(t, p)
                           : proc->ForgetEntry(t, p);
    return result ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jboolean JNICALL
Java_com_kingzcheung_xime_rime_RimeEngine_nativeT9Memorize(
    JNIEnv* env,
    jobject thiz,
    jstring text,
    jstring pinyin
) {
    return T9DictUpdate(env, text, pinyin, true);
}

JNIEXPORT jboolean JNICALL
Java_com_kingzcheung_xime_rime_RimeEngine_nativeExportUserDict(JNIEnv* env, jobject, jstring file) {
    if (!file) return JNI_FALSE;
    const auto copy = CandidateUtf8(env, file);
    if (env->ExceptionCheck() || copy.empty() || JniHasNullByte(copy)) return JNI_FALSE;
    return Rime::Instance().exportUserDict(copy) ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jboolean JNICALL
Java_com_kingzcheung_xime_rime_RimeEngine_nativeExportUserDictForUndo(JNIEnv* env, jobject, jstring file) {
    if (!file) return JNI_FALSE;
    const auto copy = CandidateUtf8(env, file);
    if (env->ExceptionCheck() || copy.empty() || JniHasNullByte(copy)) return JNI_FALSE;
    return Rime::Instance().exportUserDict(copy, true) ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jint JNICALL
Java_com_kingzcheung_xime_rime_RimeEngine_nativeRestoreUserDict(JNIEnv* env, jobject, jstring file) {
    if (!file) return -1;
    const auto copy = CandidateUtf8(env, file);
    if (env->ExceptionCheck() || copy.empty() || JniHasNullByte(copy)) return -1;
    return Rime::Instance().restoreUserDict(copy);
}

JNIEXPORT jint JNICALL
Java_com_kingzcheung_xime_rime_RimeEngine_nativeUnlearn(JNIEnv* env, jobject, jstring rows) {
    if (!rows) return -1;
    const auto copy = CandidateUtf8(env, rows);
    if (env->ExceptionCheck()) return -1;
    return Rime::Instance().unlearn(copy);
}

JNIEXPORT jint JNICALL
Java_com_kingzcheung_xime_rime_RimeEngine_nativeLearn(JNIEnv* env, jobject, jstring rows) {
    if (!rows) return -1;
    const auto copy = CandidateUtf8(env, rows);
    if (env->ExceptionCheck()) return -1;
    return Rime::Instance().learn(copy);
}

JNIEXPORT jboolean JNICALL
Java_com_kingzcheung_xime_rime_RimeEngine_nativeT9Forget(
    JNIEnv* env,
    jobject thiz,
    jstring text,
    jstring pinyin
) {
    return T9DictUpdate(env, text, pinyin, false);
}

// 拂动固定字母：并入当前数字串并记住该位置的字母；数字串为空返回 false。
JNIEXPORT jboolean JNICALL
Java_com_kingzcheung_xime_rime_RimeEngine_nativeT9FixLetter(JNIEnv* env, jobject, jstring letter) {
    rime::T9Processor* proc = rime::T9ProcessorRequire();
    if (!proc || !letter) return JNI_FALSE;
    const auto value = CandidateUtf8(env, letter);
    if (env->ExceptionCheck() || value.size() != 1) return JNI_FALSE;
    const unsigned char c = static_cast<unsigned char>(value[0]);
    if (!std::isalpha(c)) return JNI_FALSE;
    return proc->FixLetter(value[0]) ? JNI_TRUE : JNI_FALSE;
}

// 直接选择拼音（替代 SelectSyllable 的候选索引方式）
JNIEXPORT jboolean JNICALL
Java_com_kingzcheung_xime_rime_RimeEngine_nativeT9SelectPinyinDirect(
    JNIEnv* env,
    jobject thiz,
    jstring pinyin,
    jint digit_length
) {
    rime::T9Processor* proc = rime::T9ProcessorRequire();
    if (!proc || !pinyin) return JNI_FALSE;
    const auto p = CandidateUtf8(env, pinyin);
    if (env->ExceptionCheck()) return JNI_FALSE;
    proc->SelectPinyinDirect(p, digit_length);
    return JNI_TRUE;
}

// 清空 T9Processor 全部状态（buffer + undo + state machine）+ RIME composition。
// mode=0: 仅清 RIME composition（保留 local state）
// mode=1: 清 composition + 重置 local state（clearAll 场景）
JNIEXPORT void JNICALL
Java_com_kingzcheung_xime_rime_RimeEngine_nativeT9ClearComposition(
    JNIEnv* env,
    jobject thiz,
    jint mode
) {
    rime::T9CancelSentenceScores();
    rime::T9Processor* proc = rime::T9ProcessorRequire();
    if (!proc) return;
    proc->ClearComposition(mode);
}

// 执行 T9Processor 累积的待发送引擎动作（set_input → compose / clear 等）。
// 异步 flush 模型：T9 处理器在 processKey 内只标记 pending（SendToRime），
// 真正触发引擎的调用延迟到此处执行，由应用层在 processKey 之后的
// 后台线程调用，避免引擎 compose 阻塞 UI 线程。
JNIEXPORT void JNICALL
Java_com_kingzcheung_xime_rime_RimeEngine_nativeT9FlushRimeInput(
    JNIEnv* env,
    jobject thiz
) {
    rime::T9Processor* proc = rime::T9ProcessorRequire();
    if (!proc) return;
    proc->FlushRimeInput();
}

// 获取并消费 P1 撤销 RightCommit 的计数。
// 每次 P1 撤销自增 1，Kotlin 层每次查询后自减，避免重复消费。
JNIEXPORT jint JNICALL
Java_com_kingzcheung_xime_rime_RimeEngine_nativeT9GetAndConsumeUndoneRightCommitCount(
    JNIEnv* env,
    jobject thiz
) {
    rime::T9Processor* proc = rime::T9ProcessorRequire();
    if (!proc) return 0;
    return proc->GetAndConsumeUndoneRightCommitCount();
}

// 获取 t9_processor 中的剩余数字（partial commit 后重新发送到 RIME）
JNIEXPORT jstring JNICALL
Java_com_kingzcheung_xime_rime_RimeEngine_nativeT9GetRemainingDigits(
    JNIEnv* env,
    jobject thiz
) {
    rime::T9Processor* proc = rime::T9ProcessorRequire();
    if (!proc) return env->NewStringUTF("");
    std::string digits = proc->GetRemainingDigits();
    return env->NewStringUTF(digits.c_str());
}

// 获取左侧面板状态（格式：STATE;PINYIN;DIGIT_LEN;SEL_DIGITS;PANEL_DIGITS;LEFT_LOCKED）
JNIEXPORT jstring JNICALL
Java_com_kingzcheung_xime_rime_RimeEngine_nativeT9GetLeftPanelState(
    JNIEnv* env,
    jobject thiz
) {
    rime::T9Processor* proc = rime::T9ProcessorRequire();
    if (!proc) return env->NewStringUTF("IDLE;;;;;0");
    std::string state = proc->GetLeftPanelState();
    return CandidateString(env, state);
}

// 获取首音节候选列表（P3 方案 A：替代 Kotlin T9PinyinMap.firstSyllableOptions）
// 返回格式 "pinyin|digitLength" 逗号分隔，如 "ji|2,li|2,j|1,k|1,l|1"
JNIEXPORT jstring JNICALL
Java_com_kingzcheung_xime_rime_RimeEngine_nativeT9GetFirstSyllableOptions(
    JNIEnv* env,
    jobject thiz,
    jstring j_digits,
    jint j_max_results
) {
    if (!j_digits) return env->NewStringUTF("");
    const auto digits = CandidateUtf8(env, j_digits);
    if (env->ExceptionCheck()) return nullptr;

    rime::T9Processor* proc = rime::T9ProcessorRequire();
    if (!proc) {
        return env->NewStringUTF("");
    }

    std::string result = Rime::Instance().t9FirstSyllableOptionsJoined(
        proc, digits, j_max_results, proc->GetLeftPanelState(), nullptr);
    return CandidateString(env, result);
}

} // extern "C"
