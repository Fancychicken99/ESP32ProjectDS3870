#pragma once

#include <Arduino.h>
#include <Preferences.h>

struct Completion {
  uint32_t checksum = 0;
  uint32_t bytes = 0;
  uint32_t activeSeconds = 0;
};

class ReaderCompletions {
 public:
  static constexpr size_t capacity = 8;

  void begin() {
    if (!prefs_.begin("rsvp-finished")) return;
    if (prefs_.getBytesLength("queue-v1") == sizeof(queue_)) {
      if (prefs_.getBytes("queue-v1", &queue_, sizeof(queue_)) != sizeof(queue_)
          || queue_.count > capacity) return;
    }
    available_ = true;
  }

  bool available() const { return available_; }

  Completion first() const {
    return queue_.count ? queue_.items[0] : Completion{};
  }

  bool enqueue(const Completion &completion) {
    if (!available_) return false;
    for (size_t i = 0; i < queue_.count; ++i) {
      if (same(queue_.items[i], completion)) return true;
    }
    if (same(queue_.acknowledged, completion)) return true;
    if (queue_.count == capacity) return false;
    Queue next = queue_;
    next.items[next.count++] = completion;
    return save(next);
  }

  bool acknowledge(uint32_t checksum, uint32_t bytes) {
    if (!available_ || !bytes) return false;
    const Completion requested{checksum, bytes};
    if (!queue_.count || !same(queue_.items[0], requested)) {
      return same(queue_.acknowledged, requested);
    }
    Queue next = queue_;
    next.acknowledged = next.items[0];
    for (size_t i = 1; i < next.count; ++i) next.items[i - 1] = next.items[i];
    next.items[--next.count] = {};
    return save(next);
  }

 private:
  struct Queue {
    Completion items[capacity]{};
    Completion acknowledged{};
    uint32_t count = 0;
  };
  static_assert(sizeof(Queue) == 112, "Completion storage format changed");

  static bool same(const Completion &a, const Completion &b) {
    return a.bytes && a.bytes == b.bytes && a.checksum == b.checksum;
  }

  bool save(const Queue &next) {
    if (prefs_.putBytes("queue-v1", &next, sizeof(next)) != sizeof(next)) return false;
    queue_ = next;
    return true;
  }

  Preferences prefs_;
  Queue queue_{};
  bool available_ = false;
};
