#include "t9_sentence_rescore.h"
#include "proc_profile.h"

#include <algorithm>
#include <atomic>
#include <chrono>
#include <cmath>
#include <cstdio>
#include <cstdlib>
#include <cstring>
#include <fstream>
#include <functional>
#include <limits>
#include <mutex>
#include <set>
#include <sys/stat.h>
#include <unordered_map>
#include <unordered_set>
#include <vector>

#include <learned_evidence.h>
#include <rime/dict/dictionary.h>
#include <rime/dict/table.h>
#include <rime/dict/user_dictionary.h>
#include <rime/gear/poet.h>
#include <rime/gear/script_translator.h>
#include <rime/gear/translator_commons.h>
#include <t9_ngram_model.h>
#include <t9_sentence_scorer.h>
#include <utf8.h>
#include "tap_spatial.h"

namespace rime {

namespace {
std::mutex g_tap_spatial_mutex;
string g_tap_spatial_encoded;
string g_tap_neighbor_encoded;

constexpr size_t kMaxPersonalZhWords = 4000;
constexpr uint32_t kMaxPersonalZhCount = 100;
constexpr uint64_t kPersonalZhDecayInterval = 2000;
constexpr double kPersonalZhBonusScale = 0.65;
constexpr double kPersonalZhBonusCap = 2.0;

inline bool IsHanCodepoint(uint32_t cp) {
  return (cp >= 0x4E00 && cp <= 0x9FFF) || (cp >= 0x3400 && cp <= 0x4DBF);
}

uint32_t DecodeUtf8Codepoint(const string& s, size_t& i) {
  const unsigned char c0 = static_cast<unsigned char>(s[i]);
  if (c0 < 0x80) {
    ++i;
    return c0;
  }
  if ((c0 & 0xE0) == 0xC0 && i + 1 < s.size()) {
    const uint32_t cp = ((c0 & 0x1F) << 6) | (static_cast<unsigned char>(s[i + 1]) & 0x3F);
    i += 2;
    return cp;
  }
  if ((c0 & 0xF0) == 0xE0 && i + 2 < s.size()) {
    const uint32_t cp = ((c0 & 0x0F) << 12) |
                        ((static_cast<unsigned char>(s[i + 1]) & 0x3F) << 6) |
                        (static_cast<unsigned char>(s[i + 2]) & 0x3F);
    i += 3;
    return cp;
  }
  if ((c0 & 0xF8) == 0xF0 && i + 3 < s.size()) {
    const uint32_t cp = ((c0 & 0x07) << 18) |
                        ((static_cast<unsigned char>(s[i + 1]) & 0x3F) << 12) |
                        ((static_cast<unsigned char>(s[i + 2]) & 0x3F) << 6) |
                        (static_cast<unsigned char>(s[i + 3]) & 0x3F);
    i += 4;
    return cp;
  }
  ++i;
  return 0;
}

size_t CountHanCharsIfPureHan(const string& text) {
  if (text.empty()) return 0;
  size_t count = 0;
  for (size_t i = 0; i < text.size();) {
    if (!IsHanCodepoint(DecodeUtf8Codepoint(text, i))) return 0;
    ++count;
  }
  return count;
}

inline double PersonalWordBonus(uint32_t commits) {
  if (commits == 0) return 0.0;
  return std::min(kPersonalZhBonusCap, kPersonalZhBonusScale * std::log1p(static_cast<double>(commits)));
}

class PersonalZhWordFreq {
 public:
  static PersonalZhWordFreq& Instance() {
    static PersonalZhWordFreq instance;
    return instance;
  }

  void SetDir(const string& dir) {
    std::lock_guard<std::mutex> lock(mu_);
    if (dir_ == dir) return;
    dir_ = dir;
    loaded_ = false;
    counts_.clear();
    total_commits_ = 0;
    last_decay_commit_ = 0;
    generation_.fetch_add(1, std::memory_order_release);
  }

  void NoteCommitted(const string& text) {
    if (text.size() < 6) return;  // At least two 3-byte UTF-8 Han characters.
    std::lock_guard<std::mutex> lock(mu_);
    if (pending_.size() >= 64) pending_.erase(pending_.begin());
    pending_.push_back(text);
    has_pending_.store(true, std::memory_order_release);
  }

  bool Decrement(const string& text) {
    if (text.empty()) return false;
    std::lock_guard<std::mutex> lock(mu_);
    // First cancel the most recent queued commit of the same text before it is drained.
    for (auto it = pending_.rbegin(); it != pending_.rend(); ++it) {
      if (*it == text) {
        pending_.erase(std::next(it).base());
        has_pending_.store(!pending_.empty(), std::memory_order_release);
        return true;
      }
    }
    EnsureLoadedLocked();
    auto it = counts_.find(text);
    if (it == counts_.end() || it->second == 0) return false;
    if (it->second > 1) {
      --it->second;
    } else {
      counts_.erase(it);
    }
    generation_.fetch_add(1, std::memory_order_release);
    SaveLocked();
    return true;
  }

  bool Forget(const string& text) {
    if (text.empty()) return false;
    std::lock_guard<std::mutex> lock(mu_);
    // Purge matching queued commits too so a forgotten word cannot resurrect on the next DrainPending().
    bool removed_pending = false;
    if (!pending_.empty()) {
      const size_t before = pending_.size();
      pending_.erase(std::remove(pending_.begin(), pending_.end(), text), pending_.end());
      removed_pending = pending_.size() != before;
      has_pending_.store(!pending_.empty(), std::memory_order_release);
    }
    EnsureLoadedLocked();
    bool erased = counts_.erase(text) > 0;
    if (erased) {
      generation_.fetch_add(1, std::memory_order_release);
      SaveLocked();
    }
    return erased || removed_pending;
  }

  void SyncSnapshot(const T9NgramModel* ngram, uint64_t& local_gen,
                    std::unordered_map<string, uint32_t>& local_counts) {
    if (has_pending_.load(std::memory_order_acquire) && ngram) {
      DrainPending(ngram);
    }
    const uint64_t cur = generation_.load(std::memory_order_acquire);
    if (local_gen == cur && loaded_.load(std::memory_order_acquire)) return;
    std::lock_guard<std::mutex> lock(mu_);
    EnsureLoadedLocked();
    local_counts = counts_;
    local_gen = generation_.load(std::memory_order_acquire);
  }

 private:
  void EnsureLoadedLocked() {
    if (loaded_.load(std::memory_order_relaxed)) return;
    loaded_.store(true, std::memory_order_release);
    if (dir_.empty()) return;
    std::ifstream in(dir_ + "/cyime_zh_word_freq.txt");
    if (!in.is_open()) return;
    string line;
    while (std::getline(in, line)) {
      while (!line.empty() && (line.back() == '\r' || line.back() == '\n')) line.pop_back();
      if (line.empty()) continue;
      if (line[0] == '#') {
        if (line.rfind("# total_commits=", 0) == 0) {
          total_commits_ = static_cast<uint64_t>(std::strtoull(line.c_str() + 16, nullptr, 10));
        } else if (line.rfind("# last_decay=", 0) == 0) {
          last_decay_commit_ = static_cast<uint64_t>(std::strtoull(line.c_str() + 13, nullptr, 10));
        }
        continue;
      }
      const size_t tab = line.find('\t');
      if (tab == string::npos || tab == 0) continue;
      const string word = line.substr(0, tab);
      const unsigned long c = std::strtoul(line.c_str() + tab + 1, nullptr, 10);
      if (c == 0) continue;
      const size_t han = CountHanCharsIfPureHan(word);
      if (han < 2 || han > 4) continue;
      counts_[word] = static_cast<uint32_t>(std::min<unsigned long>(kMaxPersonalZhCount, c));
    }
    if (!counts_.empty()) generation_.fetch_add(1, std::memory_order_release);
  }

  void SaveLocked() {
    if (dir_.empty()) return;
    if (counts_.size() > kMaxPersonalZhWords) {
      vector<std::pair<uint32_t, string>> items;
      items.reserve(counts_.size());
      for (const auto& kv : counts_) items.emplace_back(kv.second, kv.first);
      std::nth_element(items.begin(), items.begin() + (items.size() - kMaxPersonalZhWords), items.end());
      const size_t drop = items.size() - kMaxPersonalZhWords;
      for (size_t i = 0; i < drop; ++i) counts_.erase(items[i].second);
    }
    const string path = dir_ + "/cyime_zh_word_freq.txt";
    const string tmp = path + ".tmp";
    std::ofstream out(tmp, std::ios::trunc);
    if (!out.is_open()) return;
    out << "# total_commits=" << total_commits_ << '\n';
    out << "# last_decay=" << last_decay_commit_ << '\n';
    for (const auto& kv : counts_) {
      if (kv.second > 0) out << kv.first << '\t' << kv.second << '\n';
    }
    out.close();
    if (!out) return;
    if (std::rename(tmp.c_str(), path.c_str()) != 0) {
      std::remove(path.c_str());
      std::rename(tmp.c_str(), path.c_str());
    }
  }

  void RecordHanRunLocked(const string& run, bool standalone_commit, const T9NgramModel* ngram) {
    vector<size_t> at{0};
    for (size_t i = 0; i < run.size();) {
      DecodeUtf8Codepoint(run, i);
      at.push_back(i);
    }
    const size_t n = at.size() - 1;
    if (n < 2) return;
    if (n <= 4 && (standalone_commit || ngram->Id(run) != ::T9NgramModel::kUnseen)) {
      uint32_t& c = counts_[run];
      if (c < kMaxPersonalZhCount) ++c;
      return;
    }
    // Segment sentence run into best 1..4 Han-char model words via bigram DP and count 2..4 char words.
    vector<double> dp(n + 1, -std::numeric_limits<double>::infinity());
    vector<size_t> back(n + 1, 0);
    vector<int32_t> prev_id(n + 1, ::T9NgramModel::kUnseen);
    dp[0] = 0.0;
    for (size_t end = 1; end <= n; ++end) {
      const size_t min_start = end > 4 ? end - 4 : 0;
      for (size_t start = min_start; start < end; ++start) {
        if (!std::isfinite(dp[start])) continue;
        const size_t len = end - start;
        const string sub = run.substr(at[start], at[end] - at[start]);
        const int32_t id = ngram->Id(sub);
        if (len > 1 && id == ::T9NgramModel::kUnseen) continue;
        const double step = start == 0 ? ngram->Start(id, false) : ngram->LogProb(prev_id[start], id);
        const double cand = dp[start] + step;
        if (cand > dp[end]) {
          dp[end] = cand;
          back[end] = start;
          prev_id[end] = id;
        }
      }
    }
    if (!std::isfinite(dp[n])) return;
    for (size_t end = n; end > 0;) {
      const size_t start = back[end];
      const size_t len = end - start;
      if (len >= 2 && len <= 4) {
        const string word = run.substr(at[start], at[end] - at[start]);
        uint32_t& c = counts_[word];
        if (c < kMaxPersonalZhCount) ++c;
      }
      end = start;
    }
  }

  void DrainPending(const T9NgramModel* ngram) {
    std::lock_guard<std::mutex> lock(mu_);
    EnsureLoadedLocked();
    if (pending_.empty()) {
      has_pending_.store(false, std::memory_order_release);
      return;
    }
    vector<string> batch;
    batch.swap(pending_);
    has_pending_.store(false, std::memory_order_release);
    bool changed = false;
    for (const string& text : batch) {
      ++total_commits_;
      size_t run_start = string::npos;
      size_t run_han = 0;
      const size_t total_pure_han = CountHanCharsIfPureHan(text);
      if (total_pure_han >= 2 && total_pure_han <= 4) {
        RecordHanRunLocked(text, true, ngram);
        changed = true;
        continue;
      }
      for (size_t i = 0; i < text.size();) {
        const size_t pos = i;
        const uint32_t cp = DecodeUtf8Codepoint(text, i);
        if (IsHanCodepoint(cp)) {
          if (run_start == string::npos) run_start = pos;
          ++run_han;
        } else {
          if (run_start != string::npos && run_han >= 2) {
            RecordHanRunLocked(text.substr(run_start, pos - run_start), false, ngram);
            changed = true;
          }
          run_start = string::npos;
          run_han = 0;
        }
      }
      if (run_start != string::npos && run_han >= 2) {
        RecordHanRunLocked(text.substr(run_start), false, ngram);
        changed = true;
      }
    }
    if (MaybeDecayLocked()) {
      changed = true;
    }
    if (changed) {
      generation_.fetch_add(1, std::memory_order_release);
      SaveLocked();
    }
  }

  bool MaybeDecayLocked() {
    if (total_commits_ < last_decay_commit_ + kPersonalZhDecayInterval) return false;
    last_decay_commit_ = total_commits_;
    for (auto it = counts_.begin(); it != counts_.end();) {
      it->second /= 2;
      if (it->second == 0) {
        it = counts_.erase(it);
      } else {
        ++it;
      }
    }
    return true;
  }

