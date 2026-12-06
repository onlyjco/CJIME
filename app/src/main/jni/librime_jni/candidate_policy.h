#pragma once
#include <string>
#include <vector>

namespace rime { class Context; }

namespace cyime {
bool RefineOmission(rime::Context* context);
// Called under the engine lock, before any schema/session is created.
void InitializeCandidatePolicy(const std::string& user_dir);
bool HideCandidate(const std::string& text);
bool RestoreCandidate(const std::string& text);
// Texts hidden by the former long-press "delete"; kept only so they can be restored.
std::vector<std::string> HiddenCandidates();
// Built-in 2+ Han-char Chinese words demoted via long-press "forget": moved behind first 4 candidates,
// automatically restored when picked again.
bool DemoteZhCandidate(const std::string& text);
bool UndemoteZhCandidate(const std::string& text);
bool IsZhCandidateDemoted(const std::string& text);
}
