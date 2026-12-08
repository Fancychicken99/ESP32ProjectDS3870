#pragma once

#include <Arduino.h>
#include <algorithm>
#include <ctype.h>
#include <vector>

// A small, RAM-only index rebuilt from the verified book after upload or boot.
class ReaderLocation {
 public:
  void build(const char *text, size_t length) {
    text_ = text;
    length_ = length;
    pages_.clear();
    chapters_.clear();
    words_ = 0;
    size_t words = 0;
    bool inWord = false;
    bool lineStart = true;
    for (size_t i = 0; i < length; ++i) {
      const unsigned char c = text[i];
      const bool space = isspace(c);
      if (!space && !inWord) {
        if (words++ % 250 == 0) pages_.push_back(i);
        if (lineStart && chapters_.size() < 128 && heading(i)) chapters_.push_back(i);
      }
      if (c == '\n' || c == '\r') lineStart = true;
      else if (!space) lineStart = false;
      inWord = !space;
    }
    words_ = words;
  }

  unsigned page(size_t offset) const {
    return std::max<size_t>(1, std::upper_bound(pages_.begin(), pages_.end(), offset) - pages_.begin());
  }
  unsigned pages() const { return std::max<size_t>(1, pages_.size()); }
  unsigned remaining(size_t offset) const {
    if (pages_.empty() || offset >= length_) return 0;
    const size_t pageIndex = page(offset) - 1;
    size_t completed = pageIndex * 250;
    bool inWord = false;
    for (size_t i = pages_[pageIndex]; i < offset; ++i) {
      const bool space = isspace(static_cast<unsigned char>(text_[i]));
      if (space && inWord) ++completed;
      inWord = !space;
    }
    return words_ > completed ? words_ - completed : 0;
  }
  bool chapterStart(size_t offset) const {
    return std::binary_search(chapters_.begin(), chapters_.end(), offset);
  }
  void chapterTitle(size_t offset, char *title, size_t capacity) const {
    auto end = std::upper_bound(chapters_.begin(), chapters_.end(), offset);
    if (end == chapters_.begin()) {
      snprintf(title, capacity, "Your saved place");
      return;
    }
    size_t start = *--end;
    size_t count = 0;
    while (start + count < length_ && count + 1 < capacity) {
      char c = text_[start + count];
      if (c == '\r' || c == '\n') break;
      title[count++] = c;
    }
    title[count] = 0;
  }

 private:
  bool heading(size_t offset) const {
    constexpr char prefix[] = "chapter";
    if (offset + sizeof(prefix) >= length_) return false;
    for (size_t i = 0; i < sizeof(prefix) - 1; ++i) {
      if (tolower(static_cast<unsigned char>(text_[offset + i])) != prefix[i]) return false;
    }
    return text_[offset + 7] == ' ' || text_[offset + 7] == '\t';
  }
  const char *text_ = nullptr;
  size_t length_ = 0;
  size_t words_ = 0;
  std::vector<size_t> pages_;
  std::vector<size_t> chapters_;
};
