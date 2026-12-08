#pragma once

#include <Arduino.h>
#include <Preferences.h>

constexpr size_t kMaxBook = 128 * 1024;
constexpr uint32_t kChecksumStart = 0x811c9dc5;

struct Book {
  char *bytes = nullptr;
  size_t size = 0;
  uint32_t checksum = 0;
  uint16_t wpm = 300;
  uint8_t red = 227;
  uint8_t green = 75;
  uint8_t blue = 95;
  uint8_t font = 3;
  uint8_t textSize = 1;
  uint8_t contextMode = 0;
};

struct ResumePoint {
  uint32_t start = 0;
  uint32_t end = 0;
  bool reversed = false;
  bool finished = false;
  uint32_t activeSeconds = 0;
};

class ReaderStore {
 public:
  bool begin();
  bool available() const { return available_; }
  bool capacity(uint32_t &total, uint32_t &free) const;
  bool load(Book &book, ResumePoint &resume);
  bool replace(const Book &book, uint32_t checksum);
  bool checkpoint(const Book &book, const ResumePoint &resume);

 private:
  struct Record {
    uint32_t magic = 0;
    uint32_t length = 0;
    uint32_t checksum = 0;
    uint32_t start = 0;
    uint32_t end = 0;
    uint16_t wpm = 0;
    uint8_t slot = 0;
    uint8_t red = 0, green = 0, blue = 0, font = 0, size = 0;
    uint8_t flags = 0;
    uint8_t activeSeconds[3]{};
  };
  static_assert(sizeof(Record) == 32, "Save record layout changed");

  bool save(const Record &record);
  static void setProfile(Record &record, const Book &book);
  Preferences preferences_;
  Record record_{};
  bool available_ = false;
};
