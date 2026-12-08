#include <Arduino.h>
#include <BLEDevice.h>
#include <BLEServer.h>
#include <esp_heap_caps.h>
#include <atomic>

#include "ReaderDisplay.h"
#include "ReaderCompletions.h"
#include "ReaderStore.h"
#include "ReaderXp.h"
#include "ReaderLocation.h"

constexpr char kName[] = "DS3870 Reader";
constexpr char kService[] = "ac4a9f3c-6c4a-4f33-aaae-b650f17d63a0";
constexpr char kUpload[] = "ac4a9f3c-6c4a-4f33-aaae-b650f17d63a1";
constexpr char kControl[] = "ac4a9f3c-6c4a-4f33-aaae-b650f17d63a2";
constexpr char kStorage[] = "ac4a9f3c-6c4a-4f33-aaae-b650f17d63a3";
constexpr char kXpBatch[] = "ac4a9f3c-6c4a-4f33-aaae-b650f17d63a4";
constexpr char kXpAck[] = "ac4a9f3c-6c4a-4f33-aaae-b650f17d63a5";
constexpr char kCompletion[] = "ac4a9f3c-6c4a-4f33-aaae-b650f17d63a6";
constexpr char kCompletionAck[] = "ac4a9f3c-6c4a-4f33-aaae-b650f17d63a7";
constexpr char kReaderStatus[] = "ac4a9f3c-6c4a-4f33-aaae-b650f17d63a8";
constexpr uint8_t kReady = 3;
constexpr uint8_t kRejected = 4;
constexpr uint32_t kCheckpointInterval = 15000;

Book incoming, pending, reading;
ReaderStore store;
ReaderXp xp;
ReaderLocation location;
bool locationNotice = false;
uint32_t locationNoticeUntil = 0;
size_t announcedChapter = SIZE_MAX;
Preferences uiSettings;
uint8_t countdownSeconds = 3, chapterSeconds = 1;
uint8_t statusSnapshot[28] = {1};
bool countdownNotice = false;
uint32_t countdownUntil = 0;
uint8_t shownCountdown = 255;
ReaderCompletions completions;
uint16_t shownXp = UINT16_MAX;
uint32_t lastXpTick = 0;
uint32_t lastXpCheckpoint = 0;
uint64_t activeMillis = 0;
SemaphoreHandle_t bookMutex;
QueueHandle_t commands;
bool bookAvailable = false;  // Guarded by bookMutex and remains true until reset.
size_t received = 0;
uint32_t expectedChecksum = 0, checksum = kChecksumStart;
size_t cursor = 0, shownStart = 0, shownEnd = 0;
uint32_t nextWordAt = 0;
uint32_t lastCheckpointAt = 0;
bool playing = false;
// 0 is idle, 1..101 represent received 0..100%, 102 is verification.
std::atomic<uint32_t> uploadScreen{0};
bool reversed = false;
bool finished = false;

uint32_t readUint32(const uint8_t *bytes) {
  return uint32_t(bytes[0]) | (uint32_t(bytes[1]) << 8) |
         (uint32_t(bytes[2]) << 16) | (uint32_t(bytes[3]) << 24);
}

void writeUint32(uint8_t *bytes, uint32_t value) {
  for (int i = 0; i < 4; ++i) {
    bytes[i] = static_cast<uint8_t>(value >> (8 * i));
  }
}

void clearIncoming() {
  free(incoming.bytes);
  incoming = {};
  received = 0;
}

bool separator(char c) {
  return c == ' ' || c == '\t' || c == '\r' || c == '\n' || c == '\f';
}

size_t previousWordStart(size_t before) {
  while (before > 0 && separator(reading.bytes[before - 1])) --before;
  if (before == 0) return reading.size;
  while (before > 0 && !separator(reading.bytes[before - 1])) --before;
  return before;
}

