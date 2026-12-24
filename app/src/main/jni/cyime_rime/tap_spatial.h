// 26-key real-time tap spatial resolver and scoring helper (Phase 1, stateless, in-memory only).
//
// Design invariants:
// 1. Resolves physical single-key neighbor substitutions directly against the active schema's Prism
//    (both full pinyin and double pinyin), never diffing raw input against decoded dictionary pinyin.
// 2. Requires a strictly unique (abs_pos, typed_key, target_key) kNormalSpelling non-correction hit.
//    Ambiguous or non-substitution edits return std::nullopt and fall back to baseline ranking.
// 3. Zero persistence, zero logging of raw coordinates, zero mutation of Rime's SyllableGraph.
#ifndef CYIME_TAP_SPATIAL_H_
#define CYIME_TAP_SPATIAL_H_

#include <algorithm>
#include <cctype>
#include <cstddef>
#include <map>
#include <optional>
#include <set>
#include <sstream>
#include <string>
#include <vector>

#include <rime/algo/spelling.h>
#include <rime/dict/prism.h>
#include <rime/dict/vocabulary.h>
#include <rime/gear/translator_commons.h>

namespace rime {
namespace tap_spatial {

struct PhysicalEdit {
  size_t abs_pos = 0;
  char typed = 0;
  char target = 0;
};

using NeighborMap = std::map<char, std::set<char>>;

// Parses `cyime_neighbors` ("a:qwsz;b:vghn;..." or "~;a:qwsz;..." when unreadableOnly is set).
inline NeighborMap ParseNeighborMap(const std::string& encoded) {
  NeighborMap result;
  if (encoded.empty()) return result;
  size_t start = 0;
  if (encoded.size() >= 2 && encoded[0] == '~' && encoded[1] == ';') {
    start = 2;
  }
  while (start < encoded.size()) {
    size_t sep = encoded.find(';', start);
    if (sep == std::string::npos) sep = encoded.size();
    if (sep - start >= 3 && encoded[start + 1] == ':') {
      const char key = static_cast<char>(std::tolower(static_cast<unsigned char>(encoded[start])));
      if (key >= 'a' && key <= 'z') {
        auto& bucket = result[key];
        for (size_t i = start + 2; i < sep && bucket.size() < 6; ++i) {
          const char nb = static_cast<char>(std::tolower(static_cast<unsigned char>(encoded[i])));
          if (nb >= 'a' && nb <= 'z' && nb != key) {
            bucket.insert(nb);
          }
        }
      }
    }
    start = sep + 1;
  }
  return result;
}

// Reuses the last parsed NeighborMap on the calling thread (zero copy/parse while unchanged).
inline const NeighborMap& ParseNeighborMapCached(const std::string& encoded) {
  thread_local bool initialized = false;
  thread_local std::string last_encoded;
  thread_local NeighborMap last_parsed;
  if (!initialized || last_encoded != encoded) {
    last_encoded = encoded;
    last_parsed = ParseNeighborMap(encoded);
    initialized = true;
  }
  return last_parsed;
}

struct TapSpatialTable {
  std::string raw_input;
  // abs_pos -> (neighbor_char -> cost in [0.00, 1.00])
  std::map<size_t, std::map<char, double>> slots;

  bool empty() const { return raw_input.empty() || slots.empty(); }

  bool MatchesFullInput(const std::string& full_input) const {
    return !empty() && raw_input == full_input;
  }

  bool MatchesSegment(size_t seg_start, const std::string& seg_input) const {
    return !empty() && !seg_input.empty() &&
           seg_start + seg_input.size() <= raw_input.size() &&
           raw_input.compare(seg_start, seg_input.size(), seg_input) == 0;
  }

  std::optional<double> LookupCost(size_t abs_pos, char typed, char target) const {
    if (abs_pos >= raw_input.size()) return std::nullopt;
    const char actual = static_cast<char>(std::tolower(static_cast<unsigned char>(raw_input[abs_pos])));
    if (actual != typed) return std::nullopt;
    const auto slot_it = slots.find(abs_pos);
    if (slot_it == slots.end()) return std::nullopt;
    const auto edge_it = slot_it->second.find(target);
    if (edge_it == slot_it->second.end()) return std::nullopt;
    return edge_it->second;
  }

