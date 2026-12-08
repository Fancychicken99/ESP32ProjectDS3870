#pragma once

#include <Arduino.h>
#include <Preferences.h>
#include <esp_random.h>

class ReaderXp {
 public:
  static constexpr uint16_t capacity = 500;
  static constexpr uint32_t millisecondsPerPoint = 1800;

  void begin() {
    if (!prefs_.begin("rsvp-xp")) return;
    if (prefs_.getBytesLength("batch-v1") == sizeof(state_)) {
      prefs_.getBytes("batch-v1", &state_, sizeof(state_));
    }
    if (!state_.device || !state_.sequence || state_.xp > capacity || state_.sealed > state_.xp) {
      state_ = {};
      state_.device = (uint64_t(esp_random()) << 32) | esp_random();
      if (!state_.device) state_.device = 1;
      if (!write(state_)) return;
    }
    available_ = true;
  }

  uint16_t pending() const { return state_.xp; }
  uint64_t device() const { return state_.device; }
  uint32_t sequence() const { return state_.sequence; }
  bool available() const { return available_; }

  void accrue(uint32_t elapsed) {
    if (!available_ || state_.xp == capacity) return;
    millis_ += elapsed;
    const uint16_t gained = std::min<uint64_t>(
        millis_ / millisecondsPerPoint, capacity - state_.xp);
    millis_ %= millisecondsPerPoint;
    state_.xp += gained;
    if (state_.xp == capacity) millis_ = 0;
    dirty_ |= gained > 0;
  }

  bool checkpoint() { return !available_ || !dirty_ || write(state_); }

  bool snapshot(uint16_t &xp) {
    if (!available_) return false;
    if (state_.xp && !state_.sealed) {
      State next = state_;
      next.sealed = next.xp;
      if (!write(next)) return false;
    }
    xp = state_.sealed;
    return true;
  }

  bool acknowledge(uint64_t device, uint32_t sequence) {
    if (!available_ || device != state_.device || !sequence) return false;
    if (sequence < state_.sequence) return true;
    if (sequence != state_.sequence || !state_.sealed || sequence == UINT32_MAX) return false;
    State next = state_;
    next.sequence++;
    next.xp -= next.sealed;
    next.sealed = 0;
    return write(next);
  }

 private:
  struct State {
    uint64_t device = 0;
    uint32_t sequence = 1;
    uint16_t xp = 0;
    uint16_t sealed = 0;
  };
  static_assert(sizeof(State) == 16, "XP storage format changed");

  bool write(const State &next) {
    if (prefs_.putBytes("batch-v1", &next, sizeof(next)) != sizeof(next)) return false;
    state_ = next;
    dirty_ = false;
    return true;
  }

  Preferences prefs_;
  State state_{};
  uint64_t millis_ = 0;
  bool available_ = false;
  bool dirty_ = false;
};