class UploadCallbacks : public BLECharacteristicCallbacks {
  void onWrite(BLECharacteristic *characteristic) override {
    const String value = characteristic->getValue();
    const auto *packet = reinterpret_cast<const uint8_t *>(value.c_str());
    const size_t count = value.length();
    uint8_t result = kRejected;

    if (count == 1 && packet[0] == 4) {
      clearIncoming();
      uploadScreen.store(0);
      result = 5;
    } else if ((count == 14 || ((count == 16 || count == 17) && packet[14] < 5 &&
         packet[15] < 3 && (count == 16 || packet[16] < 5))) && packet[0] == 1) {
      clearIncoming();
      const size_t size = readUint32(packet + 1);
      const uint16_t pace = uint16_t(packet[9]) | (uint16_t(packet[10]) << 8);
      if (size > 0 && size <= kMaxBook && pace >= 100 && pace <= 700) {
        incoming.bytes = static_cast<char *>(heap_caps_malloc(size, MALLOC_CAP_SPIRAM | MALLOC_CAP_8BIT));
        if (incoming.bytes) {
          incoming.size = size;
          incoming.wpm = pace;
          incoming.red = packet[11];
          incoming.green = packet[12];
          incoming.blue = packet[13];
          if (count >= 16) {
            incoming.font = packet[14];
            incoming.textSize = packet[15];
            incoming.contextMode = count == 17 ? packet[16] : 0;
          }
          expectedChecksum = readUint32(packet + 5);
          checksum = kChecksumStart;
          result = 1;
          uploadScreen.store(1);
        }
      }
    } else if (count >= 2 && count <= 20 && packet[0] == 2 &&
               incoming.bytes && count - 1 <= incoming.size - received) {
      memcpy(incoming.bytes + received, packet + 1, count - 1);
      received += count - 1;
      for (size_t i = 1; i < count; ++i) {
        checksum = (checksum ^ packet[i]) * 0x01000193;
      }
      result = 2;
      uploadScreen.store(1 + received * 100 / incoming.size);
    } else if (count == 1 && packet[0] == 3 && incoming.bytes &&
               received == incoming.size && checksum == expectedChecksum) {
      bool hasText = false;
      for (size_t i = 0; i < incoming.size; ++i) {
        const auto ch = static_cast<uint8_t>(incoming.bytes[i]);
        if (ch >= 33 && ch <= 126) {
          hasText = true;
          break;
        }
      }
      if (hasText) {
        uploadScreen.store(102);
        incoming.checksum = checksum;
        xSemaphoreTake(bookMutex, portMAX_DELAY);
        if (!store.available() || store.replace(incoming, checksum)) {
          free(pending.bytes);
          xQueueReset(commands);
          pending = incoming;
          bookAvailable = true;
          incoming = {};
          result = kReady;
          uploadScreen.store(0);
        } else {
          Serial.println("Could not save uploaded book. Keeping the current book.");
        }
        xSemaphoreGive(bookMutex);
      }
    }

    if (result == kRejected) {
      clearIncoming();
      uploadScreen.store(0);
    }
    characteristic->setValue(&result, 1);
  }
};

enum class Action : uint8_t {
  Play = 1, Pause = 2, Profile = 4, Reverse = 5, StepBack = 6, StepForward = 7,
  Seek = 8, Timing = 9
};

struct Command {
  Action action;
  uint16_t wpm = 0;
  uint8_t font = 0, textSize = 0, red = 0, green = 0, blue = 0;
  uint8_t contextMode = 0;
  uint32_t bookChecksum = 0, bookSize = 0, position = 0;
};

void applyCommand(const Command &command, uint32_t now);