  // Parses "v1|<rawInput>|<pos>:<k>=<q>,...;...". Malformed input yields an empty table.
  static TapSpatialTable Parse(const std::string& encoded) {
    TapSpatialTable table;
    if (encoded.size() < 6) return table;
    const size_t p1 = encoded.find('|');
    if (p1 == std::string::npos || encoded.compare(0, p1, "v1") != 0) return table;
    const size_t p2 = encoded.find('|', p1 + 1);
    if (p2 == std::string::npos || p2 <= p1 + 1) return table;
    std::string raw = encoded.substr(p1 + 1, p2 - p1 - 1);
    const size_t n = raw.size();
    if (n == 0 || n > 64) return table;

    size_t pos = p2 + 1;
    while (pos < encoded.size()) {
      size_t semi = encoded.find(';', pos);
      if (semi == std::string::npos) semi = encoded.size();
      const size_t colon = encoded.find(':', pos);
      if (colon != std::string::npos && colon < semi && colon > pos) {
        size_t idx = 0;
        bool idx_ok = true;
        for (size_t i = pos; i < colon; ++i) {
          const char ch = encoded[i];
          if (ch < '0' || ch > '9') { idx_ok = false; break; }
          idx = idx * 10 + static_cast<size_t>(ch - '0');
          if (idx >= n) { idx_ok = false; break; }
        }
        if (idx_ok) {
          std::map<char, double> edges;
          size_t epos = colon + 1;
          while (epos < semi) {
            size_t comma = encoded.find(',', epos);
            if (comma == std::string::npos || comma > semi) comma = semi;
            if (comma - epos >= 3 && encoded[epos + 1] == '=') {
              const char nb = static_cast<char>(std::tolower(static_cast<unsigned char>(encoded[epos])));
              if (nb >= 'a' && nb <= 'z') {
                int q = 0;
                bool q_ok = true;
                for (size_t i = epos + 2; i < comma; ++i) {
                  const char ch = encoded[i];
                  if (ch < '0' || ch > '9') { q_ok = false; break; }
                  q = q * 10 + (ch - '0');
                  if (q > 100) { q_ok = false; break; }
                }
                if (q_ok) {
                  edges[nb] = static_cast<double>(q) / 100.0;
                }
              }
            }
            epos = comma + 1;
          }
          if (!edges.empty()) {
            table.slots[idx] = std::move(edges);
          }
        }
      }
      pos = semi + 1;
    }
    if (!table.slots.empty()) {
      table.raw_input = std::move(raw);
    }
    return table;
  }

