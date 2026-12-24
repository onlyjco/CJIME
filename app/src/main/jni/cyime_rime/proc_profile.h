// Lightweight, opt-in per-key breakdown timers for native processKeyAndGetResult.
// OFF by default (only enabled when log.tag.CyIMELatency is DEBUG).
// State lives in t9_sentence_rescore.cc so all translation units share one instance.
#ifndef CYIME_PROC_PROFILE_H_
#define CYIME_PROC_PROFILE_H_

#include <chrono>
#include <cstdint>

namespace rime {
namespace proc_profile {

enum Slot : int {
  kBuildGraph = 0,
  kEvalPos0 = 1,
  kPrepGraph = 2,
  kPoet = 3,
  kRescore = 4,
  kPolicy = 5,
  kReadState = 6,
  kLearned = 7,
  kCount = 8,
};

bool Enabled();
void SetEnabled(bool enabled);
void Reset();
void Add(Slot slot, uint64_t micros);
void Snapshot(uint64_t out[kCount]);

class ScopedTimer {
 public:
  explicit ScopedTimer(Slot slot) : slot_(slot), active_(Enabled()) {
    if (active_) start_ = std::chrono::steady_clock::now();
  }
  ~ScopedTimer() {
    if (!active_) return;
    const auto elapsed = std::chrono::duration_cast<std::chrono::microseconds>(
        std::chrono::steady_clock::now() - start_);
    if (elapsed.count() > 0) Add(slot_, static_cast<uint64_t>(elapsed.count()));
  }
  ScopedTimer(const ScopedTimer&) = delete;
  ScopedTimer& operator=(const ScopedTimer&) = delete;

 private:
  Slot slot_;
  bool active_;
  std::chrono::steady_clock::time_point start_;
};

}  // namespace proc_profile
}  // namespace rime

#endif  // CYIME_PROC_PROFILE_H_
