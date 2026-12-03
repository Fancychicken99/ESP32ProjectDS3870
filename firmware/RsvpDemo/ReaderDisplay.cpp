#include "ReaderDisplay.h"

#if __has_include("DisplayPins.h")
#include "DisplayPins.h"
#elif defined(RSVP_DISPLAY_WIDTH) && defined(RSVP_DISPLAY_HEIGHT)
#define RSVP_DISPLAY_CONFIGURED
#endif

#ifdef RSVP_DISPLAY_CONFIGURED
#include <Adafruit_ST7789.h>
#include <SPI.h>

namespace {
Adafruit_ST7789 screen(&SPI, RSVP_DISPLAY_CS, RSVP_DISPLAY_DC, RSVP_DISPLAY_RST);
GFXcanvas16 *line = nullptr;
constexpr uint16_t kContext = 0x52aa;

char visibleChar(char c) {
  return c >= 32 && c <= 126 ? c : '?';
}

void printContext(size_t begin, size_t finish, int x, int y, const char *text) {
  line->setCursor(x, y);
  line->setTextSize(1);
  line->setTextColor(kContext);
  bool gap = false;
  for (size_t i = begin; i < finish; ++i) {
    const char c = text[i];
    if (c == ' ' || c == '\r' || c == '\n' || c == '\t' || c == '\f') {
      if (!gap) line->write(' ');
      gap = true;
    } else {
      gap = false;
      line->write(visibleChar(c));
    }
  }
}
}
#endif

void displayBegin() {
#ifdef RSVP_DISPLAY_CONFIGURED
  SPI.begin(RSVP_DISPLAY_SCK, -1, RSVP_DISPLAY_MOSI, RSVP_DISPLAY_CS);
  screen.init(RSVP_DISPLAY_WIDTH, RSVP_DISPLAY_HEIGHT);
  screen.setRotation(RSVP_DISPLAY_ROTATION);
#ifdef RSVP_DISPLAY_INVERT
  screen.invertDisplay(RSVP_DISPLAY_INVERT);
#endif
#ifdef RSVP_DISPLAY_BL
  pinMode(RSVP_DISPLAY_BL, OUTPUT);
  digitalWrite(RSVP_DISPLAY_BL, HIGH);
#endif
  line = new GFXcanvas16(screen.width(), 48);
  line->setTextWrap(false);
  screen.setTextWrap(false);
  screen.fillScreen(ST77XX_BLACK);
#else
  Serial.println("Serial-only build. Confirm the display and GPIO mapping before enabling the screen.");
#endif
}

void displayMessage(const char *title, const char *detail) {
  Serial.printf("%s | %s\n", title, detail);
#ifdef RSVP_DISPLAY_CONFIGURED
  screen.fillScreen(ST77XX_BLACK);
  screen.setTextColor(ST77XX_WHITE);
  screen.setTextSize(2);
  screen.setCursor(8, screen.height() / 2 - 14);
  screen.print(title);
  screen.setTextSize(1);
  screen.setCursor(8, screen.height() / 2 + 10);
  screen.print(detail);
#endif
}

void displayWord(const char *text, size_t length, size_t start, size_t end,
                 uint8_t red, uint8_t green, uint8_t blue) {
  const auto visibleLength = static_cast<int>(min(end - start, size_t(60)));
  Serial.printf("%.*s\n", visibleLength, text + start);
#ifdef RSVP_DISPLAY_CONFIGURED
  if (!line || !line->getBuffer()) return;
  line->fillScreen(ST77XX_BLACK);
  const int width = line->width();
  const int anchor = width / 2;
  // Use a letter near the first third and keep its center on the same x coordinate.
  const int focus = (visibleLength - 1) / 3;
  int scale = 3;
  while (scale > 1 &&
         (focus * 6 * scale + 3 * scale > anchor ||
          (visibleLength - focus) * 6 * scale - 3 * scale > width - anchor)) {
    --scale;
  }
  const int x = anchor - focus * 6 * scale - 3 * scale;
  const int wordRight = min(width, x + visibleLength * 6 * scale);
  const int wordY = (line->height() - 8 * scale) / 2;

  size_t left = start;
  const size_t leftRoom = x > 10 ? (x - 8) / 6 : 0;
  while (left > 0 && start - left < leftRoom) --left;
  printContext(left, start, max(0, x - 6 * static_cast<int>(start - left)),
               (line->height() - 8) / 2, text);
  const size_t rightRoom = (width - wordRight) / 6;
  const size_t rightEnd = end + min(length - end, rightRoom);
  printContext(end, rightEnd, wordRight, (line->height() - 8) / 2, text);

  line->setTextSize(scale);
  // Draw glyphs at explicit coordinates so a cropped long word stays aligned.
  for (int i = 0; i < visibleLength; ++i) {
    const uint16_t color = i == focus ? screen.color565(red, green, blue) : ST77XX_WHITE;
    line->drawChar(x + i * 6 * scale, wordY, visibleChar(text[start + i]),
                   color, ST77XX_BLACK, scale);
  }
  screen.drawRGBBitmap(0, (screen.height() - line->height()) / 2,
                       line->getBuffer(), width, line->height());
#endif
}
