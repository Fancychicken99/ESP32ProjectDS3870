#include "ReaderDisplay.h"

#if __has_include("DisplayPins.h")
#include "DisplayPins.h"
#elif defined(RSVP_DISPLAY_WIDTH) && defined(RSVP_DISPLAY_HEIGHT)
#define RSVP_DISPLAY_CONFIGURED
#endif

#ifdef RSVP_DISPLAY_CONFIGURED
#include <Adafruit_ST7789.h>
#include <SPI.h>

#include "ReaderFonts.h"

namespace {
Adafruit_ST7789 screen(&SPI, RSVP_DISPLAY_CS, RSVP_DISPLAY_DC, RSVP_DISPLAY_RST);
GFXcanvas16 *line = nullptr;
constexpr uint16_t kContext = 0x52aa;

struct TextRun {
  char text[96] = {};
  size_t count = 0;
  int width = 0;
};

char visibleChar(char c) {
  return c >= 32 && c <= 126 ? c : '?';
}

bool whitespace(char c) {
  return c == ' ' || c == '\r' || c == '\n' || c == '\t' || c == '\f';
}

const GFXglyph &glyph(const GFXfont *font, char c) {
  return font->glyph[visibleChar(c) - ' '];
}

// Walk away from the word, folding each whitespace run into one space.
TextRun readContext(const char *text, size_t length, size_t &cursor,
                    bool backwards, int room, const GFXfont *font, int scale = 1) {
  TextRun run;
  while (run.count < sizeof(run.text) - 1 && (backwards ? cursor > 0 : cursor < length)) {
    const char source = text[backwards ? cursor - 1 : cursor];
    const char c = whitespace(source) ? ' ' : visibleChar(source);
    const bool repeatedSpace = c == ' ' && (run.count == 0 || run.text[run.count - 1] == ' ');
    const int advance = repeatedSpace ? 0 : glyph(font, c).xAdvance * scale;
    if (run.width + advance > room) break;
    if (backwards) --cursor;
    else ++cursor;
    if (repeatedSpace) continue;
    run.text[run.count++] = c;
    run.width += advance;
  }
  if (run.count && run.text[run.count - 1] == ' ') {
    --run.count;
    run.width -= glyph(font, ' ').xAdvance * scale;
  }
  if (backwards) {
    for (size_t i = 0; i < run.count / 2; ++i) {
      const char c = run.text[i];
      run.text[i] = run.text[run.count - 1 - i];
      run.text[run.count - 1 - i] = c;
    }
  }
  return run;
}

void drawContext(const TextRun &run, int x, int baseline, const GFXfont *font, int scale = 1) {
  line->setFont(font);
  line->setTextSize(scale);
  line->setTextColor(kContext);
  line->setCursor(x, baseline);
  for (size_t i = 0; i < run.count; ++i) line->write(run.text[i]);
}

struct WordLayout {
  int x;
  int right;
};

WordLayout layoutWord(const char *word, int count, int focus, int anchor,
                      const GFXfont *font, int scale) {
  int advance = 0;
  int focusCenter = 0;
  int right = 0;

  for (int i = 0; i < count; ++i) {
    const auto &letter = glyph(font, word[i]);
    if (i == focus) focusCenter = advance + (letter.xOffset + letter.width / 2) * scale;

    right = max(right, advance + (letter.xOffset + letter.width) * scale);
    advance += letter.xAdvance * scale;
  }
  const int x = anchor - focusCenter;
  return {x, x + right};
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
  line = new GFXcanvas16(screen.width(), screen.height() - 50);
  if (line) line->setTextWrap(false);
  screen.setTextWrap(false);
  screen.fillScreen(ST77XX_BLACK);
#else
  Serial.println("Serial-only build. Confirm the display and GPIO mapping before enabling the screen.");
#endif
}

void displayXp(uint16_t pending, uint16_t capacity) {
#ifdef RSVP_DISPLAY_CONFIGURED
  constexpr int segments = 10;
  const int width = screen.width();
  const int segmentWidth = (width - 16) / segments;
  screen.fillRect(0, 0, width, 34, ST77XX_BLACK);
  screen.setTextSize(1);
  screen.setTextColor(ST77XX_WHITE);
  screen.setCursor(8, 6);
  screen.printf("XP %u/%u%s", pending, capacity,
                pending == capacity ? "  Sync to level up" : "");
  for (int i = 0; i < segments; ++i) {
    const int x = 8 + i * segmentWidth;
    screen.drawRoundRect(x, 18, segmentWidth - 2, 10, 2, 0x7bef);
    if (uint32_t(pending) * segments >= uint32_t(capacity) * (i + 1)) {
      screen.fillRoundRect(x + 1, 19, segmentWidth - 4, 8, 2, 0x07df);
    }
  }
#endif
}

void displayPage(unsigned page, unsigned total, unsigned remainingSeconds) {
#ifdef RSVP_DISPLAY_CONFIGURED
  char label[32];
  snprintf(label, sizeof(label), "~%um left  ~p %u/%u",
           (remainingSeconds + 59) / 60, page, total);
  const int width = strlen(label) * 6;
  screen.fillRect(0, screen.height() - 16, screen.width(), 16, ST77XX_BLACK);
  screen.setTextColor(ST77XX_WHITE);
  screen.setTextSize(1);
  screen.setCursor(screen.width() - width - 5, screen.height() - 12);
  screen.print(label);
#endif
}

void displayUpload(uint8_t percent, bool verifying, bool pageTurn, bool firstFrame) {
#ifdef RSVP_DISPLAY_CONFIGURED
  const int center = screen.width() / 2;
  const uint16_t cream = 0xf738, green = 0xa6b3, gold = 0xf66f;
  if (firstFrame) {
    screen.fillScreen(ST77XX_BLACK);
    screen.setTextSize(2);
    screen.setTextColor(cream);
    screen.setCursor(center - 126, 18);
    screen.print("Book upload in");
    screen.setCursor(center - 48, 40);
    screen.print("progress");
  }
  // Animate only this small book-and-worm region, leaving the text stable.
  screen.fillRect(center - 60, 76, 120, 78, ST77XX_BLACK);
  for (int i = 0; i < 4; ++i) {
    screen.fillCircle(center - 35 + i * 16, 105, 11, green);
  }
  screen.fillCircle(center + 25, 91, 17, green);
  screen.fillCircle(center + 29, 86, 3, ST77XX_BLACK);
  screen.drawLine(center + 22, 99, center + 30, 99, ST77XX_BLACK);
  screen.fillRect(center - 29, 117, 29, 29, cream);
  screen.fillRect(center + 1, 117, 29, 29, cream);
  screen.drawRect(center - 31, 115, 63, 33, gold);
  screen.drawFastVLine(center, 117, 29, gold);
  for (int y = 124; y < 142; y += 7) {
    screen.drawFastHLine(center - 23, y, 17, kContext);
    screen.drawFastHLine(center + 7, y, 17, kContext);
  }
  if (pageTurn) {
    screen.fillTriangle(center, 117, center + 18, 110, center, 144, gold);
  }
  screen.fillRect(8, 164, screen.width() - 16, 55, ST77XX_BLACK);
  screen.setTextSize(2);
  screen.setTextColor(cream);
  screen.setCursor(center - 24, 165);
  screen.printf("%u%%", percent);
  screen.drawRect(20, 188, screen.width() - 40, 12, green);
  screen.fillRect(22, 190, (screen.width() - 44) * percent / 100, 8, gold);
  screen.setTextSize(1);
  screen.setCursor(center - (verifying ? 48 : 69), 210);
  screen.print(verifying ? "Checking book..." : "Receiving from phone...");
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
                 uint8_t red, uint8_t green, uint8_t blue, uint8_t font, uint8_t textSize,
                 uint8_t contextMode, bool paused) {
  const auto visibleLength = static_cast<int>(min(end - start, size_t(128)));
  if (!visibleLength) return;
  Serial.printf("%.*s\n", visibleLength, text + start);
#ifdef RSVP_DISPLAY_CONFIGURED
  if (!line || !line->getBuffer()) return;
  line->fillScreen(ST77XX_BLACK);
  const int width = line->width();
  const int height = line->height();
  const int anchor = width / 2;
  const int focus = (visibleLength - 1) / 3;
  constexpr int wordScale = 2;
  const GFXfont *wordFont = kReaderFonts[font][textSize];
  WordLayout layout = layoutWord(text + start, visibleLength, focus, anchor, wordFont, wordScale);
  while (textSize > 0 && (layout.x < 3 || layout.right > width - 3)) {
    wordFont = kReaderFonts[font][--textSize];
    layout = layoutWord(text + start, visibleLength, focus, anchor, wordFont, wordScale);
  }

  const GFXfont *contextFont = kReaderFonts[font][1];
  constexpr int margin = 5;
  constexpr int gap = 7;
  size_t before = start;
  size_t after = end;
  const TextRun left = readContext(text, length, before, true, layout.x - gap - margin, contextFont);
  const TextRun right = readContext(text, length, after, false, width - layout.right - gap - margin, contextFont);
  const int baseline = height / 2 + 7;

  const bool showContext = contextMode != 1 &&
      ((contextMode != 2 && contextMode != 4) || paused);
  if (showContext && contextMode < 3) {
    drawContext(left, layout.x - gap - left.width, baseline, contextFont);
    drawContext(right, layout.right + gap, baseline, contextFont);
  } else if (showContext) {
    before = start;
    after = end;
    const TextRun above = readContext(text, length, before, true, width - 2 * margin, contextFont);
    const TextRun below = readContext(text, length, after, false, width - 2 * margin, contextFont);
    drawContext(above, (width - above.width) / 2, 25, contextFont);
    drawContext(below, (width - below.width) / 2, height - 10, contextFont);
  }

  line->setFont(wordFont);
  line->setTextSize(wordScale);
  line->setCursor(layout.x, baseline);
  for (int i = 0; i < visibleLength; ++i) {
    line->setTextColor(i == focus ? screen.color565(red, green, blue) : ST77XX_WHITE);
    line->write(visibleChar(text[start + i]));
  }
  screen.drawRGBBitmap(0, 34, line->getBuffer(), width, height);
#endif
}