class ControlCallbacks : public BLECharacteristicCallbacks {
  void onWrite(BLECharacteristic *characteristic) override {
    const String value = characteristic->getValue();
    const auto *packet = reinterpret_cast<const uint8_t *>(value.c_str());
    uint8_t status = kRejected;
    if (value.length() == 0) {
      characteristic->setValue(&status, 1);
      return;
    }

    Command command{static_cast<Action>(packet[0])};
    bool valid = value.length() == 1 &&
                 ((packet[0] == 1 || packet[0] == 2) || command.action == Action::Reverse ||
                  command.action == Action::StepBack || command.action == Action::StepForward);
    if (command.action == Action::Seek && value.length() == 13) {
      command.bookChecksum = readUint32(packet + 1);
      command.bookSize = readUint32(packet + 5);
      command.position = readUint32(packet + 9);
      valid = command.bookSize > 0 && command.bookSize <= kMaxBook &&
              command.position < command.bookSize;
    }
    if (command.action == Action::Timing && value.length() == 3) {
      command.red = packet[1];
      command.green = packet[2];
      valid = command.red <= 3 && command.green <= 3;
    }
    if (command.action == Action::Profile && (value.length() == 8 || value.length() == 9)) {
      command.font = packet[1];
      command.textSize = packet[2];
      command.wpm = uint16_t(packet[3]) | (uint16_t(packet[4]) << 8);
      command.red = packet[5];
      command.green = packet[6];
      command.blue = packet[7];
      command.contextMode = value.length() == 9 ? packet[8] : 0;
      valid = command.font < 5 && command.textSize < 3 &&
              command.wpm >= 100 && command.wpm <= 700 && command.contextMode < 5;
    }
    xSemaphoreTake(bookMutex, portMAX_DELAY);
    if (valid && command.action == Action::Seek) {
      valid = !pending.bytes && command.bookChecksum == readUint32(statusSnapshot + 2) &&
              command.bookSize == readUint32(statusSnapshot + 6);
    }
    if (valid && bookAvailable && uploadScreen.load() == 0 &&
        xQueueSend(commands, &command, 0) == pdTRUE) {
      status = 1;
    }
    xSemaphoreGive(bookMutex);
    characteristic->setValue(&status, 1);
  }
};

class ReaderCallbacks : public BLEServerCallbacks {
  void onDisconnect(BLEServer *server) override {
    clearIncoming();
    uploadScreen.store(0);
    server->startAdvertising();
  }
};

class StorageCallbacks : public BLECharacteristicCallbacks {
  void onRead(BLECharacteristic *characteristic) override {
    uint32_t total = 0, free = 0;
    xSemaphoreTake(bookMutex, portMAX_DELAY);
    const bool mounted = store.available();
    const bool measured = store.capacity(total, free);
    xSemaphoreGive(bookMutex);
    uint8_t response[10] = {1, static_cast<uint8_t>(measured ? 1 : mounted ? 2 : 0)};
    if (measured) {
      writeUint32(response + 2, total);
      writeUint32(response + 6, free);
    }
    characteristic->setValue(response, sizeof(response));
  }
};

class ReaderStatusCallbacks : public BLECharacteristicCallbacks {
  void onRead(BLECharacteristic *characteristic) override {
    uint8_t packet[sizeof(statusSnapshot)];
    xSemaphoreTake(bookMutex, portMAX_DELAY);
    memcpy(packet, statusSnapshot, sizeof(packet));
    xSemaphoreGive(bookMutex);
    characteristic->setValue(packet, sizeof(packet));
  }
} readerStatusCallbacks;

class XpBatchCallbacks : public BLECharacteristicCallbacks {
  void onRead(BLECharacteristic *characteristic) override {
    uint8_t response[16] = {1};
    uint16_t amount = 0;
    xSemaphoreTake(bookMutex, portMAX_DELAY);
    if (xp.snapshot(amount)) {
      response[1] = 1;
      writeUint32(response + 2, static_cast<uint32_t>(xp.device()));
      writeUint32(response + 6, static_cast<uint32_t>(xp.device() >> 32));
      writeUint32(response + 10, xp.sequence());
      response[14] = static_cast<uint8_t>(amount);
      response[15] = static_cast<uint8_t>(amount >> 8);
    }
    xSemaphoreGive(bookMutex);
    characteristic->setValue(response, sizeof(response));
  }
};

class XpAckCallbacks : public BLECharacteristicCallbacks {
  void onWrite(BLECharacteristic *characteristic) override {
    const String value = characteristic->getValue();
    uint8_t status = kRejected;
    if (value.length() == 13 && value[0] == 1) {
      const auto *bytes = reinterpret_cast<const uint8_t *>(value.c_str());
      const uint64_t device = readUint32(bytes + 1) | (uint64_t(readUint32(bytes + 5)) << 32);
      xSemaphoreTake(bookMutex, portMAX_DELAY);
      if (xp.acknowledge(device, readUint32(bytes + 9))) status = 1;
      xSemaphoreGive(bookMutex);
    }
    characteristic->setValue(&status, 1);
  }
};