  std::mutex mu_;
  string dir_;
  std::atomic<bool> loaded_{false};
  std::atomic<bool> has_pending_{false};
  std::atomic<uint64_t> generation_{1};
  uint64_t total_commits_ = 0;
  uint64_t last_decay_commit_ = 0;
  vector<string> pending_;
  std::unordered_map<string, uint32_t> counts_;
};

// Personal bilateral-context word-pair learning persisted by Kotlin in
// `<user_data_dir>/cyime_context_pairs.tsv` after confirmed sentence-edit commits.
constexpr double kContextPairHalfLifeMs = 45.0 * 86400.0 * 1000.0;
constexpr double kContextPairBiasCapBoth = 2.0;
constexpr double kContextPairBiasCapSingle = 0.6;
constexpr double kContextPairTier1MinScore = 0.8;
constexpr double kContextPairTier1MaxDeficit = -3.0;
constexpr double kContextPairTier2MinScore = 2.5;
constexpr int kContextPairTier2MinSessions = 2;
constexpr double kContextPairTier2MinBias = 1.0;

struct ContextPairRecord {
  string schema_group;
  string left_ctx;
  string right_ctx;
  string word_a;
  string word_b;
  double score_a = 0.0;
  double score_b = 0.0;
  int sessions_a = 0;
  int sessions_b = 0;
  int64_t updated_at_ms = 0;
};

struct PairBiasInfo {
  double bias = 0.0;
  double cand_score = 0.0;
  double base_score = 0.0;
  int cand_sessions = 0;
  bool both_sides = false;
};

inline int64_t NowEpochMs() {
  using namespace std::chrono;
  return duration_cast<milliseconds>(system_clock::now().time_since_epoch()).count();
}

inline int CompareUtf8Bytes(const string& a, const string& b) {
  const size_t n = std::min(a.size(), b.size());
  const int cmp = n > 0 ? std::memcmp(a.data(), b.data(), n) : 0;
  if (cmp != 0) return cmp;
  return a.size() < b.size() ? -1 : (a.size() > b.size() ? 1 : 0);
}

inline bool EndsWith(const string& text, const string& suffix) {
  return text.size() >= suffix.size() &&
         std::memcmp(text.data() + (text.size() - suffix.size()), suffix.data(), suffix.size()) == 0;
}

inline bool StartsWith(const string& text, const string& prefix) {
  return text.size() >= prefix.size() &&
         std::memcmp(text.data(), prefix.data(), prefix.size()) == 0;
}

inline double ContextPairDecay(int64_t age_ms) {
  if (age_ms <= 0) return 1.0;
  static const double kLn2 = std::log(2.0);
  return std::exp(-kLn2 * (static_cast<double>(age_ms) / kContextPairHalfLifeMs));
}

string TrailingHanSubstr(const string& text, size_t max_chars) {
  if (text.empty() || max_chars == 0) return "";
  vector<size_t> starts;
  vector<bool> is_han;
  for (size_t i = 0; i < text.size();) {
    starts.push_back(i);
    is_han.push_back(IsHanCodepoint(DecodeUtf8Codepoint(text, i)));
  }
  size_t count = 0;
  size_t idx = starts.size();
  while (idx > 0 && count < max_chars && is_han[idx - 1]) {
    --idx;
    ++count;
  }
  return count > 0 ? text.substr(starts[idx]) : "";
}

string LeadingHanSubstr(const string& text, size_t max_chars) {
  if (text.empty() || max_chars == 0) return "";
  size_t count = 0;
  size_t end = 0;
  for (size_t i = 0; i < text.size() && count < max_chars;) {
    const size_t prev = i;
    if (!IsHanCodepoint(DecodeUtf8Codepoint(text, i))) {
      end = prev;
      break;
    }
    end = i;
    ++count;
  }
  return count > 0 ? text.substr(0, end) : "";
}

bool ExtractSingleSpanDiff(const string& base_text, const string& cand_text,
                           string& out_left, string& out_right,
                           string& out_base_word, string& out_cand_word) {
  if (base_text == cand_text || base_text.empty() || cand_text.empty()) return false;
  auto offsets = [](const string& s) {
    vector<size_t> at{0};
    for (size_t i = 0; i < s.size();) {
      DecodeUtf8Codepoint(s, i);
      at.push_back(std::min(i, s.size()));
    }
    return at;
  };
  const auto base_at = offsets(base_text);
  const auto cand_at = offsets(cand_text);
  const size_t nb = base_at.size() - 1;
  const size_t nc = cand_at.size() - 1;
  size_t pref = 0;
  while (pref < nb && pref < nc) {
    const size_t blen = base_at[pref + 1] - base_at[pref];
    const size_t clen = cand_at[pref + 1] - cand_at[pref];
    if (blen != clen || std::memcmp(base_text.data() + base_at[pref], cand_text.data() + cand_at[pref], blen) != 0)
      break;
    ++pref;
  }
  size_t suff = 0;
  while (pref + suff < nb && pref + suff < nc) {
    const size_t bi = nb - 1 - suff;
    const size_t ci = nc - 1 - suff;
    const size_t blen = base_at[bi + 1] - base_at[bi];
    const size_t clen = cand_at[ci + 1] - cand_at[ci];
    if (blen != clen || std::memcmp(base_text.data() + base_at[bi], cand_text.data() + cand_at[ci], blen) != 0)
      break;
    ++suff;
  }
  const size_t b_span = nb - pref - suff;
  const size_t c_span = nc - pref - suff;
  if (b_span < 1 || b_span > 4 || c_span < 1 || c_span > 4) return false;
  out_base_word = base_text.substr(base_at[pref], base_at[nb - suff] - base_at[pref]);
  out_cand_word = cand_text.substr(cand_at[pref], cand_at[nc - suff] - cand_at[pref]);
  if (CountHanCharsIfPureHan(out_base_word) == 0 || CountHanCharsIfPureHan(out_cand_word) == 0) return false;
  out_left = TrailingHanSubstr(base_text.substr(0, base_at[pref]), 3);
  out_right = LeadingHanSubstr(base_text.substr(base_at[nb - suff]), 3);
  return !out_left.empty() || !out_right.empty();
}

PairBiasInfo EvalPairBias(const vector<ContextPairRecord>& records,
                          const string& schema_group,
                          const string& query_left,
                          const string& query_right,
                          const string& cand_word,
                          const string& base_word,
                          int64_t now_ms) {
  PairBiasInfo empty;
  if (records.empty() || cand_word.empty() || base_word.empty() || cand_word == base_word) return empty;
  const bool cand_is_a = CompareUtf8Bytes(cand_word, base_word) < 0;
  const string& word_a = cand_is_a ? cand_word : base_word;
  const string& word_b = cand_is_a ? base_word : cand_word;

  bool has_both = false;
  PairBiasInfo best_both;
  size_t best_both_len = 0;

  bool has_single = false;
  PairBiasInfo best_single;
  size_t best_single_len = 0;

  for (const auto& rec : records) {
    if (rec.schema_group != schema_group || rec.word_a != word_a || rec.word_b != word_b) continue;
    const bool rec_left = !rec.left_ctx.empty();
    const bool rec_right = !rec.right_ctx.empty();
    if (!rec_left && !rec_right) continue;
    if (rec_left && !EndsWith(query_left, rec.left_ctx)) continue;
    if (rec_right && !StartsWith(query_right, rec.right_ctx)) continue;

    const double decay = ContextPairDecay(now_ms - rec.updated_at_ms);
    const double n_a = rec.score_a * decay;
    const double n_b = rec.score_b * decay;
    const double n_cand = cand_is_a ? n_a : n_b;
    const double n_base = cand_is_a ? n_b : n_a;
    const int sess_cand = cand_is_a ? rec.sessions_a : rec.sessions_b;
    const double raw_bias = std::log((1.0 + n_cand) / (1.0 + n_base));
    const size_t ctx_len = rec.left_ctx.size() + rec.right_ctx.size();

    if (rec_left && rec_right) {
      const double capped = std::max(-kContextPairBiasCapBoth, std::min(kContextPairBiasCapBoth, raw_bias));
      if (!has_both || ctx_len > best_both_len) {
        has_both = true;
        best_both_len = ctx_len;
        best_both = {capped, n_cand, n_base, sess_cand, true};
      }
    } else {
      const double capped = std::max(-kContextPairBiasCapSingle, std::min(kContextPairBiasCapSingle, raw_bias));
      if (!has_single || ctx_len > best_single_len) {
        has_single = true;
        best_single_len = ctx_len;
        best_single = {capped, n_cand, n_base, sess_cand, false};
      }
    }
  }
  if (has_both) return best_both;
  if (has_single) return best_single;
  return empty;
}

std::unordered_set<string> CollectSingleCharPairTargets(const vector<ContextPairRecord>& records,
                                                        const string& schema_group,
                                                        const string& query_left,
                                                        const string& query_right,
                                                        const string& base_char,
                                                        int64_t now_ms) {
  std::unordered_set<string> targets;
  if (records.empty() || base_char.empty()) return targets;
  for (const auto& rec : records) {
    if (rec.schema_group != schema_group) continue;
    const bool base_is_a = (rec.word_a == base_char);
    const bool base_is_b = (!base_is_a && rec.word_b == base_char);
    if (!base_is_a && !base_is_b) continue;
    const string& other = base_is_a ? rec.word_b : rec.word_a;
    if (CountHanCharsIfPureHan(other) != 1) continue;
    const bool rec_left = !rec.left_ctx.empty();
    const bool rec_right = !rec.right_ctx.empty();
    if (!rec_left && !rec_right) continue;
    if (rec_left && !EndsWith(query_left, rec.left_ctx)) continue;
    if (rec_right && !StartsWith(query_right, rec.right_ctx)) continue;
    const double decay = ContextPairDecay(now_ms - rec.updated_at_ms);
    const double n_other = (base_is_a ? rec.score_b : rec.score_a) * decay;
    const double n_base = (base_is_a ? rec.score_a : rec.score_b) * decay;
    if (n_other >= kContextPairTier1MinScore && n_other > n_base) {
      targets.insert(other);
    }
  }
  return targets;
}

class PersonalContextPairStore {
 public:
  static PersonalContextPairStore& Instance() {
    static PersonalContextPairStore instance;
    return instance;
  }

  void SetDir(const string& dir) {
    std::lock_guard<std::mutex> lock(mu_);
    if (dir_ == dir) return;
    dir_ = dir;
    last_mtime_ = 0;
    last_mtime_nsec_ = 0;
    last_ino_ = 0;
    last_size_ = -1;
    last_stat_ms_.store(0, std::memory_order_release);
    records_.clear();
    generation_.fetch_add(1, std::memory_order_release);
  }

  void MarkDirty() {
    last_stat_ms_.store(0, std::memory_order_release);
  }

  void SyncSnapshot(vector<ContextPairRecord>& local_records, uint64_t& local_gen) {
    const int64_t now_ms = NowEpochMs();
    const int64_t prev_stat = last_stat_ms_.load(std::memory_order_acquire);
    if (prev_stat == 0 || now_ms - prev_stat >= 400) {
      CheckReload(now_ms);
    }
    const uint64_t cur = generation_.load(std::memory_order_acquire);
    if (local_gen == cur) return;
    std::lock_guard<std::mutex> lock(mu_);
    local_records = records_;
    local_gen = generation_.load(std::memory_order_acquire);
  }

 private:
  void CheckReload(int64_t now_ms) {
    std::lock_guard<std::mutex> lock(mu_);
    last_stat_ms_.store(now_ms, std::memory_order_release);
    if (dir_.empty()) return;
    const string path = dir_ + "/cyime_context_pairs.tsv";
    struct stat st;
    if (stat(path.c_str(), &st) != 0) {
      if (!records_.empty() || last_size_ != -1) {
        records_.clear();
        last_mtime_ = 0;
        last_mtime_nsec_ = 0;
        last_ino_ = 0;
        last_size_ = -1;
        generation_.fetch_add(1, std::memory_order_release);
      }
      return;
    }
    const int64_t mtime = static_cast<int64_t>(st.st_mtime);
#if defined(__ANDROID__) || defined(__linux__)
    const int64_t mtime_nsec = static_cast<int64_t>(st.st_mtim.tv_nsec);
#elif defined(__APPLE__)
    const int64_t mtime_nsec = static_cast<int64_t>(st.st_mtimespec.tv_nsec);
#else
    const int64_t mtime_nsec = 0;
#endif
    const uint64_t ino = static_cast<uint64_t>(st.st_ino);
    const int64_t size = static_cast<int64_t>(st.st_size);
    if (mtime == last_mtime_ && mtime_nsec == last_mtime_nsec_ && ino == last_ino_ && size == last_size_) return;
    last_mtime_ = mtime;
    last_mtime_nsec_ = mtime_nsec;
    last_ino_ = ino;
    last_size_ = size;
    vector<ContextPairRecord> parsed;
    std::ifstream in(path);
    if (in.is_open()) {
      string line;
      while (std::getline(in, line)) {
        while (!line.empty() && (line.back() == '\r' || line.back() == '\n')) line.pop_back();
        if (line.empty() || line[0] == '#') continue;
        vector<string> cols;
        size_t start = 0;
        while (start <= line.size()) {
          const size_t tab = line.find('\t', start);
          if (tab == string::npos) {
            cols.push_back(line.substr(start));
            break;
          }
          cols.push_back(line.substr(start, tab - start));
          start = tab + 1;
        }
        if (cols.size() < 10) continue;
        if (cols[3].empty() || cols[4].empty() || cols[3] == cols[4]) continue;
        ContextPairRecord rec;
        rec.schema_group = std::move(cols[0]);
        rec.left_ctx = std::move(cols[1]);
        rec.right_ctx = std::move(cols[2]);
        rec.word_a = std::move(cols[3]);
        rec.word_b = std::move(cols[4]);
        rec.score_a = std::strtod(cols[5].c_str(), nullptr);
        rec.score_b = std::strtod(cols[6].c_str(), nullptr);
        rec.sessions_a = static_cast<int>(std::strtol(cols[7].c_str(), nullptr, 10));
        rec.sessions_b = static_cast<int>(std::strtol(cols[8].c_str(), nullptr, 10));
        rec.updated_at_ms = static_cast<int64_t>(std::strtoll(cols[9].c_str(), nullptr, 10));
        if (!std::isfinite(rec.score_a) || !std::isfinite(rec.score_b)) continue;
        parsed.push_back(std::move(rec));
      }
    }
    records_.swap(parsed);
    generation_.fetch_add(1, std::memory_order_release);
  }

