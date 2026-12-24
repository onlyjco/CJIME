// The learned-phrase priority rule (learned_spelling.h) and that the Rime patch uses it.
#include <gtest/gtest.h>
#include <fstream>
#include <sstream>
#include <string>
#include "learned_spelling.h"

using cyime::LearnedPhraseYields;
using cyime::SpeltInFull;

// 9474 on nine keys: 意思 yi si spells all four keys; 一说 yi sh(uo) credits only yi.
TEST(LearnedSpelling, AbbreviatedLearnedYieldsToFullWord) {
  EXPECT_TRUE(LearnedPhraseYields(false, 2.0, false, 4.0, 4));   // learned 一说 vs 意思
}

TEST(LearnedSpelling, FullySpeltLearnedKeepsPriority) {
  EXPECT_FALSE(LearnedPhraseYields(false, 4.0, false, 4.0, 4));  // learned 疑似 vs 一起: learning decides
}

TEST(LearnedSpelling, CompletionLearnedYields) {
  EXPECT_TRUE(LearnedPhraseYields(true, 4.0, false, 4.0, 4));
}

// Nothing typed in full to give way to (26 keys yish: 一说 vs 一身, both abbreviated): learning decides as before.
TEST(LearnedSpelling, NoFullWordNoChange) {
  EXPECT_FALSE(LearnedPhraseYields(false, 2.0, false, 2.0, 4));
  EXPECT_FALSE(LearnedPhraseYields(false, 2.0, true, 4.0, 4));
}

TEST(LearnedSpelling, SpeltInFull) {
  EXPECT_TRUE(SpeltInFull(false, 4.0, 4));
  EXPECT_FALSE(SpeltInFull(false, 3.0, 4));
  EXPECT_FALSE(SpeltInFull(true, 4.0, 4));
}

TEST(LearnedSpelling, PureInitialsLearnedWordGate) {
  using cyime::IsPureInitialsLearnedWord;
  // Qualifying 3-char and 4-char pure-initials learned words (picked >= 2 times, evidence >= 1.0,
  // including 2 fresh picks after tick_+1 decay to 1.9995).
  EXPECT_TRUE(IsPureInitialsLearnedWord(false, 3, 0.0, 3, 1.9995, 2));
  EXPECT_TRUE(IsPureInitialsLearnedWord(false, 4, 0.0, 4, 1.0, 2));
  EXPECT_TRUE(IsPureInitialsLearnedWord(false, 4, 0.0, 4, 3.5, 4));
  // Rejected: < 3 chars, single pick, decayed below 1.0, partial abbreviation (yi+sh), predictive, mismatched length.
  EXPECT_FALSE(IsPureInitialsLearnedWord(false, 2, 0.0, 2, 5.0, 5));
  EXPECT_FALSE(IsPureInitialsLearnedWord(false, 4, 0.0, 4, 1.0, 1));
  EXPECT_FALSE(IsPureInitialsLearnedWord(false, 4, 0.0, 4, 0.99, 2));
  EXPECT_FALSE(IsPureInitialsLearnedWord(false, 2, 2.0, 4, 5.0, 5));
  EXPECT_FALSE(IsPureInitialsLearnedWord(false, 4, 1.0, 4, 5.0, 5));
  EXPECT_FALSE(IsPureInitialsLearnedWord(true, 4, 0.0, 4, 5.0, 5));
  EXPECT_FALSE(IsPureInitialsLearnedWord(false, 3, 0.0, 4, 5.0, 5));
}

#ifdef CYIME_RIME_PATCH
// The rule is only worth its test while the user-phrase priority in Rime calls it, in both copies of the patch.
TEST(LearnedSpelling, RimePatchUsesTheRule) {
  for (const char* path : {CYIME_RIME_PATCH, CYIME_RIME_PATCH_TWIN}) {
    std::ifstream in(path);
    ASSERT_TRUE(in.good()) << path;
    std::stringstream text;
    text << in.rdbuf();
    const std::string patch = text.str();
    const auto tie = patch.find("bool user_is_correction = syllabifier_->IsCorrection(");
    ASSERT_NE(tie, std::string::npos) << path;
    const auto use = patch.find("cyime::LearnedPhraseYields(", tie);
    EXPECT_NE(use, std::string::npos) << path << ": ScriptTranslation::PrepareCandidate no longer applies LearnedPhraseYields";
    EXPECT_LT(use, patch.find("kNumExactMatchOnTop", tie)) << path;
    const auto pure = patch.find("cyime::IsPureInitialsLearnedWord(", tie);
    EXPECT_NE(pure, std::string::npos) << path;
    EXPECT_LT(pure, use) << path;
  }
}
#endif