class CompletionCallbacks : public BLECharacteristicCallbacks {
  void onRead(BLECharacteristic *characteristic) override {
    uint8_t response[14] = {1};
    xSemaphoreTake(bookMutex, portMAX_DELAY);
    const Completion record = completions.first();
    if (completions.available()) response[1] = record.bytes ? 1 : 2;
    xSemaphoreGive(bookMutex);
    writeUint32(response + 2, record.checksum);
    writeUint32(response + 6, record.bytes);
    writeUint32(response + 10, record.activeSeconds);
    characteristic->setValue(response, sizeof(response));
  }
};

class CompletionAckCallbacks : public BLECharacteristicCallbacks {
  void onWrite(BLECharacteristic *characteristic) override {
    const String value = characteristic->getValue();
    uint8_t status = kRejected;
    if (value.length() == 9 && value[0] == 1) {
      const auto *bytes = reinterpret_cast<const uint8_t *>(value.c_str());
      xSemaphoreTake(bookMutex, portMAX_DELAY);
      if (completions.acknowledge(readUint32(bytes + 1), readUint32(bytes + 5))) status = 1;
      xSemaphoreGive(bookMutex);
    }
    characteristic->setValue(&status, 1);
  }
};

UploadCallbacks uploadCallbacks;
ReaderCallbacks readerCallbacks;
ControlCallbacks controlCallbacks;
StorageCallbacks storageCallbacks;
XpBatchCallbacks xpBatchCallbacks;
XpAckCallbacks xpAckCallbacks;
CompletionCallbacks completionCallbacks;
CompletionAckCallbacks completionAckCallbacks;

void drawCurrentWord();

void showLocation(bool restored) {
  char title[25], detail[48];
  location.chapterTitle(shownStart, title, sizeof(title));
  snprintf(detail, sizeof(detail), "~Page %u of %u. %s",
           location.page(shownStart), location.pages(), restored ? "Tap Play to resume" : "New chapter");
  displayMessage(title, detail);
  shownXp = UINT16_MAX;
}

void showStoryBoundary() {
  char detail[48];
  snprintf(detail, sizeof(detail), "%lum %lus active. Tap Play to restart",
           static_cast<unsigned long>(activeMillis / 60000),
           static_cast<unsigned long>(activeMillis / 1000 % 60));
  displayMessage(reversed ? "Start of story" : "Story finished", detail);
  shownXp = UINT16_MAX;
}

