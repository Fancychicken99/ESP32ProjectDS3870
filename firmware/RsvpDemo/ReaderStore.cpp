#include "ReaderStore.h"

#include <FFat.h>
#include <esp_heap_caps.h>
#include <esp_partition.h>

namespace {
constexpr uint32_t kRecordMagic = 0x52535631;
constexpr char kKey[] = "book-v1";
constexpr char kPartition[] = "ffat";
constexpr char kSlots[][16] = {"/rsvp-book-a", "/rsvp-book-b"};

bool partitionIsErased() {
  const auto *partition = esp_partition_find_first(
      ESP_PARTITION_TYPE_DATA, ESP_PARTITION_SUBTYPE_DATA_FAT, kPartition);
  if (!partition) return false;
  // Check before mounting. The wear-leveling driver may initialize metadata.
  uint8_t bytes[512];
  const size_t partitionSize = partition->size;
  for (size_t offset = 0; offset < partitionSize; offset += sizeof(bytes)) {
    const size_t count = min(sizeof(bytes), partitionSize - offset);
    if (esp_partition_read(partition, offset, bytes, count) != ESP_OK) return false;
    for (size_t i = 0; i < count; ++i) {
      if (bytes[i] != 0xff) return false;
    }
  }
  return true;
}

bool verifiedRead(File &file, size_t length, uint32_t expected, char *destination = nullptr) {
  if (!file || file.size() != length) return false;
  uint8_t bytes[512];
  uint32_t checksum = kChecksumStart;
  for (size_t offset = 0; offset < length; ) {
    const size_t count = min(sizeof(bytes), length - offset);
    if (file.read(bytes, count) != count) return false;
    for (size_t i = 0; i < count; ++i) {
      checksum = (checksum ^ bytes[i]) * 0x01000193;
    }
    if (destination) memcpy(destination + offset, bytes, count);
    offset += count;
  }
  return checksum == expected;
}
}

bool ReaderStore::begin() {
  if (!preferences_.begin("rsvp-reader")) return false;
  available_ = FFat.begin(partitionIsErased(), "/reader", 4, kPartition);
  if (!available_) {
    preferences_.end();
    return false;
  }
  if (preferences_.getBytesLength(kKey) == sizeof(record_)) {
    preferences_.getBytes(kKey, &record_, sizeof(record_));
  }
  if (record_.magic != kRecordMagic || record_.slot > 1
      || record_.length == 0 || record_.length > kMaxBook) {
    record_ = {};
  }
  Serial.printf("Reader storage: %u free of %u bytes\n",
                static_cast<unsigned>(FFat.freeBytes()),
                static_cast<unsigned>(FFat.totalBytes()));
  return true;
}

bool ReaderStore::load(Book &book, ResumePoint &resume) {
  if (!available_ || record_.magic != kRecordMagic) return false;
  auto *bytes = static_cast<char *>(heap_caps_malloc(record_.length,
                                                   MALLOC_CAP_SPIRAM | MALLOC_CAP_8BIT));
  if (!bytes) return false;
  File file = FFat.open(kSlots[record_.slot], FILE_READ);
  if (!verifiedRead(file, record_.length, record_.checksum, bytes)) {
    free(bytes);
    Serial.println("Saved book could not be verified.");
    return false;
  }
  book.bytes = bytes;
  book.size = record_.length;
  book.checksum = record_.checksum;
  book.wpm = constrain(record_.wpm, 100, 700);
  book.red = record_.red;
  book.green = record_.green;
  book.blue = record_.blue;
  if (record_.font < 5) book.font = record_.font;
  if (record_.size < 3) book.textSize = record_.size;
  const uint8_t contextMode = (record_.flags >> 2) & 7;
  if (contextMode < 5) book.contextMode = contextMode;
  resume.reversed = bool(record_.flags & 1);
  resume.activeSeconds = uint32_t(record_.activeSeconds[0])
      | (uint32_t(record_.activeSeconds[1]) << 8) | (uint32_t(record_.activeSeconds[2]) << 16);
  if (record_.start < record_.end && record_.end <= record_.length) {
    resume.start = record_.start;
    resume.end = record_.end;
    resume.finished = bool(record_.flags & 2);
  }
  return true;
}

bool ReaderStore::capacity(uint32_t &total, uint32_t &free) const {
  if (!available_) return false;
  total = FFat.totalBytes();
  free = FFat.freeBytes();
  return total > 0 && free <= total;
}

bool ReaderStore::replace(const Book &book, uint32_t checksum) {
  Record next{};
  next.magic = kRecordMagic;
  next.length = book.size;
  next.checksum = checksum;
  next.slot = record_.magic == kRecordMagic ? 1 - record_.slot : 0;
  setProfile(next, book);

  // Keep the previous slot selected until the new file verifies.
  const char *path = kSlots[next.slot];
  File file = FFat.open(path, FILE_WRITE);
  if (!file || file.write(reinterpret_cast<const uint8_t *>(book.bytes), book.size) != book.size) {
    return false;
  }
  file.flush();
  file.close();
  file = FFat.open(path, FILE_READ);
  if (!verifiedRead(file, book.size, checksum) || !save(next)) return false;
  file.close();
  FFat.remove(kSlots[1 - next.slot]);
  return true;
}

bool ReaderStore::checkpoint(const Book &book, const ResumePoint &resume) {
  Record next = record_;
  next.start = resume.start;
  next.end = resume.end;
  next.flags = (resume.reversed ? 1 : 0) | (resume.finished ? 2 : 0);
  for (int i = 0; i < 3; ++i) next.activeSeconds[i] = resume.activeSeconds >> (i * 8);
  setProfile(next, book);
  return memcmp(&record_, &next, sizeof(next)) == 0 || save(next);
}

bool ReaderStore::save(const Record &record) {
  if (preferences_.putBytes(kKey, &record, sizeof(record)) != sizeof(record)) return false;
  record_ = record;
  return true;
}

void ReaderStore::setProfile(Record &record, const Book &book) {
  record.flags = (record.flags & 3) | (book.contextMode << 2);
  record.wpm = book.wpm;
  record.font = book.font;
  record.size = book.textSize;
  record.red = book.red;
  record.green = book.green;
  record.blue = book.blue;
}