  // Reuses the last parsed TapSpatialTable on the calling thread (zero copy/parse while unchanged).
  static const TapSpatialTable& ParseCached(const std::string& encoded) {
    thread_local bool initialized = false;
    thread_local std::string last_encoded;
    thread_local TapSpatialTable last_parsed;
    if (!initialized || last_encoded != encoded) {
      last_encoded = encoded;
      last_parsed = Parse(encoded);
      initialized = true;
    }
    return last_parsed;
  }
};

// Resolves a single-syllable, single-key physical neighbor substitution for `phrase` against `full_input`
// and the active schema's `prism`. Returns std::nullopt unless the edit is uniquely identified.
inline std::optional<PhysicalEdit> ResolveUniqueSingleKeySubstitution(
    Phrase& phrase,
    const std::string& full_input,
    const std::string& delimiters,
    Prism* prism,
    const NeighborMap& neighbors) {
  if (!prism || full_input.empty() || neighbors.empty()) return std::nullopt;
  const std::string marks = phrase.correction_marks();
  if (marks.empty() || marks.find('=') == std::string::npos) return std::nullopt;
  const Code code = phrase.matching_code();
  if (code.empty()) return std::nullopt;

  const size_t phrase_start = phrase.start();
  const size_t phrase_end = phrase.end();
  if (phrase_start >= phrase_end || phrase_end > full_input.size()) return std::nullopt;

  auto is_delim = [&](char c) {
    return c == '\'' || c == ' ' || delimiters.find(c) != std::string::npos;
  };

  size_t cursor = phrase_start;
  size_t token_idx = 0;
  int corr_count = 0;
  size_t corr_abs_start = 0;
  std::string corr_typed;
  size_t corr_code_idx = 0;

  std::istringstream iss(marks);
  for (std::string token; iss >> token; ++token_idx) {
    while (cursor < phrase_end && is_delim(full_input[cursor])) ++cursor;
    const size_t eq = token.find('=');
    const std::string typed = (eq == std::string::npos) ? token : token.substr(0, eq);
    if (typed.empty() || cursor + typed.size() > phrase_end ||
        full_input.compare(cursor, typed.size(), typed) != 0) {
      return std::nullopt;
    }
    if (eq != std::string::npos) {
      ++corr_count;
      if (corr_count > 1) return std::nullopt;
      corr_abs_start = cursor;
      corr_typed = typed;
      corr_code_idx = token_idx;
    }
    cursor += typed.size();
    while (cursor < phrase_end && is_delim(full_input[cursor])) ++cursor;
  }

  if (corr_count != 1 || token_idx != code.size() || corr_code_idx >= code.size() || cursor != phrase_end) {
    return std::nullopt;
  }

  const SyllableId target_id = code[corr_code_idx];
  int hits = 0;
  PhysicalEdit found;
  for (size_t i = 0; i < corr_typed.size(); ++i) {
    const char orig = static_cast<char>(std::tolower(static_cast<unsigned char>(corr_typed[i])));
    const auto nb_it = neighbors.find(orig);
    if (nb_it == neighbors.end()) continue;
    for (char nb : nb_it->second) {
      if (nb == orig) continue;
      std::string trial = corr_typed;
      trial[i] = nb;
      int spelling_id = 0;
      if (!prism->GetValue(trial, &spelling_id)) continue;
      auto accessor = prism->QuerySpelling(spelling_id);
      bool matched = false;
      while (!accessor.exhausted()) {
        const auto props = accessor.properties();
        if (accessor.syllable_id() == target_id && props.type == kNormalSpelling && !props.is_correction) {
          matched = true;
          break;
        }
        accessor.Next();
      }
      if (matched) {
        ++hits;
        if (hits > 1) return std::nullopt;
        found = PhysicalEdit{corr_abs_start + i, orig, nb};
      }
    }
  }
  if (hits != 1) return std::nullopt;
  return found;
}

inline std::optional<double> ResolveSpatialCost(
    Phrase& phrase,
    const TapSpatialTable& table,
    const std::string& delimiters,
    Prism* prism,
    const NeighborMap& neighbors) {
  if (table.empty()) return std::nullopt;
  const auto edit = ResolveUniqueSingleKeySubstitution(phrase, table.raw_input, delimiters, prism, neighbors);
  if (!edit) return std::nullopt;
  return table.LookupCost(edit->abs_pos, edit->typed, edit->target);
}

// Re-orders a list of already-eligible single-edit corrected candidates using spatial cost
// S' = base_score - cost, strictly enforcing fairness against missing samples:
// - Only the contiguous highest-scoring prefix where EVERY candidate has a valid spatial cost participates.
// - If fewer than 2 candidates are in that prefix (or any top contender lacks a sample), returns false (no-op).
// - Candidates outside the prefix keep their relative order strictly below the prefix.
template <typename Item, typename ScoreGetter, typename CostGetter>
inline bool ApplyFairSpatialRerank(
    std::vector<Item>& items,
    ScoreGetter get_base_score,
    CostGetter get_cost) {
  if (items.size() < 2) return false;
  std::stable_sort(items.begin(), items.end(), [&](const Item& a, const Item& b) {
    return get_base_score(a) > get_base_score(b);
  });
  size_t valid_prefix = 0;
  std::vector<double> costs;
  costs.reserve(items.size());
  for (size_t i = 0; i < items.size(); ++i) {
    const auto c = get_cost(items[i]);
    if (!c.has_value()) break;
    costs.push_back(*c);
    ++valid_prefix;
  }
  if (valid_prefix < 2) return false;
  // Require at least slight cost variation across the valid prefix so uniform ties are untouched.
  double min_c = costs[0], max_c = costs[0];
  for (size_t i = 1; i < valid_prefix; ++i) {
    min_c = std::min(min_c, costs[i]);
    max_c = std::max(max_c, costs[i]);
  }
  if (max_c - min_c < 1e-6) return false;

  std::vector<std::pair<double, size_t>> order;
  order.reserve(valid_prefix);
  for (size_t i = 0; i < valid_prefix; ++i) {
    order.emplace_back(get_base_score(items[i]) - costs[i], i);
  }
  std::stable_sort(order.begin(), order.end(), [](const auto& a, const auto& b) {
    return a.first > b.first;
  });
  std::vector<Item> reordered;
  reordered.reserve(items.size());
  for (const auto& entry : order) reordered.push_back(items[entry.second]);
  for (size_t i = valid_prefix; i < items.size(); ++i) reordered.push_back(items[i]);
  items.swap(reordered);
  return true;
}

}  // namespace tap_spatial
}  // namespace rime

#endif  // CYIME_TAP_SPATIAL_H_