void setup() {
  Serial.begin(115200);
  displayBegin();
  displayMessage("DS3870 Reader", "Connect and upload a text file");
  bookMutex = xSemaphoreCreateMutex();
  commands = xQueueCreate(8, sizeof(Command));
  if (uiSettings.begin("rsvp-ui")) {
    countdownSeconds = std::min<uint8_t>(3, uiSettings.getUChar("countdown", 3));
    chapterSeconds = std::min<uint8_t>(3, uiSettings.getUChar("chapter", 1));
  }
  if (!bookMutex || !commands) {
    displayMessage("Startup failed", "Could not allocate memory");
    return;
  }

  if (store.begin()) {
    ResumePoint saved;
    if (store.load(reading, saved)) {
      location.build(reading.bytes, reading.size);
      bookAvailable = true;
      shownStart = saved.start;
      cursor = shownEnd = saved.end;
      reversed = saved.reversed;
      finished = saved.finished;
      activeMillis = uint64_t(saved.activeSeconds) * 1000;
      if (finished) showStoryBoundary();
      else if (shownEnd) showLocation(true);
      else displayMessage("Saved book ready", "Tap Play on your phone");
    }
  } else {
    Serial.println("Reader storage unavailable. Uploads will be held in memory only.");
    displayMessage("Reader storage unavailable", "Uploads will reset on power loss");
  }

  xp.begin();
  completions.begin();
  BLEDevice::init(kName);
  auto *server = BLEDevice::createServer();
  server->setCallbacks(&readerCallbacks);
  auto *service = server->createService(BLEUUID(kService), 30);
  auto *upload = service->createCharacteristic(
      kUpload, BLECharacteristic::PROPERTY_WRITE | BLECharacteristic::PROPERTY_READ);
  upload->setCallbacks(&uploadCallbacks);
  const uint8_t status = 0;
  upload->setValue(&status, 1);
  auto *control = service->createCharacteristic(
      kControl, BLECharacteristic::PROPERTY_WRITE | BLECharacteristic::PROPERTY_READ);
  control->setCallbacks(&controlCallbacks);
  control->setValue(&status, 1);
  auto *storage = service->createCharacteristic(kStorage, BLECharacteristic::PROPERTY_READ);
  storage->setCallbacks(&storageCallbacks);
  auto *batch = service->createCharacteristic(kXpBatch, BLECharacteristic::PROPERTY_READ);
  batch->setCallbacks(&xpBatchCallbacks);
  auto *ack = service->createCharacteristic(
      kXpAck, BLECharacteristic::PROPERTY_WRITE | BLECharacteristic::PROPERTY_READ);
  ack->setCallbacks(&xpAckCallbacks);
  ack->setValue(&status, 1);
  auto *finishedBook = service->createCharacteristic(kCompletion, BLECharacteristic::PROPERTY_READ);
  finishedBook->setCallbacks(&completionCallbacks);
  auto *finishedAck = service->createCharacteristic(
      kCompletionAck, BLECharacteristic::PROPERTY_WRITE | BLECharacteristic::PROPERTY_READ);
  finishedAck->setCallbacks(&completionAckCallbacks);
  finishedAck->setValue(&status, 1);
  service->createCharacteristic(kReaderStatus, BLECharacteristic::PROPERTY_READ)
      ->setCallbacks(&readerStatusCallbacks);
  service->start();
  auto *advertising = BLEDevice::getAdvertising();
  advertising->addServiceUUID(kService);
  advertising->setScanResponse(true);
  advertising->start();
  Serial.println("RSVP BLE ready");
  lastXpTick = lastXpCheckpoint = millis();
}

void drawCurrentWord() {
  displayWord(reading.bytes, reading.size, shownStart, shownEnd,
              reading.red, reading.green, reading.blue, reading.font, reading.textSize,
              reading.contextMode, !playing);
  displayPage(location.page(shownStart), location.pages(),
              finished ? 0 : (location.remaining(shownStart) * 60 + reading.wpm - 1) / reading.wpm);
}

uint32_t activeSeconds() {
  return static_cast<uint32_t>(std::min<uint64_t>(activeMillis / 1000, 0xffffff));
}

void checkpoint() {
  if (!reading.bytes || !store.available()) return;
  xSemaphoreTake(bookMutex, portMAX_DELAY);
  // A pending upload has already selected a different book on disk.
  if (!pending.bytes && !store.checkpoint(reading, {static_cast<uint32_t>(shownStart),
          static_cast<uint32_t>(shownEnd), reversed, finished, activeSeconds()})) {
    Serial.println("Could not save the reader position.");
  }
  xSemaphoreGive(bookMutex);
}