  std::mutex mu_;
  string dir_;
  int64_t last_mtime_ = 0;
  int64_t last_mtime_nsec_ = 0;
  uint64_t last_ino_ = 0;
  int64_t last_size_ = -1;
  std::atomic<int64_t> last_stat_ms_{0};
  std::atomic<uint64_t> generation_{1};
  vector<ContextPairRecord> records_;
};
// Whether the typed letters read in full syllables without any correction, the last syllable included
// (aniu reads a'niu, so the corrected 按钮 never leads 阿牛). Abbreviated or unreadable letters do not count,
// except a mixed word's syllable typed whole (bzhan for B站), which is spelled as an abbreviation.
bool TypedReadsInFull(const SyllableGraph& graph) {
  const size_t end = graph.interpreted_length;
  if (end == 0) return false;
  std::set<size_t> reached{0};
  for (const auto& from : graph.edges) {
    if (!reached.count(from.first)) continue;
    for (const auto& to : from.second)
      for (const auto& spelling : to.second)
        if (!spelling.second.is_correction &&
            (spelling.second.type <= kFuzzySpelling ||
             spelling.second.cyime_whole_mixed)) {
          reached.insert(to.first);
          break;
        }
  }
  return reached.count(end) > 0;
}

// Whether code[depth..] reads over the graph from pos to target without a fuzzy spelling (模糊音), corrections
// allowed (2026-11-29). A corrected sentence that also needs a fuzzy syllable (aoxianle: 我想了, a for w and xian
// for xiang) deviates from the letters twice, and the rules below charge it for both.
bool ReadsWithoutFuzzy(const SyllableGraph& graph, const Code& code, size_t depth, size_t pos, size_t target) {
  if (depth == code.size()) return pos == target;
  const auto from = graph.edges.find(pos);
  if (from == graph.edges.end()) return false;
  for (const auto& to : from->second) {
    if (to.first > target) continue;
    const auto spelling = to.second.find(code[depth]);
    if (spelling != to.second.end() && spelling->second.type != kFuzzySpelling &&
        ReadsWithoutFuzzy(graph, code, depth + 1, to.first, target))
      return true;
  }
  return false;
}

// The typed sentences nearest to a corrected one (2026-11-29): each run of corrected words is replaced by words the
// letters spell as typed over the same span (up to three words, the dictionary's first few over each part). One
// sentence takes the replacement of highest dictionary weight in every run; the others change one run to another
// of its replacements. The caller lets the word model choose among them. Empty when a run has no typed reading.
vector<an<Sentence>> TypedCounterparts(const T9ScriptQuery& q, const Sentence& fixed, const WordGraph* graph) {
  vector<an<Sentence>> result;
  if (!graph || !q.translator || fixed.start() != q.start) return result;
  const auto& words = fixed.components();
  const auto& lengths = fixed.word_lengths();
  if (words.empty() || lengths.size() != words.size()) return result;
  vector<size_t> at{0};
  for (size_t length : lengths) at.push_back(at.back() + length);
  auto typed_words = [&](size_t from, size_t to, size_t most) {
    vector<const DictEntry*> found;
    const auto a = graph->find(static_cast<int>(from));
    if (a == graph->end()) return found;
    const auto b = a->second.find(static_cast<int>(to));
    if (b == a->second.end()) return found;
    for (const auto& entry : b->second) {
      if (q.IsCorrection(entry->code, to, from)) continue;
      found.push_back(entry.get());
      if (found.size() >= most) break;
    }
    return found;
  };
  constexpr double kWordCost = -13.815510557964274;
  using Words = vector<std::pair<const DictEntry*, size_t>>;
  struct Option { Words words; double weight; };
  struct Run { size_t first, last; double weight; vector<Option> options; };
  vector<std::pair<size_t, size_t>> spans;
  for (size_t i = 0; i < words.size(); ++i) {
    if (!q.IsCorrection(words[i].code, at[i + 1], at[i])) continue;
    const size_t first = i > 0 ? i - 1 : i, last = std::min(words.size(), i + 2);
    if (!spans.empty() && first <= spans.back().second) spans.back().second = std::max(spans.back().second, last);
    else spans.emplace_back(first, last);
  }
  vector<Run> runs;
  for (const auto& span : spans) {
    Run run{span.first, span.second, 0, {}};
    for (size_t k = run.first; k < run.last; ++k) run.weight += words[k].weight + kWordCost;
    const size_t from = at[run.first], to = at[run.last];
    std::function<void(size_t, Words&, double)> walk = [&](size_t pos, Words& path, double weight) {
      if (pos == to) { run.options.push_back({path, weight}); return; }
      if (path.size() == 5 || run.options.size() >= 64) return;
      const auto a = graph->find(static_cast<int>(pos));
      if (a == graph->end()) return;
      for (const auto& next : a->second) {
        if (static_cast<size_t>(next.first) > to) break;
        for (const DictEntry* entry : typed_words(pos, next.first, path.empty() && next.first == static_cast<int>(to) ? 4 : 2)) {
          path.emplace_back(entry, next.first);
          walk(next.first, path, weight + entry->weight + kWordCost);
          path.pop_back();
        }
      }
    };
    Words path;
    walk(from, path, 0);
    if (run.options.empty()) continue;
    std::stable_sort(run.options.begin(), run.options.end(),
                     [](const Option& x, const Option& y) { return x.weight > y.weight; });
    if (run.options.size() > 8) run.options.resize(8);
    runs.push_back(std::move(run));
  }
  auto make = [&](size_t changed_run, size_t option) {
    auto sentence = New<Sentence>(q.translator->language());
    double weight = fixed.weight();
    for (size_t r = 0; r < runs.size(); ++r)
      weight += runs[r].options[r == changed_run ? option : 0].weight - runs[r].weight;
    size_t r = 0;
    for (size_t i = 0; i < words.size();) {
      if (r < runs.size() && i == runs[r].first) {
        for (const auto& word : runs[r].options[r == changed_run ? option : 0].words)
          sentence->Extend(*word.first, word.second, weight);
        i = runs[r].last;
        ++r;
        continue;
      }
      sentence->Extend(words[i], at[i + 1], weight);
      ++i;
    }
    sentence->Offset(q.start);
    sentence->set_syllabifier(q.syllabifier);
    sentence->set_quality(fixed.quality());
    return sentence;
  };
  if (!runs.empty()) result.push_back(make(runs.size(), 0));
  for (size_t r = 0; r < runs.size(); ++r)
    for (size_t o = 1; o < runs[r].options.size(); ++o) result.push_back(make(r, o));
  struct Step { size_t from, to; bool corrected; };
  vector<Step> steps;
  const Code& code = fixed.code();
  const auto chars = [&] {
    vector<string> out;
    const string& text = fixed.text();
    for (size_t i = 0; i < text.size();) {
      const unsigned char c = static_cast<unsigned char>(text[i]);
      const size_t n = c < 0x80 ? 1 : c < 0xE0 ? 2 : c < 0xF0 ? 3 : 4;
      out.push_back(text.substr(i, n));
      i += n;
    }
    return out;
  }();
  const size_t whole = fixed.end() - q.start;
  std::function<bool(size_t, size_t)> align = [&](size_t depth, size_t pos) -> bool {
    if (depth == code.size()) return pos == whole;
    const auto from = q.syllables.edges.find(pos);
    if (from == q.syllables.edges.end()) return false;
    for (const auto& to : from->second) {
      if (to.first > whole) continue;
      const auto spelling = to.second.find(code[depth]);
      if (spelling == to.second.end()) continue;
      steps.push_back({pos, to.first, spelling->second.is_correction});
      if (align(depth + 1, to.first)) return true;
      steps.pop_back();
    }
    return false;
  };
  if (chars.size() != code.size() || !align(0, 0)) return result;
  vector<size_t> word_of;
  for (size_t w = 0; w < words.size(); ++w) word_of.insert(word_of.end(), words[w].code.size(), w);
  if (word_of.size() != steps.size()) return result;
  struct Edit { size_t first, last; vector<Option> options; };
  vector<Edit> edits;
  auto options_over = [&](size_t from, size_t to) {
    vector<Option> options;
    std::function<void(size_t, Words&, double)> walk = [&](size_t pos, Words& path, double weight) {
      if (pos == to) { options.push_back({path, weight}); return; }
      if (path.size() == 3 || options.size() >= 24) return;
      const auto a = graph->find(static_cast<int>(pos));
      if (a == graph->end()) return;
      for (const auto& next : a->second) {
        if (static_cast<size_t>(next.first) > to) break;
        for (const DictEntry* entry : typed_words(pos, next.first, 4)) {
          path.emplace_back(entry, next.first);
          walk(next.first, path, weight + entry->weight + kWordCost);
          path.pop_back();
        }
      }
    };
    Words path;
    walk(from, path, 0);
    std::stable_sort(options.begin(), options.end(), [](const Option& x, const Option& y) { return x.weight > y.weight; });
    if (options.size() > 4) options.resize(4);
    return options;
  };
  vector<std::pair<size_t, size_t>> bare;
  for (size_t i = 0; i < steps.size();) {
    if (!steps[i].corrected) { ++i; continue; }
    size_t j = i;
    while (j < steps.size() && steps[j].corrected) ++j;
    bare.emplace_back(i, j);
    i = j;
  }
  for (size_t b = 0; b < bare.size(); ++b) {
    const size_t lo = b > 0 ? bare[b - 1].second : 0, hi = b + 1 < bare.size() ? bare[b + 1].first : steps.size();
    for (int grow = 0; grow < 4; ++grow) {
      const size_t first = bare[b].first - ((grow & 1) && bare[b].first > lo ? 1 : 0);
      const size_t last = bare[b].second + ((grow & 2) && bare[b].second < hi ? 1 : 0);
      if (grow && first == bare[b].first && last == bare[b].second) continue;
      Edit edit{first, last, options_over(steps[first].from, steps[last - 1].to)};
      if (!edit.options.empty()) edits.push_back(std::move(edit));
    }
  }
  if (edits.empty()) return result;
  auto kept_piece = [&](size_t first, size_t last) {
    auto entry = New<DictEntry>();
    const size_t w = word_of[first];
    for (size_t k = first; k < last; ++k) { entry->text += chars[k]; entry->code.push_back(code[k]); }
    entry->weight = words[w].weight;
    for (const DictEntry* typed : typed_words(steps[first].from, steps[last - 1].to, 16))
      if (typed->text == entry->text) { entry->weight = typed->weight; break; }
    return entry;
  };
  vector<an<DictEntry>> owned;
  vector<size_t> base_of(bare.size(), edits.size());
  for (size_t e = 0; e < edits.size(); ++e)
    for (size_t b = 0; b < bare.size(); ++b)
      if (base_of[b] == edits.size() && edits[e].first == bare[b].first && edits[e].last == bare[b].second) base_of[b] = e;
  auto make_edit = [&](size_t changed, size_t option) -> an<Sentence> {
    vector<std::pair<size_t, size_t>> chosen;
    for (size_t b = 0; b < bare.size(); ++b) {
      if (edits[changed].first <= bare[b].first && bare[b].second <= edits[changed].last) {
        if (chosen.empty() || chosen.back().first != changed) chosen.emplace_back(changed, option);
        continue;
      }
      if (base_of[b] == edits.size()) return nullptr;
      chosen.emplace_back(base_of[b], 0);
    }
    for (size_t k = 1; k < chosen.size(); ++k)
      if (edits[chosen[k].first].first < edits[chosen[k - 1].first].last) return nullptr;
    auto sentence = New<Sentence>(q.translator->language());
    vector<std::pair<const DictEntry*, size_t>> pieces;
    size_t c = 0;
    for (size_t i = 0; i < steps.size();) {
      if (c < chosen.size() && i == edits[chosen[c].first].first) {
        for (const auto& word : edits[chosen[c].first].options[chosen[c].second].words) pieces.push_back(word);
        i = edits[chosen[c].first].last;
        ++c;
        continue;
      }
      const size_t stop = c < chosen.size() ? edits[chosen[c].first].first : steps.size();
      size_t j = i;
      while (j < stop && word_of[j] == word_of[i]) ++j;
      const size_t w = word_of[i];
      const bool whole_word = (i == 0 || word_of[i - 1] != w) && (j == steps.size() || word_of[j] != w);
      if (whole_word) {
        pieces.emplace_back(&words[w], steps[j - 1].to);
      } else {
        owned.push_back(kept_piece(i, j));
        pieces.emplace_back(owned.back().get(), steps[j - 1].to);
      }
      i = j;
    }
    double weight = 0;
    for (const auto& piece : pieces) weight += piece.first->weight + kWordCost;
    for (const auto& piece : pieces) sentence->Extend(*piece.first, piece.second, weight);
    sentence->Offset(q.start);
    sentence->set_syllabifier(q.syllabifier);
    sentence->set_quality(fixed.quality());
    return sentence;
  };
  for (size_t e = 0; e < edits.size(); ++e)
    for (size_t o = 0; o < edits[e].options.size(); ++o)
      if (auto sentence = make_edit(e, o)) result.push_back(sentence);
  return result;
}

// Whether the sentence's only corrections lie in its last word and that word spans at least three letters
// (nihso: 你好 through hso -> hao; jintisn: 今天; xiexir: 谢谢). A one- or two-letter tail is still being typed
// and a correction there only makes particles (henhaok -> 很好哦), so it never counts.
bool CorrectedOnlyAtTail(const T9ScriptQuery& q, const Sentence& sentence) {
  const auto& words = sentence.components();
  const auto& lengths = sentence.word_lengths();
  if (words.empty() || lengths.size() != words.size()) return false;
  const size_t end = sentence.end() - q.start;
  const size_t last_length = lengths.back();
  if (last_length < 3 || last_length > end) return false;
  const size_t last_start = end - last_length;
  if (!q.IsCorrection(words.back().code, end, last_start)) return false;
  if (last_start == 0) return true;
  const Code& code = sentence.code();
  const size_t last_syllables = words.back().code.size();
  if (last_syllables > code.size()) return false;
  Code prefix;
  prefix.assign(code.begin(), code.end() - static_cast<std::ptrdiff_t>(last_syllables));
  return !q.IsCorrection(prefix, last_start);
}
}  // namespace

bool T9InitialsOnly(const string& input) {
  if (input.size() < 2) return false;
  for (char ch : input)
    if (ch < 'a' || ch > 'z' || std::strchr("aeiouv", ch)) return false;
  return true;
}

void T9RescoreSentences(const T9ScriptQuery& q, const T9NgramModel* ngram, bool ngram_sentence_start,
                        size_t keys_per_syllable, double rime_weight, double tail_correction_margin,
                        double slip_margin, int initials_choices, double initials_margin,
                        const string& initials_first, double near_penalty, Poet* poet,
                        const WordGraph* sentence_graph, int max_sentences, double cutoff,
                        const an<Sentence>& exact_sentence, const an<Sentence>& rime_best,
                        deque<an<Sentence>>* sentences, bool slip_only,
                        vector<std::pair<double, an<Sentence>>>* runners_up,
                        const deque<an<Sentence>>* built, double built_rime_weight, bool* stray_decided,
                        const vector<int>* built_fuzzy, double fuzzy_penalty, const string& left_context,
                        double context_weight, const T9KvRescoreOptions* kv_opts, double eos_weight) {
  // translator/max_sentences gave the n-best to choose from; the menu keeps one sentence, as with
  // max_sentences: 1 (followed by Rime's best when that one is a correction).
  auto corrected = [&](const an<Sentence>& sentence) {
    return q.enable_correction && q.IsCorrection(sentence->code(), sentence->end() - q.start);
  };
  an<Sentence> chosen = sentences->front();
  auto needs_fuzzy = [&](const an<Sentence>& sentence) {
    return !ReadsWithoutFuzzy(q.syllables, sentence->code(), 0, sentence->start() - q.start, sentence->end() - q.start);
  };
  an<Sentence> fuzzy_choice;
  double fuzzy_score = -std::numeric_limits<double>::infinity();
  if (runners_up) {
    runners_up->clear();
    for (const auto& sentence : *sentences)
      if (!corrected(sentence)) runners_up->emplace_back(sentences->front()->weight() - sentence->weight(), sentence);
  }
  const string& in = q.input;
  size_t groups = 0;
  bool vowel = false, consonants_only = !in.empty();
  for (char ch : in) {
    // 14-key merged keys are capitals; E/U/O/A carry the vowels (er, ui, op, as).
    const bool v = ch && std::strchr("aeiouvEUOA", ch);
    if (v && !vowel) ++groups;
    vowel = v;
    if (ch < 'a' || ch > 'z' || v) consonants_only = false;
  }
  if (keys_per_syllable) {
    // Double pinyin: every key pair is a whole syllable (tkgjxp is ting gan xie), and the vowels sit on
    // any key, so 挺感谢 never reached the word model. Syllables are counted by keys instead.
    const size_t keys = static_cast<size_t>(std::count_if(in.begin(), in.end(), [](char ch) { return ch != '\''; }));
    groups = keys / keys_per_syllable;
    consonants_only = false;
  }
  // Initials and short abbreviations (zjqa, zdky) keep Rime's dictionary order, unless t9/initials_choices asks for
  // the computed score there too.
  const bool initials = consonants_only && !keys_per_syllable && initials_choices > 0 && T9InitialsOnly(in);
  if (ngram && (initials || (!consonants_only && groups >= 2))) {
    // Substring -> model word id, kept across keys (consecutive n-bests share most substrings).
    thread_local std::unordered_map<string, int32_t> ids;
    thread_local uint64_t ids_model_id = 0;
    const uint64_t cur_model_id = ngram->InstanceId();
    if (ids_model_id != cur_model_id || ids.size() > 65536) { ids.clear(); ids_model_id = cur_model_id; }
    thread_local uint64_t personal_gen = 0;
    thread_local std::unordered_map<string, uint32_t> personal_counts;
    PersonalZhWordFreq::Instance().SyncSnapshot(ngram, personal_gen, personal_counts);
    // 26-key real-time tap spatial evidence (Phase 1, stateless): thread-local cached parse when active.
    const tap_spatial::TapSpatialTable* spatial_table = nullptr;
    const tap_spatial::NeighborMap* spatial_neighbors = nullptr;
    Prism* spatial_prism = nullptr;
    string spatial_delimiters;
    if (!initials && q.enable_correction && q.translator && q.translator->scheme_translator() &&
        q.translator->dict() && q.translator->dict()->prism()) {
      string raw_spatial, raw_neighbors;
      {
        std::lock_guard<std::mutex> lk(g_tap_spatial_mutex);
        raw_spatial = g_tap_spatial_encoded;
        raw_neighbors = g_tap_neighbor_encoded;
      }
      if (!raw_spatial.empty() && !raw_neighbors.empty()) {
        const auto& parsed = tap_spatial::TapSpatialTable::ParseCached(raw_spatial);
        if (parsed.MatchesSegment(q.start, q.input)) {
          const auto& nb = tap_spatial::ParseNeighborMapCached(raw_neighbors);
          if (!nb.empty()) {
            spatial_table = &parsed;
            spatial_neighbors = &nb;
            spatial_prism = q.translator->dict()->prism().get();
            spatial_delimiters = q.translator->delimiters();
          }
        }
      }
    }
    auto spatial_cost = [&](Sentence& sentence) -> std::optional<double> {
      if (!spatial_prism || !spatial_table || spatial_table->empty() || !spatial_neighbors) return std::nullopt;
      return tap_spatial::ResolveSpatialCost(
          sentence, *spatial_table, spatial_delimiters, spatial_prism, *spatial_neighbors);
    };
    auto word_id = [&](const string& word) {
      auto found = ids.find(word);
      if (found != ids.end()) return found->second;
      const int32_t id = ngram->Id(word);
      ids.emplace(word, id);
      return id;
    };
    // Optional committed left context (14/26-key full/double pinyin): mirror t9_joint_decoder.cc by taking the
    // trailing continuous Han run (up to 16 chars) and seeding the first word's bigram/trigram history.
    // Nothing or a non-Han character right before the composition is treated as a sentence start (BOS),
    // and the context score is blended by context_weight (default 0.5) so unrelated context never overrides clear matches.
    bool context_known = false;
    int32_t ctx_prev2 = ::T9NgramModel::kUnseen;
    int32_t ctx_prev1 = ::T9NgramModel::kUnseen;
    if (context_weight > 0) {
      const bool has_marker = !left_context.empty() && left_context[0] == '\x1e';
      string ctx_raw = has_marker ? left_context.substr(1) : string();
      if (q.start > 0 && q.translator) {
        const string preceding = q.translator->GetPrecedingText(q.start);
        if (!preceding.empty()) ctx_raw += preceding;
      }
      if (has_marker || !ctx_raw.empty()) {
        vector<std::pair<size_t, uint32_t>> cps;
        for (size_t i = 0; i < ctx_raw.size();) {
          const size_t pos = i;
          const uint32_t cp = DecodeUtf8Codepoint(ctx_raw, i);
          cps.emplace_back(pos, cp);
        }
        size_t run_idx = cps.size();
        size_t chars = 0;
        bool bounded = false;
        while (run_idx > 0 && chars < 16) {
          const uint32_t c = cps[run_idx - 1].second;
          if (!(IsHanCodepoint(c) || c == 0x3007)) {
            bounded = true;
            break;
          }
          --run_idx;
          ++chars;
        }
        if (chars == 0) {
          ctx_prev1 = ngram->Bos();
        } else {
          const string han_run = ctx_raw.substr(cps[run_idx].first);
          vector<int32_t> parts;
          ngram->Decompose(han_run, &parts);
          if (!parts.empty()) {
            ctx_prev1 = parts.back();
            ctx_prev2 = parts.size() >= 2 ? parts[parts.size() - 2]
                                          : (bounded ? ngram->Bos() : ::T9NgramModel::kUnseen);
            if (ctx_prev1 == ::T9NgramModel::kUnseen) ctx_prev2 = ::T9NgramModel::kUnseen;
          }
        }
        context_known = true;
      }
    }
    // Sentence-final particle EOS comparison (same principle as T9's particle_eos_weight):
    // only active when at least one candidate ends with a common final particle (吗/呢/吧/啊…),
    // with gentle weight 0.5 so natural collocations (去草原看野马) stay intact while 候选页吗 beats 候选野马.
    auto ends_with_final_particle = [](const Sentence& sentence) -> bool {
      static const std::unordered_set<string> kFinalParticles = {
          "吧", "呗", "呢", "吗", "啊", "嘛", "啦", "呀", "哦", "咯", "哟", "哇", "嘞", "喽", "呐",
      };
      const auto& comps = sentence.components();
      return !comps.empty() && kFinalParticles.count(comps.back().text) > 0;
    };
    bool use_particle_eos = false;
    for (const auto& s : *sentences) {
      if (s && ends_with_final_particle(*s)) { use_particle_eos = true; break; }
    }
    if (!use_particle_eos && built) {
      for (const auto& s : *built) {
        if (s && ends_with_final_particle(*s)) { use_particle_eos = true; break; }
      }
    }
    constexpr double kParticleEosWeight = 0.5;
    // ln P(text): summed over its splits into model words (words up to 8 characters) under the
    // bigram/trigram chain, so 被嫌弃了 and 被掀起了 compare as text whatever words Rime used; plus the
    // sentence-position rules Rime applied while making it (吧 not first, 被 not last). A small beam of
    // last-word states per position carries the chain. A single unigram-chosen split read 他也会来的 as
    // 他也|会|来|的 (-26.4) against 他也|回来|的 (-25.4); its best split 他|也会|来|的 (-20.75) still trails
    // 他也|回来的 (-20.69), but the text's other readings add up (-20.56 against -20.67).
    auto char_offsets_of = [](const string& text) {
      vector<size_t> at{0};
      for (size_t i = 0; i < text.size();) {
        const unsigned char c = static_cast<unsigned char>(text[i]);
        i += c < 0x80 ? 1 : c < 0xE0 ? 2 : c < 0xF0 ? 3 : 4;
        at.push_back(std::min(i, text.size()));
      }
      return at;
    };
    Dictionary* const score_dict =
        (q.translator && q.translator->dict() && !q.translator->dict()->tables().empty())
            ? q.translator->dict()
            : nullptr;
    // 跨 Rime 组件合并的多字词必须在系统词表中存在对应读音，避免多音字跨界误拼
    // （如 [怎么, 还(huan), 行(xing)] 被 raw text DP 误合为 "还行"(hai xing)）。
    thread_local std::unordered_map<string, bool> cross_merge_cache;
    thread_local const Table* cross_merge_table = nullptr;
    thread_local size_t cross_merge_table_count = 0;
    if (score_dict) {
      const Table* primary = score_dict->primary_table().get();
      const size_t table_count = score_dict->tables().size();
      if (cross_merge_table != primary || cross_merge_table_count != table_count ||
          cross_merge_cache.size() > 8192) {
        cross_merge_cache.clear();
        cross_merge_table = primary;
        cross_merge_table_count = table_count;
      }
    }
    auto cross_merge_allowed = [&](const string& word, const vector<int>& char_syl,
                                   size_t start, size_t end) -> bool {
      if (!score_dict) return true;
      for (size_t k = start; k < end; ++k) {
        if (char_syl[k] < 0) return true;
      }
      string cache_key;
      cache_key.reserve(word.size() + 1 + (end - start) * sizeof(int32_t));
      cache_key.append(word);
      cache_key.push_back('\0');
      for (size_t k = start; k < end; ++k) {
        const int32_t sid = static_cast<int32_t>(char_syl[k]);
        cache_key.append(reinterpret_cast<const char*>(&sid), sizeof(sid));
      }
      const auto cached = cross_merge_cache.find(cache_key);
      if (cached != cross_merge_cache.end()) return cached->second;
      Code sub_code;
      sub_code.reserve(end - start);
      for (size_t k = start; k < end; ++k) sub_code.push_back(char_syl[k]);
      bool found = false;
      for (const auto& table : score_dict->tables()) {
        if (!table) continue;
        TableAccessor acc = table->QueryPhrases(sub_code);
        for (; !acc.exhausted(); acc.Next()) {
          const auto* entry = acc.entry();
          if (!entry) continue;
          if (sub_code.size() > Code::kIndexCodeMaxLength && acc.code() != sub_code) continue;
          if (table->GetEntryText(*entry) == word) {
            found = true;
            break;
          }
        }
        if (found) break;
      }
      cross_merge_cache.emplace(std::move(cache_key), found);
      return found;
    };
    auto extract_sentence_alignment = [&](const Sentence& sentence, const vector<size_t>& at,
                                          vector<int>* char_syl, vector<size_t>* char_comp) {
      const size_t n = at.size() - 1;
      char_syl->assign(n, -1);
      char_comp->assign(n, std::numeric_limits<size_t>::max());
      size_t byte = 0;
      size_t ci = 0;
      for (const auto& word : sentence.components()) {
        const size_t from = byte;
        byte += word.text.size();
        const auto first = std::lower_bound(at.begin(), at.end(), from);
        const auto last = std::lower_bound(at.begin(), at.end(), byte);
        if (first != at.end() && last != at.end() && *first == from && *last == byte) {
          const size_t cs = static_cast<size_t>(first - at.begin());
          const size_t ce = static_cast<size_t>(last - at.begin());
          for (size_t k = cs; k < ce; ++k) (*char_comp)[k] = ci;
          if (word.code.size() == ce - cs) {
            for (size_t j = 0; j < ce - cs; ++j) (*char_syl)[cs + j] = word.code[j];
          }
        }
        ++ci;
      }
    };
    auto has_blocked_cross_merge = [&](const Sentence& sentence) -> bool {
      if (!score_dict) return false;
      const string& text = sentence.text();
      const auto at = char_offsets_of(text);
      const size_t n = at.size() - 1;
      vector<int> char_syl;
      vector<size_t> char_comp;
      extract_sentence_alignment(sentence, at, &char_syl, &char_comp);
      string sub;
      sub.reserve(32);
      for (size_t end = 2; end <= n; ++end) {
        const size_t start_min = end > 8 ? end - 8 : 0;
        for (size_t start = start_min; start + 1 < end; ++start) {
          if (char_comp[start] == char_comp[end - 1]) continue;
          sub.assign(text, at[start], at[end] - at[start]);
          if (word_id(sub) == ::T9NgramModel::kUnseen) continue;
          if (!cross_merge_allowed(sub, char_syl, start, end)) return true;
        }
      }
      return false;
    };
    auto score_text = [&](const Sentence& sentence, bool with_context) {
      const string& text = sentence.text();
      const vector<size_t> at = char_offsets_of(text);
      const size_t n = at.size() - 1;
      vector<int> char_syl;
      vector<size_t> char_comp;
      vector<uint64_t> syl_hash;
      if (score_dict) {
        extract_sentence_alignment(sentence, at, &char_syl, &char_comp);
        syl_hash.assign(n + 1, 14695981039346656037ULL);
        for (size_t i = 0; i < n; ++i) {
          const uint64_t v = static_cast<uint32_t>(char_syl[i]);
          syl_hash[i + 1] = (syl_hash[i] ^ v) * 1099511628211ULL;
        }
      }
      auto make_prefix_key = [&](size_t len, string* out) {
        out->assign(text, 0, at[len]);
        if (!syl_hash.empty()) {
          out->push_back('\x01');
          const uint64_t h = syl_hash[len];
          out->append(reinterpret_cast<const char*>(&h), sizeof(h));
        }
      };
      // The word model has no Latin letters, so a mixed word (B站, C盘, AI) would be scored as an unseen
      // letter and the sentence lose to any Han reading (不站上面的视频). Such a word is scored once whole, by
      // its dictionary weight (ln of its frequency, as Rime weighs it) brought to the model's scale, besides the
      // splits of its text. The two scales differ by about this much: over the 305,851 base.dict words (weight
      // ≥ 20) the model has, ln P(word) − Rime's ln(weight / 1e8) has median −3.75 (p25 −4.67, p75 −2.41).
      // That is a word's frequency alone; the Han words around it are scored after the words before them, which
      // in chat raises a word by about kInContext over its frequency (ln P(word | the two words before) − ln P(word)
      // over the fixture chat texts and sentences, 393 words: median 2.10, mean 2.25). Without it a mixed word lost
      // to readings the model knows only as pieces (我上班站看了 over 我上B站看了, 帮我拍一下这张图 over 帮我P一下这张图).
      constexpr double kInContext = 2.1;
      constexpr double kDictionaryToModel = -3.75 + kInContext;
      struct Whole { size_t start, end; double weight; };
      vector<Whole> wholes;
      {
        size_t byte = 0;
        for (const auto& word : sentence.components()) {
          const size_t from = byte;
          byte += word.text.size();
          const bool has_latin = std::any_of(word.text.begin(), word.text.end(),
                                             [](char ch) { return (ch >= 'A' && ch <= 'Z') || (ch >= 'a' && ch <= 'z'); });
          const auto first = std::lower_bound(at.begin(), at.end(), from);
          const auto last = std::lower_bound(at.begin(), at.end(), byte);
          if (first == at.end() || last == at.end() || *first != from || *last != byte) continue;
          const size_t char_start = static_cast<size_t>(first - at.begin());
          const size_t char_end = static_cast<size_t>(last - at.begin());
          if (!has_latin) {
            if (char_end - char_start < 2 || word_id(word.text) != ::T9NgramModel::kUnseen) continue;
            if (word.commit_count <= 0 && word.weight < -13.5) continue;
          }
          wholes.push_back({char_start, char_end, word.weight + kDictionaryToModel});
        }
      }
      struct State { double value; int32_t prev2, prev1; bool started; };
      constexpr size_t kStates = 4;
      auto log_add = [](double a, double b) {
        if (!std::isfinite(a)) return b;
        if (!std::isfinite(b)) return a;
        return std::max(a, b) + std::log1p(std::exp(-std::fabs(a - b)));
      };
      const int32_t root = ngram_sentence_start ? ngram->Bos() : ::T9NgramModel::kUnseen;
      // The states after a character depend only on the text up to it (and on the model and the start rule),
      // and the sentences of one n-best, and of the next key's, mostly begin alike. They are kept by prefix and
      // a sentence starts from its longest prefix kept: the same states and the same sum, without working them
      // out again for every sentence. A sentence with a mixed word scored whole is worked out on its own.
      thread_local std::unordered_map<string, vector<State>> kept;
      thread_local uint64_t kept_model_id = 0;
      thread_local bool kept_start = false;
      thread_local uint64_t kept_personal_gen = 0;
      if (kept_model_id != cur_model_id || kept_start != ngram_sentence_start ||
          kept_personal_gen != personal_gen || kept.size() > 2048) {
        kept.clear();
        kept_model_id = cur_model_id;
        kept_start = ngram_sentence_start;
        kept_personal_gen = personal_gen;
      }
      // 带前文语境时另建一份按 (ctx_prev2, ctx_prev1) 隔离的前缀 DP 缓存，避免每句重复计算且不串用无前文状态。
      thread_local std::unordered_map<string, vector<State>> kept_ctx;
      thread_local uint64_t kept_ctx_model_id = 0;
      thread_local bool kept_ctx_start = false;
      thread_local uint64_t kept_ctx_personal_gen = 0;
      thread_local int32_t kept_ctx_prev2 = ::T9NgramModel::kUnseen;
      thread_local int32_t kept_ctx_prev1 = ::T9NgramModel::kUnseen;
      if (with_context && (kept_ctx_model_id != cur_model_id || kept_ctx_start != ngram_sentence_start ||
          kept_ctx_personal_gen != personal_gen || kept_ctx_prev2 != ctx_prev2 ||
          kept_ctx_prev1 != ctx_prev1 || kept_ctx.size() > 2048)) {
        kept_ctx.clear();
        kept_ctx_model_id = cur_model_id;
        kept_ctx_start = ngram_sentence_start;
        kept_ctx_personal_gen = personal_gen;
        kept_ctx_prev2 = ctx_prev2;
        kept_ctx_prev1 = ctx_prev1;
      }
      auto& active_kept = with_context ? kept_ctx : kept;
      const bool keep = wholes.empty();
      vector<vector<State>> states(n + 1);
      states[0].push_back(with_context ? State{0, ctx_prev2, ctx_prev1, true} : State{0, root, root, false});
      size_t first = 1;
      string prefix;
      prefix.reserve(text.size() + 10);
      for (; keep && first <= n; ++first) {
        make_prefix_key(first, &prefix);
        const auto known = active_kept.find(prefix);
        if (known == active_kept.end()) break;
        states[first] = known->second;
      }
      string sub;
      sub.reserve(32);
      for (size_t end = first; end <= n; ++end) {
        auto& here = states[end];
        for (size_t start = end > 8 ? end - 8 : 0; start < end; ++start) {
          if (states[start].empty()) continue;
          sub.assign(text, at[start], at[end] - at[start]);
          const int32_t id = word_id(sub);
          const auto whole = id == ::T9NgramModel::kUnseen
              ? std::find_if(wholes.begin(), wholes.end(), [&](const Whole& w) { return w.start == start && w.end == end; })
              : wholes.end();
          if (id == ::T9NgramModel::kUnseen && end - start > 1 && whole == wholes.end()) continue;
          if (score_dict && id != ::T9NgramModel::kUnseen && end - start > 1 &&
              char_comp[start] != char_comp[end - 1] &&
              !cross_merge_allowed(sub, char_syl, start, end)) continue;
          double personal_word_boost = 0.0;
          if (!personal_counts.empty() && end - start >= 2 && end - start <= 4) {
            const auto found = personal_counts.find(sub);
            if (found != personal_counts.end()) personal_word_boost = PersonalWordBonus(found->second);
          }
          for (const State& from : states[start]) {
            const double value = from.value + personal_word_boost + (whole != wholes.end() ? whole->weight : from.started
                ? ngram->LogProb3(from.prev2, from.prev1, id) : ngram->Start(id, ngram_sentence_start));
            const State next{value, from.started ? from.prev1 : root, id, true};
            // One state per last word (it decides the next transition), the best kStates kept.
            auto same = std::find_if(here.begin(), here.end(), [&](const State& s) { return s.prev1 == id; });
            if (same != here.end()) {
              const double sum = log_add(same->value, value);
              if (value > same->value) *same = next;
              same->value = sum;
              continue;
            }
            if (here.size() < kStates) { here.push_back(next); continue; }
            auto worst = std::min_element(here.begin(), here.end(),
                                          [](const State& a, const State& b) { return a.value < b.value; });
            if (value > worst->value) *worst = next;
          }
        }
        if (keep) {
          make_prefix_key(end, &prefix);
          active_kept.emplace(prefix, here);
        }
      }
      double total = -std::numeric_limits<double>::infinity();
      const double effective_eos = std::max(use_particle_eos ? kParticleEosWeight : 0.0, eos_weight);
      const int32_t eos_id = effective_eos > 0 ? ngram->Eos() : ::T9NgramModel::kUnseen;
      for (const State& s : states[n]) {
        double v = s.value;
        if (effective_eos > 0 && eos_id != ::T9NgramModel::kUnseen && s.started) {
          v += effective_eos * ngram->LogProb3(s.prev2, s.prev1, eos_id);
        }
        total = log_add(total, v);
      }
      const auto& words = sentence.components();
      if (!words.empty() && poet) {
        total += poet->PositionAdjust(words.front().text, true, words.size() == 1);
        if (words.size() > 1) total += poet->PositionAdjust(words.back().text, false, true);
      }
      return total;
    };
    auto score = [&](const Sentence& sentence) {
      const double plain = score_text(sentence, false);
      // Initials only (yggd 有关规定) keep their own order: after a sentence start the context put 一个个都 first.
      if (!context_known || initials) return plain;
      return plain + context_weight * (score_text(sentence, true) - plain);
    };
    if (initials) {
      // Initials only (2026-11-13): whole dictionary words and sentences made of words are ordered by the same
      // computed score as full input, so a common combination (wmjs 我们就是, xydj 需要多久) leads a rarer dictionary
      // word (文明建设, 需要大家) by its frequency and nothing else. The translator added the leading whole words as
      // one-word sentences. Corrected readings stay out, as for full input.
      deque<an<Sentence>> pool;
      std::set<string> seen;
      for (const auto& sentence : *sentences)
        if (!corrected(sentence) && seen.insert(sentence->text()).second) pool.push_back(sentence);
      vector<std::pair<double, an<Sentence>>> ranked;
      for (const auto& sentence : pool)
        ranked.emplace_back(score(*sentence) + rime_weight * sentence->weight(), sentence);
      if (ranked.empty()) { sentences->clear(); sentences->push_back(chosen); return; }
      // The first choice of the old order (the dictionary's first word, or Rime's first sentence when no word has
      // these initials) keeps its place unless another candidate's score is higher by the margin: near a tie the
      // dictionary count and the word model disagree both ways (jyb 进一步 / 加油吧), and a word that was right
      // must not move for that.
      const string kept = initials_first.empty() ? ranked.front().second->text() : initials_first;
      std::stable_sort(ranked.begin(), ranked.end(), [](const auto& a, const auto& b) { return a.first > b.first; });
      if (initials_margin > 0 && ranked.front().second->text() != kept) {
        const auto first = std::find_if(ranked.begin(), ranked.end(),
                                        [&](const auto& item) { return item.second->text() == kept; });
        if (first != ranked.end() && ranked.front().first - first->first < initials_margin)
          std::rotate(ranked.begin(), first, first + 1);
      }
      sentences->clear();
      for (const auto& item : ranked) {
        if (sentences->size() >= static_cast<size_t>(initials_choices)) break;
        sentences->push_back(item.second);
      }
      return;
    }
    // A typo correction never wins on the word model alone. Corrected sentences would also take
    // n-best places from typed readings (qunawanle lost 你去哪玩了 to 你去哪完了 once swapped letters
    // were corrections), so the choice is among sentences made from the same graph without
    // corrected words: the typed n-best, made again when corrections left two typed sentences or
    // fewer (rebuilding whenever one place was taken cost a per-key p95 of +3.5%, this +1.6%).
    // A sentence pays `near_penalty` for each word that is only the second dictionary word of its letters
    // (translator/sentence_near_homophone_margin lets those into the sentence graph: 充了 beside 冲了, 我妈 beside
    // 我吗). The dictionary's first word keeps its place unless the word model prefers the other by more than that.
    auto near_words = [](const Sentence& sentence) {
      const auto& words = sentence.components();
      return std::count_if(words.begin(), words.end(), [](const DictEntry& word) { return word.near_homophone; });
    };
    // Also honor existing Rime user_dict commit_count for 2..4 Han-char words immediately (even before
    // cyime_zh_word_freq.txt sees new commits), and discount near_homophone penalty for user-learned words.
    auto user_word_extra = [&](const Sentence& sentence) -> double {
      double extra = 0.0;
      for (const DictEntry& word : sentence.components()) {
        if (word.commit_count <= 0) continue;
        const size_t han = CountHanCharsIfPureHan(word.text);
        if (han < 2 || han > 4) continue;
        const auto found = personal_counts.find(word.text);
        const uint32_t pc = found != personal_counts.end() ? found->second : 0;
        const uint32_t uc = static_cast<uint32_t>(word.commit_count);
        if (uc > pc) extra += PersonalWordBonus(uc) - PersonalWordBonus(pc);
      }
      return extra;
    };
    auto effective_near_penalty = [&](const Sentence& sentence) -> double {
      double penalty = 0.0;
      const auto& words = sentence.components();
      const auto& lengths = sentence.word_lengths();
      const bool has_spans = sentence_graph && lengths.size() == words.size();
      size_t span_from = 0;
      for (size_t i = 0; i < words.size(); ++i) {
        const DictEntry& word = words[i];
        const size_t span_to = has_spans ? span_from + lengths[i] : 0;
        if (word.near_homophone) {
          double base_penalty = near_penalty;
          if (has_spans) {
            const auto row = sentence_graph->find(static_cast<int>(span_from));
            if (row != sentence_graph->end()) {
              const auto bucket = row->second.find(static_cast<int>(span_to));
              if (bucket != row->second.end()) {
                double top_weight = -std::numeric_limits<double>::infinity();
                for (const auto& entry : bucket->second) {
                  if (entry->near_homophone) continue;
                  if (q.enable_correction && q.IsCorrection(entry->code, span_to, span_from)) continue;
                  if (entry->weight > top_weight) top_weight = entry->weight;
                }
                if (std::isfinite(top_weight)) {
                  const double span_gap = std::max(0.0, top_weight - word.weight);
                  // Nearly tied high-frequency homophones (e.g. 只管 47832 vs 直观 33059, gap ~0.37)
                  // get a scaled-down penalty so the LM can choose by context, while rarer 2nd words
                  // (gap >= 1.5, ~4.5x rarer) keep the full near_penalty guard.
                  if (span_gap < 1.5) {
                    base_penalty = near_penalty * (0.20 + 0.80 * (span_gap / 1.5));
                  }
                }
              }
            }
          }
          uint32_t eff = word.commit_count > 0 ? static_cast<uint32_t>(word.commit_count) : 0;
          const auto found = personal_counts.find(word.text);
          if (found != personal_counts.end() && found->second > eff) eff = found->second;
          // 至少有效提交 2 次才开始减免近音惩罚，避免单次误选永久抹平近音防误触门槛（E-26）。
          if (eff < 2) {
            penalty += base_penalty;
          } else {
            penalty += std::max(0.0, base_penalty - 1.5 * std::log1p(static_cast<double>(eff)));
          }
        }
        if (has_spans) span_from = span_to;
      }
      return penalty;
    };
    // CyIME (learned_evidence.h): a learned word's picks raised its dictionary weight by evidence_bonus.
    const double learned_share = q.translator ? q.translator->learned_evidence_share() : 0.0;
    const double learned_prior = q.translator && q.translator->user_dict()
        ? q.translator->user_dict()->evidence_prior() : 0.0;
    auto learned_bonus = [&](const Sentence& sentence) {
      double bonus = 0;
      if (learned_share > 0 && learned_prior > 0)
        for (const auto& word : sentence.components()) {
          if (!(word.evidence_bonus > 0)) continue;
          const int32_t id = word_id(word.text);
          if (id == ::T9NgramModel::kUnseen) continue;
          bonus += cyime::LearnedTextBonus(word.evidence_bonus, word.evidence / learned_prior,
                                           ngram->LogProb(::T9NgramModel::kUnseen, id));
        }
      return bonus;
    };
    auto total = [&](const Sentence& sentence) {
      return score(sentence) + user_word_extra(sentence) + rime_weight * sentence.weight() -
             effective_near_penalty(sentence) + learned_share * learned_bonus(sentence);
    };
    deque<an<Sentence>> pool;
    for (const auto& sentence : *sentences)
      if (!corrected(sentence)) pool.push_back(sentence);
    // Sentences through a second dictionary word come on top of the n-best, so they do not count here.
    const auto typed = std::count_if(pool.begin(), pool.end(), [&](const auto& s) { return !near_words(*s); });
    if (typed <= 2 && pool.size() < sentences->size() && sentence_graph && poet) {
      // Spans holding no corrected syllable keep all their words without looking at each one.
      vector<std::pair<size_t, size_t>> corrected_edges;
      for (const auto& from : q.syllables.edges)
        for (const auto& to : from.second)
          for (const auto& spelling : to.second)
            if (spelling.second.is_correction) { corrected_edges.emplace_back(from.first, to.first); break; }
      WordGraph typed;
      for (const auto& from : *sentence_graph)
        for (const auto& to : from.second) {
          const bool clean = std::none_of(corrected_edges.begin(), corrected_edges.end(), [&](const auto& edge) {
            return edge.first >= from.first && edge.second <= to.first;
          });
          auto& bucket = typed[from.first][to.first];
          if (clean) { bucket = to.second; continue; }
          for (const auto& entry : to.second)
            if (!q.IsCorrection(entry->code, to.first, from.first)) bucket.push_back(entry);
        }
      auto remade = poet->MakeSentences(typed, q.syllables.interpreted_length,
                                        q.translator->GetPrecedingText(q.start), max_sentences, cutoff);
      for (auto& sentence : remade) {
        sentence->Offset(q.start);
        sentence->set_syllabifier(q.syllabifier);
      }
      if (exact_sentence && !corrected(exact_sentence)) remade.push_front(exact_sentence);
      if (!remade.empty()) pool = std::move(remade);
    }
    double chosen_score = -std::numeric_limits<double>::infinity();
    // The typed choice is made without the sentences through a second dictionary word, and the corrections below
    // are judged against it as before; the best of those sentences takes the first place only at the end, when
    // no correction did and its score, penalty paid, is still the higher one.
    an<Sentence> near_choice;
    double near_score = -std::numeric_limits<double>::infinity();
    vector<std::pair<double, an<Sentence>>> ranked;
    if (pool.empty() && q.enable_correction && !sentences->empty()) {
      // Every sentence needed at least one correction (e.g., an unreadable double-pinyin slip like `gp` for `go`
      // or `ww'iu'll`). Rescore all sentences with the word model and charge every correction beyond the minimum
      // slip count; within min_slips == 1, apply fair real-time tap spatial reranking when samples are available.
      auto slip_count = [](Sentence& s) -> int {
        const string marks = s.correction_marks();
        return static_cast<int>(std::count(marks.begin(), marks.end(), '='));
      };
      int min_slips = std::numeric_limits<int>::max();
      for (const auto& sentence : *sentences) {
        min_slips = std::min(min_slips, slip_count(*sentence));
      }
      const double extra_slip_penalty = slip_margin > 0 ? slip_margin : 6.0;
      struct ScoredCorr {
        double base_score;
        double final_score;
        an<Sentence> sentence;
      };
      vector<ScoredCorr> min_items;
      vector<ScoredCorr> extra_items;
      for (const auto& sentence : *sentences) {
        const int sc = slip_count(*sentence);
        const int extra = std::max(0, sc - min_slips);
        const double value = total(*sentence) - extra_slip_penalty * extra;
        if (sc == min_slips) min_items.push_back({value, value, sentence});
        else extra_items.push_back({value, value, sentence});
      }
      if (min_slips == 1 && spatial_prism && spatial_table && !spatial_table->empty() && min_items.size() >= 2) {
        std::stable_sort(min_items.begin(), min_items.end(),
                         [](const ScoredCorr& a, const ScoredCorr& b) { return a.base_score > b.base_score; });
        vector<double> prefix_costs;
        prefix_costs.reserve(min_items.size());
        for (const auto& item : min_items) {
          const auto c = spatial_cost(*item.sentence);
          if (!c.has_value()) break;
          prefix_costs.push_back(*c);
        }
        if (prefix_costs.size() >= 2) {
          double min_c = prefix_costs[0], max_c = prefix_costs[0];
          for (size_t i = 1; i < prefix_costs.size(); ++i) {
            min_c = std::min(min_c, prefix_costs[i]);
            max_c = std::max(max_c, prefix_costs[i]);
          }
          if (max_c - min_c >= 1e-6) {
            double lowest_prefix = std::numeric_limits<double>::infinity();
            for (size_t i = 0; i < prefix_costs.size(); ++i) {
              min_items[i].final_score = min_items[i].base_score - prefix_costs[i];
              lowest_prefix = std::min(lowest_prefix, min_items[i].final_score);
            }
            for (size_t i = prefix_costs.size(); i < min_items.size(); ++i) {
              min_items[i].final_score = std::min(min_items[i].base_score, lowest_prefix - 1e-4);
            }
            std::stable_sort(min_items.begin(),
                             min_items.begin() + static_cast<std::ptrdiff_t>(prefix_costs.size()),
                             [](const ScoredCorr& a, const ScoredCorr& b) { return a.final_score > b.final_score; });
          }
        }
      }
      auto emit = [&](const ScoredCorr& item) {
        if (runners_up) ranked.emplace_back(item.final_score, item.sentence);
        if (item.final_score > chosen_score) { chosen_score = item.final_score; chosen = item.sentence; }
      };
      for (const auto& item : min_items) emit(item);
      for (const auto& item : extra_items) emit(item);
    }
    const bool plain = std::any_of(pool.begin(), pool.end(), [](const auto& s) { return !s->fuzzy_spelling(); });
    for (const auto& sentence : pool) {
      const double value = total(*sentence);
      if (runners_up) ranked.emplace_back(value, sentence);
      if (plain && sentence->fuzzy_spelling()) {
        if (value > fuzzy_score) { fuzzy_score = value; fuzzy_choice = sentence; }
        continue;
      }
      if (near_words(*sentence)) {
        if (value > near_score) { near_score = value; near_choice = sentence; }
        continue;
      }
      if (value > chosen_score) { chosen_score = value; chosen = sentence; }
    }
    // `built` (t9/model_sentences): whole sentences the caller built with the word model. They are not made from
    // this graph, so they stand beside the pool as the sentences through a second dictionary word do: each word the
    // caller marked pays `near_penalty`, and the best one leads only at the end, the typed choice after it.
    // `built_rime_weight` weighs Rime's own sentence weights into this comparison alone (the typed choice above is
    // made without it).
    // A sentence through a second dictionary word that led while keys arrived (it beats the typed choice) and loses
    // the first place to a built one follows it, before the typed choice: what was first before the pause stays in
    // the menu, second. Not when the built one (or the typed choice) is the same text in other words.
    an<Sentence> near_led;
    // `built_fuzzy` (beside `built`, t9/model_sentences_fuzzy_penalty): how many syllables of each built sentence are
    // read only through a fuzzy spelling (模糊音); each costs `fuzzy_penalty`. Such a sentence guesses that the letters
    // were spelt with an accent: when one leads, the sentence that leads without them (what the comparison chose before
    // they joined) follows it, so a sentence typed right stays in the menu.
    an<Sentence> typed_led;
    if (built) {
      if (near_choice && near_score > chosen_score) near_led = near_choice;
      an<Sentence> typed_choice = near_choice;
      double typed_score = near_score;
      for (size_t i = 0; i < built->size(); ++i) {
        const auto& sentence = (*built)[i];
        const int fuzzy = built_fuzzy && i < built_fuzzy->size() ? (*built_fuzzy)[i] : 0;
        const double value = total(*sentence) + built_rime_weight * (sentence->weight() - chosen->weight()) -
                             fuzzy * fuzzy_penalty;
        if (runners_up) ranked.emplace_back(value, sentence);
        if (fuzzy && plain) {
          if (value > fuzzy_score) { fuzzy_score = value; fuzzy_choice = sentence; }
          continue;
        }
        if (value > near_score) { near_score = value; near_choice = sentence; }
        if (!fuzzy && value > typed_score) { typed_score = value; typed_choice = sentence; }
      }
      if (typed_choice && typed_choice != near_choice && typed_score > chosen_score &&
          typed_choice->text() != near_choice->text() && typed_choice->text() != chosen->text())
        typed_led = typed_choice;
      if (near_led && (near_led == near_choice || near_led->text() == near_choice->text() ||
                       near_led->text() == chosen->text() || (typed_led && near_led->text() == typed_led->text())))
        near_led.reset();
    }
    // All-layout post-pause Neural KV Reranking over clean, exact-typed whole sentences (pool + built).
    // Preserves user-learned entries (commit_count > 0) and never lets fuzzy or typo-corrected readings jump exact ones.
    if (T9RefiningSentences() && kv_opts && !kv_opts->model.empty() && T9UsesKvScorer(kv_opts->model)) {
      const an<Sentence> incumbent = (near_choice && near_score > chosen_score) ? near_choice : chosen;
      const double incumbent_score = (near_choice && near_score > chosen_score) ? near_score : chosen_score;
      auto kv_ok = [&](const an<Sentence>& s) {
        if (!s || s->fuzzy_spelling()) return false;
        const auto nchars = utf8::distance(s->text().begin(), s->text().end());
        const int min_c = std::max(4, kv_opts->min_syllables);
        if (nchars < min_c || nchars > 36) return false;
        if (nchars == 4 && s->components().size() < 2) return false;
        const bool learned_out = !(q.translator && q.translator->learned_evidence());
        if (std::any_of(s->components().begin(), s->components().end(), [&](const DictEntry& w) {
          return (learned_out && w.commit_count > 0) || w.IsPredictiveMatch();
        })) return false;
        return !has_blocked_cross_merge(*s);
      };
      if (kv_ok(incumbent) && std::isfinite(incumbent_score)) {
        struct Cand { double eng_score; an<Sentence> sent; bool from_near; };
        vector<Cand> cands;
        std::set<string> seen_txt;
        cands.push_back({incumbent_score, incumbent, incumbent == near_choice});
        seen_txt.insert(incumbent->text());

        vector<Cand> others;
        for (const auto& s : pool) {
          if (plain && s->fuzzy_spelling()) continue;
          if (!kv_ok(s) || !seen_txt.insert(s->text()).second) continue;
          others.push_back({total(*s), s, near_words(*s) > 0});
        }
        if (built) {
          for (size_t i = 0; i < built->size(); ++i) {
            const int fz = (built_fuzzy && i < built_fuzzy->size()) ? (*built_fuzzy)[i] : 0;
            if (fz && plain) continue;
            const auto& s = (*built)[i];
            if (!kv_ok(s) || !seen_txt.insert(s->text()).second) continue;
            const double val = total(*s) + built_rime_weight * (s->weight() - chosen->weight()) - fz * fuzzy_penalty;
            others.push_back({val, s, true});
          }
        }
        std::stable_sort(others.begin(), others.end(), [](const Cand& a, const Cand& b) {
          return a.eng_score > b.eng_score;
        });
        const size_t cap = static_cast<size_t>(std::max(2, std::min(28, kv_opts->max_candidates)));
        for (size_t i = 0; i < others.size() && cands.size() < cap; ++i) {
          cands.push_back(std::move(others[i]));
        }
        if (cands.size() >= 2) {
          vector<string> texts;
          texts.reserve(cands.size());
          for (const auto& c : cands) texts.push_back(c.sent->text());
          vector<double> neural;
          const string kv_ctx = kv_opts->use_context ? left_context : string();
          if (T9ScoreSentencesSync(kv_opts->model, kv_ctx, texts, &neural) &&
              neural.size() == cands.size() && std::isfinite(neural[0])) {
            size_t win = 0;
            double best_gain = kv_opts->margin;
            for (size_t j = 1; j < cands.size(); ++j) {
              if (!std::isfinite(neural[j])) continue;
              const double gain = (cands[j].eng_score - cands[0].eng_score) +
                                  kv_opts->weight * (neural[j] - neural[0]);
              if (gain > best_gain) { best_gain = gain; win = j; }
            }
            if (win > 0) {
              // Promote KV winner into near_choice slot so existing incumbent remains runner-up behind it!
              near_choice = cands[win].sent;
              near_score = chosen_score + best_gain + 1e-3;
              if (incumbent != chosen && incumbent->text() != near_choice->text() && incumbent->text() != chosen->text()) {
                near_led = incumbent;
              }
            }
            if (runners_up) {
              for (auto& rk : ranked) {
                for (size_t j = 0; j < cands.size(); ++j) {
                  if (std::isfinite(neural[j]) && rk.second->text() == cands[j].sent->text()) {
                    rk.first = cands[j].eng_score + kv_opts->weight * (neural[j] - neural[0]) +
                               (j == win && win > 0 ? 50.0 : 0.0);
                    break;
                  }
                }
              }
            }
          }
        }
      }
    }
    if (fuzzy_choice && !(fuzzy_score > std::max(chosen_score, near_score))) fuzzy_choice.reset();
    // Single-character homophone probe + boundary-backoff local context check:
    // 1) On long sentences (especially with typo corrections where Poet's 24-sentence beam is crowded and
    //    model_sentences skips), frequent single-char homophones (又 beside 有, 打 beside 大, 再 beside 在)
    //    can fall out of the pool. Probing single-char slots directly from sentence_graph recovers them.
    // 2) When two 1-char homophone variants are close in full DP (|d8| < 1.5) and BOTH had the disputed char
    //    swallowed at the edge of a >=4-char chunk that immediately backed off to an unseen bigram
    //    (e.g. 是不是有|进一步提升 vs 是不是又|进一步提升), a short local window with max word length 3
    //    restores the real word-level context (又 -> 进一步 -> 提升) without hurting genuine 4+ char phrases.
    auto char_offsets = [](const string& text) {
      vector<size_t> at{0};
      for (size_t i = 0; i < text.size();) {
        const unsigned char c = static_cast<unsigned char>(text[i]);
        i += c < 0x80 ? 1 : c < 0xE0 ? 2 : c < 0xF0 ? 3 : 4;
        at.push_back(std::min(i, text.size()));
      }
      return at;
    };
    auto has_swallowed_edge_backoff = [&](const string& text, size_t target_char) -> bool {
      const auto at = char_offsets(text);
      const size_t n = at.size() - 1;
      if (target_char >= n || n < 5) return false;
      struct Node {
        double value;
        int32_t prev2, prev1;
        bool started;
        size_t start_pos;
        int prev_state;
        bool bigram_hit;
      };
      constexpr size_t kStates = 4;
      auto log_add = [](double a, double b) {
        if (!std::isfinite(a)) return b;
        if (!std::isfinite(b)) return a;
        return std::max(a, b) + std::log1p(std::exp(-std::fabs(a - b)));
      };
      const int32_t root = ngram_sentence_start ? ngram->Bos() : ::T9NgramModel::kUnseen;
      vector<vector<Node>> states(n + 1);
      states[0].push_back({0.0, root, root, false, 0, -1, true});
      string sub;
      sub.reserve(32);
      for (size_t end = 1; end <= n; ++end) {
        auto& here = states[end];
        for (size_t start = end > 8 ? end - 8 : 0; start < end; ++start) {
          if (states[start].empty()) continue;
          sub.assign(text, at[start], at[end] - at[start]);
          const int32_t id = word_id(sub);
          if (id == ::T9NgramModel::kUnseen && end - start > 1) continue;
          for (size_t si = 0; si < states[start].size(); ++si) {
            const Node& from = states[start][si];
            const double value = from.value + (from.started
                ? ngram->LogProb3(from.prev2, from.prev1, id) : ngram->Start(id, ngram_sentence_start));
            const bool hit = !from.started || ngram->HasBigram(from.prev1, id);
            const Node next{value, from.started ? from.prev1 : root, id, true, start, static_cast<int>(si), hit};
            auto same = std::find_if(here.begin(), here.end(), [&](const Node& s) { return s.prev1 == id; });
            if (same != here.end()) {
              const double sum = log_add(same->value, value);
              if (value > same->value) *same = next;
              same->value = sum;
              continue;
            }
            if (here.size() < kStates) { here.push_back(next); continue; }
            auto worst = std::min_element(here.begin(), here.end(),
                                          [](const Node& a, const Node& b) { return a.value < b.value; });
            if (value > worst->value) *worst = next;
          }
        }
      }
      if (states[n].empty()) return false;
      auto best_it = std::max_element(states[n].begin(), states[n].end(),
                                      [](const Node& a, const Node& b) { return a.value < b.value; });
      struct Span { size_t start, end; bool hit_in; };
      vector<Span> spans;
      size_t cur_end = n;
      int cur_idx = static_cast<int>(best_it - states[n].begin());
      while (cur_end > 0 && cur_idx >= 0 && static_cast<size_t>(cur_idx) < states[cur_end].size()) {
        const Node& node = states[cur_end][cur_idx];
        spans.push_back({node.start_pos, cur_end, node.bigram_hit});
        cur_end = node.start_pos;
        cur_idx = node.prev_state;
      }
      std::reverse(spans.begin(), spans.end());
      for (size_t i = 0; i < spans.size(); ++i) {
        if (target_char < spans[i].start || target_char >= spans[i].end) continue;
        if (spans[i].end - spans[i].start < 4) return false;
        const bool right_backoff = (i + 1 < spans.size()) && !spans[i + 1].hit_in;
        const bool left_backoff = (i > 0) && !spans[i].hit_in;
        return (target_char == spans[i].end - 1 && right_backoff) ||
               (target_char == spans[i].start && left_backoff);
      }
      return false;
    };
    auto local_window_score = [&](const string& text, size_t target_char) -> double {
      const auto at = char_offsets(text);
      const size_t total_chars = at.size() - 1;
      const size_t lo = target_char > 4 ? target_char - 4 : 0;
      const size_t hi = std::min(total_chars, target_char + 5);
      const size_t n = hi - lo;
      if (n == 0) return -std::numeric_limits<double>::infinity();
      struct State { double value; int32_t prev2, prev1; bool started; };
      constexpr size_t kStates = 4;
      constexpr size_t kMaxLocalWord = 3;
      auto log_add = [](double a, double b) {
        if (!std::isfinite(a)) return b;
        if (!std::isfinite(b)) return a;
        return std::max(a, b) + std::log1p(std::exp(-std::fabs(a - b)));
      };
      vector<vector<State>> states(n + 1);
      states[0].push_back({0.0, ::T9NgramModel::kUnseen, ::T9NgramModel::kUnseen, false});
      for (size_t end = 1; end <= n; ++end) {
        auto& here = states[end];
        for (size_t start = end > kMaxLocalWord ? end - kMaxLocalWord : 0; start < end; ++start) {
          if (states[start].empty()) continue;
          const string sub = text.substr(at[lo + start], at[lo + end] - at[lo + start]);
          const int32_t id = word_id(sub);
          if (id == ::T9NgramModel::kUnseen && end - start > 1) continue;
          for (const State& from : states[start]) {
            const double value = from.value + (from.started
                ? ngram->LogProb3(from.prev2, from.prev1, id) : ngram->Start(id, false));
            const State next{value, from.started ? from.prev1 : ::T9NgramModel::kUnseen, id, true};
            auto same = std::find_if(here.begin(), here.end(), [&](const State& s) { return s.prev1 == id; });
            if (same != here.end()) {
              const double sum = log_add(same->value, value);
              if (value > same->value) *same = next;
              same->value = sum;
              continue;
            }
            if (here.size() < kStates) { here.push_back(next); continue; }
            auto worst = std::min_element(here.begin(), here.end(),
                                          [](const State& a, const State& b) { return a.value < b.value; });
            if (value > worst->value) *worst = next;
          }
        }
      }
      double best = -std::numeric_limits<double>::infinity();
      for (const State& s : states[n]) best = log_add(best, s.value);
      return best;
    };
    thread_local vector<ContextPairRecord> pair_records;
    thread_local uint64_t pair_gen = 0;
    PersonalContextPairStore::Instance().SyncSnapshot(pair_records, pair_gen);
    const string pair_schema_group = keys_per_syllable > 0 ? "dp" : "full";
    const int64_t pair_now_ms = pair_records.empty() ? 0 : NowEpochMs();
    std::unordered_set<string> tier1_boosted_texts;
    auto refine_single_char_homophones = [&](an<Sentence>& lead, double& lead_total, bool add_to_ranked) -> an<Sentence> {
      if (!sentence_graph || !q.translator || !lead || lead->start() != q.start) return nullptr;
      const auto& words = lead->components();
      const auto& lengths = lead->word_lengths();
      if (words.size() < 2 || lengths.size() != words.size()) return nullptr;
      const double lead_lm = score(*lead);
      if (!std::isfinite(lead_lm)) return nullptr;
      const double base_total = std::isfinite(lead_total) ? lead_total : total(*lead);
      const string lead_text = lead->text();
      const auto lead_offsets = char_offsets(lead_text);
      an<Sentence> winner;
      double winner_gain = 0.0;
      double winner_total = base_total;
      bool winner_from_pair_t2 = false;
      an<Sentence> tier1_alt;
      double tier1_alt_bias = -1.0;
      size_t span_from = 0;
      size_t char_pos = 0;
      int probed_slots = 0;
      constexpr int kMaxProbedSlots = 12;
      for (size_t i = 0; i < words.size() && probed_slots < kMaxProbedSlots; ++i) {
        const size_t span_to = span_from + lengths[i];
        const size_t han = CountHanCharsIfPureHan(words[i].text);
        if (han == 1 && !(q.enable_correction && q.IsCorrection(words[i].code, span_to, span_from))) {
          const auto row = sentence_graph->find(static_cast<int>(span_from));
          if (row != sentence_graph->end()) {
            const auto bucket = row->second.find(static_cast<int>(span_to));
            if (bucket != row->second.end()) {
              ++probed_slots;
              const string slot_left = (!pair_records.empty() && char_pos < lead_offsets.size())
                  ? TrailingHanSubstr(lead_text.substr(0, lead_offsets[char_pos]), 3) : "";
              const string slot_right = (!pair_records.empty() && char_pos + 1 < lead_offsets.size())
                  ? LeadingHanSubstr(lead_text.substr(lead_offsets[char_pos + 1]), 3) : "";
              const auto pair_targets = (!pair_records.empty() && (!slot_left.empty() || !slot_right.empty()))
                  ? CollectSingleCharPairTargets(pair_records, pair_schema_group, slot_left, slot_right,
                                                 words[i].text, pair_now_ms)
                  : std::unordered_set<string>();
              int alts_tried = 0;
              bool base_backoff_checked = false;
              bool base_backoff = false;
              double base_local = 0.0;
              for (const auto& entry : bucket->second) {
                const bool is_pair_target = !pair_targets.empty() && pair_targets.count(entry->text) > 0;
                if (!is_pair_target && alts_tried >= 3) continue;
                if (entry->near_homophone || entry->text == words[i].text) continue;
                if (CountHanCharsIfPureHan(entry->text) != 1) continue;
                if (q.enable_correction && q.IsCorrection(entry->code, span_to, span_from)) continue;
                if (!is_pair_target && entry->weight < words[i].weight - 2.5) continue;
                if (!is_pair_target) ++alts_tried;
                auto variant = New<Sentence>(q.translator->language());
                const double v_weight = lead->weight() + (entry->weight - words[i].weight);
                size_t pos = 0;
                for (size_t k = 0; k < words.size(); ++k) {
                  pos += lengths[k];
                  variant->Extend(k == i ? *entry : words[k], pos, v_weight);
                }
                variant->Offset(q.start);
                variant->set_syllabifier(q.syllabifier);
                variant->set_quality(lead->quality());
                const double v_lm = score(*variant);
                const double v_total = v_lm + user_word_extra(*variant) + rime_weight * variant->weight() -
                                       effective_near_penalty(*variant);
                const double d8 = v_lm - lead_lm;
                const double dt = v_total - base_total;
                double gain = dt;
                bool promoted_by_pair_t2 = false;
                if (gain <= 0.0 && std::fabs(d8) < 1.5) {
                  if (!base_backoff_checked) {
                    base_backoff_checked = true;
                    base_backoff = has_swallowed_edge_backoff(lead_text, char_pos);
                    if (base_backoff) base_local = local_window_score(lead_text, char_pos);
                  }
                  if (base_backoff && has_swallowed_edge_backoff(variant->text(), char_pos)) {
                    const double dlw = local_window_score(variant->text(), char_pos) - base_local;
                    if (dlw > 0.15) gain = dlw;
                  }
                }
                PairBiasInfo pb;
                if (!pair_records.empty() && (!slot_left.empty() || !slot_right.empty())) {
                  pb = EvalPairBias(pair_records, pair_schema_group, slot_left, slot_right,
                                    entry->text, words[i].text, pair_now_ms);
                  if (pb.cand_score >= kContextPairTier2MinScore &&
                      pb.cand_sessions >= kContextPairTier2MinSessions &&
                      pb.cand_score > pb.base_score &&
                      pb.bias >= kContextPairTier2MinBias &&
                      (dt + pb.bias) > 0.0) {
                    if (dt + pb.bias > gain) {
                      gain = dt + pb.bias;
                      promoted_by_pair_t2 = true;
                    }
                  }
                }
                if (gain > winner_gain) {
                  winner_gain = gain;
                  winner = variant;
                  winner_total = std::max(v_total, base_total + gain);
                  winner_from_pair_t2 = promoted_by_pair_t2;
                } else if (pb.cand_score >= kContextPairTier1MinScore &&
                           pb.cand_score > pb.base_score &&
                           dt > kContextPairTier1MaxDeficit) {
                  // Tier 1: one explicit confirmation guarantees the full alternative sentence
                  // enters #2 in runners_up (or returns as fixed_alt when add_to_ranked == false).
                  const double tier1_score = std::max(v_total, base_total - 0.01);
                  if (add_to_ranked && runners_up) {
                    tier1_boosted_texts.insert(variant->text());
                    auto existing = std::find_if(ranked.begin(), ranked.end(),
                                                 [&](const auto& item) { return item.second->text() == variant->text(); });
                    if (existing == ranked.end()) {
                      ranked.emplace_back(tier1_score, variant);
                    } else {
                      existing->first = std::max(existing->first, tier1_score);
                    }
                  } else if (pb.bias > tier1_alt_bias) {
                    tier1_alt_bias = pb.bias;
                    tier1_alt = variant;
                  }
                } else if (add_to_ranked && runners_up && dt > -1.8) {
                  if (std::none_of(ranked.begin(), ranked.end(),
                                   [&](const auto& item) { return item.second->text() == variant->text(); })) {
                    ranked.emplace_back(v_total, variant);
                  }
                }
              }
            }
          }
        }
        if (han > 0) {
          char_pos += han;
        } else {
          const auto sub_at = char_offsets(words[i].text);
          char_pos += sub_at.size() - 1;
        }
        span_from = span_to;
      }
      if (!winner) return tier1_alt;
      an<Sentence> displaced = lead;
      lead = winner;
      lead_total = winner_total;
      if (add_to_ranked && runners_up) {
        const double displaced_rank_score = winner_from_pair_t2
            ? std::max(base_total, winner_total - 0.01) : base_total;
        auto disp_it = std::find_if(ranked.begin(), ranked.end(),
                                    [&](const auto& item) { return item.second->text() == displaced->text(); });
        if (disp_it == ranked.end()) {
          ranked.emplace_back(displaced_rank_score, displaced);
        } else {
          disp_it->first = std::max(disp_it->first, displaced_rank_score);
        }
        auto win_it = std::find_if(ranked.begin(), ranked.end(),
                                   [&](const auto& item) { return item.second->text() == winner->text(); });
        if (win_it == ranked.end()) {
          ranked.emplace_back(winner_total, winner);
        } else {
          win_it->first = std::max(win_it->first, winner_total);
        }
      }
      return displaced;
    };
    if (chosen && (!near_choice || near_score <= chosen_score)) {
      refine_single_char_homophones(chosen, chosen_score, true);
    } else if (!pair_records.empty() && near_choice && near_score > chosen_score) {
      refine_single_char_homophones(near_choice, near_score, true);
    }
    // Multi-char (and existing-pool) personal bilateral-context pair rescore:
    // covers 2..4 Han-char word-pair edits (e.g. 有一次 -> 又一次) as well as pool/built pairs.
    if (!pair_records.empty() && chosen && (!near_choice || near_score <= chosen_score) && runners_up) {
      const string lead_text = chosen->text();
      an<Sentence> t2_winner;
      double t2_score = chosen_score;
      for (auto& item : ranked) {
        if (!item.second || item.second->text() == lead_text) continue;
        if (tier1_boosted_texts.count(item.second->text()) > 0) continue;
        string left_ctx, right_ctx, base_word, cand_word;
        if (!ExtractSingleSpanDiff(lead_text, item.second->text(), left_ctx, right_ctx, base_word, cand_word)) {
          continue;
        }
        const PairBiasInfo pb = EvalPairBias(pair_records, pair_schema_group, left_ctx, right_ctx,
                                             cand_word, base_word, pair_now_ms);
        if (pb.cand_score < kContextPairTier1MinScore || pb.cand_score <= pb.base_score) continue;
        const double base_diff = item.first - chosen_score;
        if (pb.cand_score >= kContextPairTier2MinScore &&
            pb.cand_sessions >= kContextPairTier2MinSessions &&
            pb.bias >= kContextPairTier2MinBias &&
            (base_diff + pb.bias) > 0.0) {
          const double cand_t2 = chosen_score + base_diff + pb.bias;
          if (cand_t2 > t2_score) {
            t2_score = cand_t2;
            t2_winner = item.second;
          }
        } else if (base_diff > kContextPairTier1MaxDeficit) {
          item.first = std::max(item.first, chosen_score - 0.01);
        }
      }
      if (t2_winner) {
        const string displaced_text = chosen->text();
        const double keep_old_score = std::max(chosen_score, t2_score - 0.01);
        for (auto& item : ranked) {
          if (item.second->text() == displaced_text) item.first = std::max(item.first, keep_old_score);
          if (item.second->text() == t2_winner->text()) item.first = std::max(item.first, t2_score);
        }
        chosen = t2_winner;
        chosen_score = t2_score;
      }
    }
    if (runners_up) {
      std::stable_sort(ranked.begin(), ranked.end(), [](const auto& a, const auto& b) { return a.first > b.first; });
      runners_up->clear();
      for (const auto& item : ranked) runners_up->emplace_back(ranked.front().first - item.first, item.second);
    }
    // Cache total(sentence) and slip counts across stray/tail/slip passes so no sentence is DP-scored 2-3x.
    std::unordered_map<const Sentence*, double> post_total_cache;
    std::unordered_map<const Sentence*, std::ptrdiff_t> post_slips_cache;
    auto cached_total = [&](const an<Sentence>& sentence) -> double {
      const Sentence* key = sentence.get();
      const auto it = post_total_cache.find(key);
      if (it != post_total_cache.end()) return it->second;
      const double value = total(*sentence);
      post_total_cache.emplace(key, value);
      return value;
    };
    auto cached_eq_count = [&](const an<Sentence>& sentence) -> std::ptrdiff_t {
      const Sentence* key = sentence.get();
      const auto it = post_slips_cache.find(key);
      if (it != post_slips_cache.end()) return it->second;
      const string marks = sentence->correction_marks();
      const std::ptrdiff_t count = std::count(marks.begin(), marks.end(), '=');
      post_slips_cache.emplace(key, count);
      return count;
    };
    // With stray initials (Syllabifier::MarkStrayInitials) the typed reading stands only through initials weighed as
    // slips, so the corrected n-best is chosen by the word model too and leads (清晨 over 清真 in 是清晨的一杯).
    if (!pool.empty() && q.syllables.cyime_stray_initials && q.enable_correction && !slip_only) {
      // t9/extra_corrections_pay_margin: every correction after a sentence's first costs `slip_margin` here too.
      // Without it a sentence that also left out a letter pressed twice led for being a word shorter
      // (nizhdjia...butinghuaa: 不听话 over 不听话啊; burannixanle: 不然闲了 over 不然你惨了).
      const bool pay = slip_margin > 0 && q.translator && q.translator->extra_corrections_pay_margin();
      const double margin = q.translator ? q.translator->stray_correction_margin()
                                         : -std::numeric_limits<double>::infinity();
      if (stray_decided && std::isfinite(margin)) *stray_decided = true;
      struct Eligible { double value; int slips; an<Sentence> sentence; };
      vector<Eligible> eligible;
      for (const auto& sentence : *sentences) {
        if (!corrected(sentence)) continue;
        const int slips = static_cast<int>(cached_eq_count(sentence));
        double value = cached_total(sentence);
        if (pay) {
          value -= slip_margin * (std::max<int>(0, slips - 1) +
                                  (needs_fuzzy(sentence) && !needs_fuzzy(chosen) ? 1 : 0));
        }
        if (value > chosen_score + margin) eligible.push_back({value, slips, sentence});
      }
      if (!eligible.empty()) {
        std::stable_sort(eligible.begin(), eligible.end(),
                         [](const Eligible& a, const Eligible& b) { return a.value > b.value; });
        an<Sentence> fixed = eligible.front().sentence;
        if (eligible.front().slips == 1 && spatial_prism && spatial_table && !spatial_table->empty()) {
          vector<Eligible> single_slip;
          for (const auto& item : eligible) {
            if (item.slips == 1) single_slip.push_back(item);
          }
          if (tap_spatial::ApplyFairSpatialRerank(
                  single_slip,
                  [](const Eligible& e) { return e.value; },
                  [&](const Eligible& e) { return spatial_cost(*e.sentence); })) {
            fixed = single_slip.front().sentence;
          }
        }
        sentences->clear();
        sentences->push_back(fixed);
        sentences->push_back(chosen);
        return;
      }
    }
    // A slip in the last syllable (nihso, jintisn, xiexir, nihap): the typed letters only read as abbreviations
    // (你受, 近体是你, 歇息人), which MarkStrayInitials leaves alone because the last syllable may still be typed.
    // The corrected sentence leads when the typed letters cannot be read in full, its corrections are all in a
    // last word of three letters or more, and it beats the typed choice by `tail_correction_margin`
    // (t9/tail_correction_margin, ln units; 0 keeps the typed reading first as before). The typed choice follows.
    if (tail_correction_margin > 0 && q.enable_correction && std::isfinite(chosen_score) && !corrected(chosen) &&
        !TypedReadsInFull(q.syllables)) {
      struct Eligible { double value; int slips; an<Sentence> sentence; };
      vector<Eligible> eligible;
      for (const auto& sentence : *sentences) {
        if (!corrected(sentence) || !CorrectedOnlyAtTail(q, *sentence)) continue;
        const double value = cached_total(sentence);
        if (value > chosen_score + tail_correction_margin) {
          const int slips = static_cast<int>(cached_eq_count(sentence));
          eligible.push_back({value, slips, sentence});
        }
      }
      if (!eligible.empty()) {
        std::stable_sort(eligible.begin(), eligible.end(),
                         [](const Eligible& a, const Eligible& b) { return a.value > b.value; });
        an<Sentence> tail = eligible.front().sentence;
        if (eligible.front().slips == 1 && spatial_prism && spatial_table && !spatial_table->empty()) {
          vector<Eligible> single_slip;
          for (const auto& item : eligible) {
            if (item.slips == 1) single_slip.push_back(item);
          }
          if (tap_spatial::ApplyFairSpatialRerank(
                  single_slip,
                  [](const Eligible& e) { return e.value; },
                  [&](const Eligible& e) { return spatial_cost(*e.sentence); })) {
            tail = single_slip.front().sentence;
          }
        }
        sentences->clear();
        sentences->push_back(tail);
        sentences->push_back(chosen);
        return;
      }
    }
    // A slip anywhere in a sentence (2026-11-13, nichifanoema: 你吃饭哦饿吗 led 你吃饭了吗). Pinyin is dense, so the
    // letters of a slip nearly always still read as something and the typed reading kept the first place whatever it
    // said. A corrected sentence among Rime's n-best now leads when the word model finds it more likely than the
    // typed choice by `slip_margin` for every corrected syllable (t9/slip_correction_margin, ln units; 0: off).
    // The typed choice follows. When no corrected sentence crosses `slip_margin`, keep the best single-slip
    // non-fuzzy corrected sentence as runner-up if the word model prefers it by > 3.0 ln (~20x) over `chosen`.
    an<Sentence> slip_runner_up;
    bool slip_runner_up_confident = false;
    if (slip_margin > 0 && q.enable_correction && std::isfinite(chosen_score) && !corrected(chosen)) {
      auto slips_of = [&](const an<Sentence>& sentence) {
        return std::max<std::ptrdiff_t>(1, cached_eq_count(sentence)) +
               (needs_fuzzy(sentence) && !needs_fuzzy(chosen) ? 1 : 0);
      };
      const bool chosen_fuzzy = needs_fuzzy(chosen);
      for (const auto& sentence : *sentences) {
        if (!corrected(sentence) || cached_total(sentence) - slip_margin * slips_of(sentence) <= chosen_score) continue;
        for (const auto& typed : TypedCounterparts(q, *sentence, sentence_graph)) {
          if (corrected(typed) || (!chosen_fuzzy && needs_fuzzy(typed))) continue;
          const double value = cached_total(typed);
          if (value > chosen_score) { chosen_score = value; chosen = typed; }
        }
      }
      struct Eligible { double value; std::ptrdiff_t slips; an<Sentence> sentence; };
      vector<Eligible> eligible;
      constexpr double kSlipRunnerUpMinGain = 3.0;
      const double top_score = (near_choice && near_score > chosen_score) ? near_score : chosen_score;
      double best_alt_score = top_score + kSlipRunnerUpMinGain;
      an<Sentence> kept_fix;
      double kept_score = -std::numeric_limits<double>::infinity();
      for (const auto& sentence : *sentences) {
        if (!corrected(sentence)) continue;
        const std::ptrdiff_t sc = slips_of(sentence);
        const double raw_score = cached_total(sentence);
        const double value = raw_score - slip_margin * sc;
        if (value > chosen_score) eligible.push_back({value, sc, sentence});
        if (value > kept_score) { kept_score = value; kept_fix = sentence; }
        if (sc == 1 && sentence->text() != chosen->text() && raw_score > best_alt_score) {
          best_alt_score = raw_score;
          slip_runner_up = sentence;
          slip_runner_up_confident = true;
        }
      }
      if (!slip_runner_up && kept_fix && kept_fix->text() != chosen->text()) {
        slip_runner_up = kept_fix;
      }
      if (!eligible.empty()) {
        std::stable_sort(eligible.begin(), eligible.end(),
                         [](const Eligible& a, const Eligible& b) { return a.value > b.value; });
        an<Sentence> fixed = eligible.front().sentence;
        if (eligible.front().slips == 1 && spatial_prism && spatial_table && !spatial_table->empty()) {
          vector<Eligible> single_slip;
          for (const auto& item : eligible) {
            if (item.slips == 1) single_slip.push_back(item);
          }
          if (tap_spatial::ApplyFairSpatialRerank(
                  single_slip,
                  [](const Eligible& e) { return e.value; },
                  [&](const Eligible& e) { return spatial_cost(*e.sentence); })) {
            fixed = single_slip.front().sentence;
          }
        }
        double fixed_raw = cached_total(fixed);
        an<Sentence> fixed_alt = refine_single_char_homophones(fixed, fixed_raw, false);
        sentences->clear();
        sentences->push_back(fixed);
        if (fixed_alt && fixed_alt->text() != fixed->text() && fixed_alt->text() != chosen->text())
          sentences->push_back(fixed_alt);
        sentences->push_back(chosen);
        return;
      }
    }
    if (near_choice && near_score > chosen_score) {
      sentences->clear();
      sentences->push_back(near_choice);
      const bool promote_slip = slip_runner_up && slip_runner_up_confident &&
          slip_runner_up->text() != chosen->text() &&
          slip_runner_up->text() != near_choice->text() &&
          (!typed_led || slip_runner_up->text() != typed_led->text()) &&
          (!near_led || slip_runner_up->text() != near_led->text());
      if (promote_slip) sentences->push_back(slip_runner_up);
      if (typed_led) sentences->push_back(typed_led);
      if (near_led) sentences->push_back(near_led);
      sentences->push_back(chosen);
      if (fuzzy_choice && fuzzy_choice->text() != chosen->text() && fuzzy_choice->text() != near_choice->text() &&
          (!promote_slip || fuzzy_choice->text() != slip_runner_up->text()))
        sentences->push_back(fuzzy_choice);
      if (slip_runner_up && !promote_slip && slip_runner_up->text() != chosen->text() &&
          slip_runner_up->text() != near_choice->text() &&
          (!fuzzy_choice || slip_runner_up->text() != fuzzy_choice->text()))
        sentences->push_back(slip_runner_up);
      return;
    }
    sentences->clear();
    sentences->push_back(chosen);
    if (slip_runner_up && slip_runner_up->text() != chosen->text())
      sentences->push_back(slip_runner_up);
    if (fuzzy_choice && fuzzy_choice->text() != chosen->text() &&
        (!slip_runner_up || fuzzy_choice->text() != slip_runner_up->text()))
      sentences->push_back(fuzzy_choice);
    if (rime_best && rime_best != chosen && corrected(rime_best) &&
        (!slip_runner_up || rime_best->text() != slip_runner_up->text()))
      sentences->push_back(rime_best);
    return;
  }
  sentences->clear();
  sentences->push_back(chosen);
  if (fuzzy_choice && fuzzy_choice->text() != chosen->text())
    sentences->push_back(fuzzy_choice);
  if (rime_best && rime_best != chosen && corrected(rime_best)) sentences->push_back(rime_best);
}

namespace {
// ln P(text) under the word model, over its best split into model words (up to 8 characters); the first word
// is not scored as a sentence start (the 14-key schema does not pass the committed text).
double T9TextLogProb(const T9NgramModel* ngram, const string& text) {
  vector<size_t> at{0};
  for (size_t i = 0; i < text.size();) {
    const unsigned char c = static_cast<unsigned char>(text[i]);
    i += c < 0x80 ? 1 : c < 0xE0 ? 2 : c < 0xF0 ? 3 : 4;
    at.push_back(std::min(i, text.size()));
  }
  const size_t n = at.size() - 1;
  struct State { double value; int32_t prev2, prev1; };
  vector<vector<State>> states(n + 1);
  constexpr size_t kStates = 4;
  for (size_t end = 1; end <= n; ++end) {
    auto& here = states[end];
    for (size_t start = end > 8 ? end - 8 : 0; start < end; ++start) {
      if (start && states[start].empty()) continue;
      const int32_t id = ngram->Id(text.substr(at[start], at[end] - at[start]));
      if (id == ::T9NgramModel::kUnseen && end - start > 1) continue;
      vector<State> from = start ? states[start] : vector<State>{{0, ::T9NgramModel::kUnseen, ::T9NgramModel::kUnseen}};
      for (const State& s : from) {
        const double value = s.value + (start ? ngram->LogProb3(s.prev2, s.prev1, id) : ngram->Start(id, false));
        const State next{value, s.prev1, id};
        auto same = std::find_if(here.begin(), here.end(), [&](const State& o) { return o.prev1 == id; });
        if (same != here.end()) { if (value > same->value) *same = next; continue; }
        if (here.size() < kStates) { here.push_back(next); continue; }
        auto worst = std::min_element(here.begin(), here.end(),
                                      [](const State& a, const State& b) { return a.value < b.value; });
        if (value > worst->value) *worst = next;
      }
    }
  }
  double best = -std::numeric_limits<double>::infinity();
  for (const State& s : states[n]) best = std::max(best, s.value);
  return best;
}
}  // namespace

void T9PreferMergedTailWord(const T9ScriptQuery& q, const T9NgramModel* ngram, double margin,
                            const an<DictEntry>& word, deque<an<Sentence>>* sentences) {
  if (!ngram || margin <= 0 || !word || sentences->empty()) return;
  const auto& sentence = sentences->front();
  if (sentence->text() == word->text) return;
  // 都是 -7.3 against 都啊 -15.5 goes first; 真的是 -8.2 against 真的啊 -9.6 does not (margin ln 20, the gate
  // used for other readings the letters only partly spell), nor 猪上树 against 智商啊.
  if (T9TextLogProb(ngram, word->text) <= T9TextLogProb(ngram, sentence->text()) + margin) return;
  auto first = New<Sentence>(q.translator->language());
  first->Extend(*word, q.end_of_input - q.start, word->weight);
  first->Offset(q.start);
  first->set_syllabifier(q.syllabifier);
  first->set_weight(sentence->weight());
  first->set_quality(sentence->quality());
  sentences->push_front(first);
}

namespace proc_profile {

namespace {
std::atomic<bool> g_enabled{false};
thread_local uint64_t t_slots[kCount] = {};
}  // namespace

bool Enabled() { return g_enabled.load(std::memory_order_relaxed); }
void SetEnabled(bool enabled) { g_enabled.store(enabled, std::memory_order_relaxed); }
void Reset() {
  for (int i = 0; i < kCount; ++i) t_slots[i] = 0;
}
void Add(Slot slot, uint64_t micros) {
  if (slot >= 0 && slot < kCount) t_slots[slot] += micros;
}
void Snapshot(uint64_t out[kCount]) {
  for (int i = 0; i < kCount; ++i) out[i] = t_slots[i];
}

}  // namespace proc_profile

void T9SetPersonalWordFreqDir(const string& dir) {
  PersonalZhWordFreq::Instance().SetDir(dir);
  PersonalContextPairStore::Instance().SetDir(dir);
}

void T9NoteCommittedText(const string& text) {
  PersonalZhWordFreq::Instance().NoteCommitted(text);
  PersonalContextPairStore::Instance().MarkDirty();
}

bool T9DecrementPersonalWord(const string& text) {
  return PersonalZhWordFreq::Instance().Decrement(text);
}

bool T9ForgetPersonalWord(const string& text) {
  return PersonalZhWordFreq::Instance().Forget(text);
}

void T9SetTapSpatial(const string& encoded) {
  std::lock_guard<std::mutex> lk(g_tap_spatial_mutex);
  g_tap_spatial_encoded = encoded;
}

void T9SetNeighborMap(const string& encoded) {
  std::lock_guard<std::mutex> lk(g_tap_spatial_mutex);
  g_tap_neighbor_encoded = encoded;
}

string T9GetTapSpatial() {
  std::lock_guard<std::mutex> lk(g_tap_spatial_mutex);
  return g_tap_spatial_encoded;
}

}  // namespace rime
