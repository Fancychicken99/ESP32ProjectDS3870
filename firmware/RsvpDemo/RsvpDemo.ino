#include <Arduino.h>
#include <BLEDevice.h>
#include <BLEServer.h>
#include <esp_heap_caps.h>

#include "ReaderDisplay.h"

constexpr char kName[] = "DS3870 Reader";
constexpr char kService[] = "ac4a9f3c-6c4a-4f33-aaae-b650f17d63a0";
constexpr char kUpload[] = "ac4a9f3c-6c4a-4f33-aaae-b650f17d63a1";
constexpr size_t kMaxBook = 128 * 1024;
constexpr uint32_t kChecksumStart = 0x811c9dc5;
constexpr uint8_t kReady = 3;
constexpr uint8_t kRejected = 4;

struct Book {
  char *bytes = nullptr;
  size_t size = 0;
  uint16_t wpm = 300;
  uint8_t red = 227;
  uint8_t green = 75;
  uint8_t blue = 95;
};

Book incoming, pending, reading;
SemaphoreHandle_t bookMutex;
size_t received = 0;
uint32_t expectedChecksum = 0, checksum = kChecksumStart;
size_t cursor = 0;
uint32_t nextWordAt = 0;
bool playing = false;

uint32_t readUint32(const uint8_t *bytes) {
  return uint32_t(bytes[0]) | (uint32_t(bytes[1]) << 8) |
         (uint32_t(bytes[2]) << 16) | (uint32_t(bytes[3]) << 24);
}

void clearIncoming() {
  free(incoming.bytes);
  incoming = {};
  received = 0;
}

bool separator(char c) {
  return c == ' ' || c == '\t' || c == '\r' || c == '\n' || c == '\f';
}

class UploadCallbacks : public BLECharacteristicCallbacks {
  void onWrite(BLECharacteristic *characteristic) override {
    const String value = characteristic->getValue();
    const auto *packet = reinterpret_cast<const uint8_t *>(value.c_str());
    const size_t count = value.length();
    uint8_t result = kRejected;

    if (count == 14 && packet[0] == 1) {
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
          expectedChecksum = readUint32(packet + 5);
          checksum = kChecksumStart;
          result = 1;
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
        xSemaphoreTake(bookMutex, portMAX_DELAY);
        free(pending.bytes);
        pending = incoming;
        incoming = {};
        xSemaphoreGive(bookMutex);
        result = kReady;
      }
    }

    if (result == kRejected) {
      clearIncoming();
    }
    characteristic->setValue(&result, 1);
  }
};

class ReaderCallbacks : public BLEServerCallbacks {
  void onDisconnect(BLEServer *server) override {
    clearIncoming();
    server->startAdvertising();
  }
};

UploadCallbacks uploadCallbacks;
ReaderCallbacks readerCallbacks;

void setup() {
  Serial.begin(115200);
  displayBegin();
  displayMessage("DS3870 Reader", "Connect and upload a text file");
  bookMutex = xSemaphoreCreateMutex();
  if (!bookMutex) {
    displayMessage("Startup failed", "Could not allocate memory");
    return;
  }

  BLEDevice::init(kName);
  auto *server = BLEDevice::createServer();
  server->setCallbacks(&readerCallbacks);
  auto *service = server->createService(kService);
  auto *upload = service->createCharacteristic(
      kUpload, BLECharacteristic::PROPERTY_WRITE | BLECharacteristic::PROPERTY_READ);
  upload->setCallbacks(&uploadCallbacks);
  const uint8_t status = 0;
  upload->setValue(&status, 1);
  service->start();
  auto *advertising = BLEDevice::getAdvertising();
  advertising->addServiceUUID(kService);
  advertising->setScanResponse(true);
  advertising->start();
  Serial.println("RSVP BLE ready");
}

void loop() {
  if (!bookMutex) {
    delay(100);
    return;
  }
  xSemaphoreTake(bookMutex, portMAX_DELAY);
  Book next = pending;
  pending = {};
  xSemaphoreGive(bookMutex);
  if (next.bytes) {
    free(reading.bytes);
    reading = next;
    cursor = 0;
    playing = true;
    nextWordAt = millis();
    Serial.printf("Verified %u bytes at %u WPM\n",
                  static_cast<unsigned>(reading.size), reading.wpm);
  }

  const uint32_t now = millis();
  if (playing && static_cast<int32_t>(now - nextWordAt) >= 0) {
    while (cursor < reading.size && separator(reading.bytes[cursor])) ++cursor;
    if (cursor == reading.size) {
      playing = false;
      displayMessage("Story finished", "Upload again to replay");
    } else {
      const size_t start = cursor;
      while (cursor < reading.size && !separator(reading.bytes[cursor])) ++cursor;
      displayWord(reading.bytes, reading.size, start, cursor,
                  reading.red, reading.green, reading.blue);
      nextWordAt = now + 60000u / reading.wpm;
    }
  }
  delay(5);
}