void applyCommand(const Command &command, uint32_t now) {
  switch (command.action) {
    case Action::Play: {
      const bool wasPlaying = playing;
      if (!playing && finished) {
        cursor = shownStart = shownEnd = 0;
        activeMillis = 0;
        reversed = finished = false;
        announcedChapter = SIZE_MAX;
        playing = true;
        nextWordAt = now;
      } else if (!playing) {
        playing = true;
        if (shownEnd) drawCurrentWord();
        nextWordAt = shownEnd ? now + 60000u / reading.wpm : now;
      }
      if (!wasPlaying && playing && countdownSeconds) {
        locationNotice = false;
        countdownNotice = true;
        countdownUntil = nextWordAt = now + countdownSeconds * 1000;
        shownCountdown = 255;
      }
      break;
    }
    case Action::Pause:
      playing = false;
      locationNotice = false;
      countdownNotice = false;
      if (shownEnd && !finished) drawCurrentWord();
      break;
    case Action::Profile:
      reading.font = command.font;
      reading.textSize = command.textSize;
      reading.contextMode = command.contextMode;
      reading.wpm = command.wpm;
      reading.red = command.red;
      reading.green = command.green;
      reading.blue = command.blue;
      if (shownEnd && !finished) drawCurrentWord();
      if (playing && shownEnd) nextWordAt = now + 60000u / reading.wpm;
      break;
    case Action::Reverse:
      reversed = !reversed;
      if (finished) {
        finished = false;
        drawCurrentWord();
      }
      break;
    case Action::StepBack:
    case Action::StepForward:
    case Action::Seek: {
      if (command.action == Action::Seek &&
          (command.bookChecksum != reading.checksum || command.bookSize != reading.size)) break;
      playing = locationNotice = countdownNotice = false;
      reversed = false;
      size_t target = shownEnd;
      if (command.action == Action::StepBack) {
        target = shownEnd ? previousWordStart(shownStart) : 0;
        if (target == reading.size) target = 0;
      } else if (command.action == Action::Seek) {
        target = command.position;
        while (target > 0 && !separator(reading.bytes[target - 1])) --target;
      }
      while (target < reading.size && separator(reading.bytes[target])) ++target;
      if (target == reading.size) {
        if (finished) showStoryBoundary();
        else if (shownEnd) drawCurrentWord();
        break;
      }
      shownStart = target;
      while (target < reading.size && !separator(reading.bytes[target])) ++target;
      cursor = shownEnd = target;
      finished = false;
      drawCurrentWord();
      break;
    }
    case Action::Timing:
      countdownSeconds = command.red;
      chapterSeconds = command.green;
      uiSettings.putUChar("countdown", countdownSeconds);
      uiSettings.putUChar("chapter", chapterSeconds);
      break;
  }
}

