#pragma once

#include <rime/common.h>

namespace rime {
class Dictionary;
class Sentence;
class PhraseSyllabifier;

// Add at most two whole-input alternatives to an exact sentence ending in one character.
// When keys_per_syllable > 0 (e.g. 2 for double pinyin), the tail syllable reading comes
// directly from dictionary decoding instead of exact full-pinyin input matching.
void OfferFullPinyinTails(Dictionary* dict, const string& input,
                         const an<PhraseSyllabifier>& syllabifier,
                         deque<an<Sentence>>* sentences,
                         int keys_per_syllable = 0);
}  // namespace rime