void loop() {
  static bool showingUpload = false;
  static uint32_t lastUploadFrame = 0;
  if (!bookMutex || !commands) {
    delay(100);
    return;
  }
  Command batch[8];
  size_t count = 0;
  const uint32_t now = millis();
  if (countdownNotice) {
    if (static_cast<int32_t>(now - countdownUntil) >= 0) {
      countdownNotice = false;
      lastXpTick = now;
      if (shownEnd) drawCurrentWord();
    } else {
      const uint8_t seconds = (countdownUntil - now + 999) / 1000;
      if (seconds != shownCountdown) {
        char detail[32];
        snprintf(detail, sizeof(detail), "Reading starts in %u...", seconds);
        displayMessage("Get ready", detail);
        shownXp = UINT16_MAX;
        shownCountdown = seconds;
      }
    }
  }
  if (locationNotice && static_cast<int32_t>(now - locationNoticeUntil) >= 0) {
    locationNotice = false;
    if (shownEnd) drawCurrentWord();
    lastXpTick = now;
  }
  xSemaphoreTake(bookMutex, portMAX_DELAY);
  if (playing && shownEnd && !locationNotice && !countdownNotice && uploadScreen.load() == 0) {
    const uint32_t elapsed = now - lastXpTick;
    xp.accrue(elapsed);
    activeMillis += elapsed;
  }
  lastXpTick = now;
  const uint16_t pendingXp = xp.pending();
  Book next = pending;
  pending = {};
  while (count < sizeof(batch) / sizeof(batch[0]) &&
         xQueueReceive(commands, &batch[count], 0) == pdTRUE) {
    ++count;
  }
  xSemaphoreGive(bookMutex);
  const uint32_t progress = uploadScreen.load();
  if (progress && !next.bytes) {
    if (!showingUpload) {
      playing = false;
      countdownNotice = locationNotice = false;
      checkpoint();
    }
    if (!showingUpload || now - lastUploadFrame >= 750) {
      displayUpload(progress == 102 ? 100 : progress - 1, progress == 102,
                    (now / 750) % 2, !showingUpload);
      lastUploadFrame = now;
    }
    showingUpload = true;
    delay(5);
    return;
  }
  if (showingUpload) {
    showingUpload = false;
    if (!next.bytes) {
      displayMessage("Upload stopped", "Reconnect and send the book again");
      shownXp = UINT16_MAX;
    }
  }
  if (next.bytes) {
    free(reading.bytes);
    reading = next;
    location.build(reading.bytes, reading.size);
    locationNotice = false;
    countdownNotice = false;
    announcedChapter = SIZE_MAX;
    cursor = shownStart = shownEnd = 0;
    activeMillis = 0;
    reversed = finished = false;
    playing = false;
    lastCheckpointAt = now;
    displayMessage("Book ready", "Tap Play on your phone");
    shownXp = UINT16_MAX;
    Serial.printf("Verified %u bytes at %u WPM\n",
                  static_cast<unsigned>(reading.size), reading.wpm);
  }

  bool savePosition = false;
  for (size_t i = 0; i < count; ++i) {
    const bool wasFinished = finished;
    applyCommand(batch[i], now);
    savePosition |= batch[i].action != Action::Play || wasFinished;
  }
  if (playing && !locationNotice && !countdownNotice && static_cast<int32_t>(now - nextWordAt) >= 0) {
    if (reversed) {
      cursor = previousWordStart(shownEnd ? shownStart : reading.size);
    } else {
      while (cursor < reading.size && separator(reading.bytes[cursor])) ++cursor;
    }
    if (cursor == reading.size) {
      playing = false;
      finished = true;
      cursor = shownEnd;
      showStoryBoundary();
      if (!reversed && shownEnd) {
        xSemaphoreTake(bookMutex, portMAX_DELAY);
        const bool saved = completions.enqueue(
            {reading.checksum, static_cast<uint32_t>(reading.size), activeSeconds()});
        xSemaphoreGive(bookMutex);
        if (!saved) {
          displayMessage("Completion not saved", "Sync finished books to free space");
        }
      }
      savePosition = true;
    } else {
      if (!reversed && cursor != announcedChapter && location.chapterStart(cursor)) {
        announcedChapter = cursor;
        if (chapterSeconds) {
          char title[25], detail[48];
          location.chapterTitle(cursor, title, sizeof(title));
          snprintf(detail, sizeof(detail), "New chapter. ~Page %u of %u",
                   location.page(cursor), location.pages());
          displayMessage(title, detail);
          shownXp = UINT16_MAX;
          locationNotice = true;
          locationNoticeUntil = nextWordAt = now + chapterSeconds * 1000;
          delay(5);
          return;
        }
      }
      shownStart = cursor;
      while (cursor < reading.size && !separator(reading.bytes[cursor])) ++cursor;
      shownEnd = cursor;
      drawCurrentWord();
      nextWordAt = now + 60000u / reading.wpm;
      savePosition |= now - lastCheckpointAt >= kCheckpointInterval;
    }
  }
  uint8_t snapshot[28] = {1, static_cast<uint8_t>(
      (reading.bytes ? 1 : 0) | (playing ? 2 : 0) | (finished ? 4 : 0) | (reversed ? 8 : 0))};
  if (reading.bytes) {
    writeUint32(snapshot + 2, reading.checksum);
    writeUint32(snapshot + 6, reading.size);
    writeUint32(snapshot + 10, shownStart);
    writeUint32(snapshot + 14, activeSeconds());
    writeUint32(snapshot + 18, finished && !reversed ? 0 : location.remaining(shownStart));
  }
  snapshot[24] = countdownSeconds;
  snapshot[25] = chapterSeconds;
  snapshot[26] = reading.wpm;
  snapshot[27] = reading.wpm >> 8;
  xSemaphoreTake(bookMutex, portMAX_DELAY);
  const uint16_t points = xp.pending();
  snapshot[22] = points;
  snapshot[23] = points >> 8;
  memcpy(statusSnapshot, snapshot, sizeof(snapshot));
  xSemaphoreGive(bookMutex);
  if (savePosition) {
    checkpoint();
    lastCheckpointAt = now;
  }
  if (savePosition || now - lastXpCheckpoint >= kCheckpointInterval) {
    xSemaphoreTake(bookMutex, portMAX_DELAY);
    xp.checkpoint();
    xSemaphoreGive(bookMutex);
    lastXpCheckpoint = now;
  }
  if (xp.available() && shownXp != pendingXp) {
    displayXp(pendingXp, ReaderXp::capacity);
    shownXp = pendingXp;
  }
  delay(5);
}
