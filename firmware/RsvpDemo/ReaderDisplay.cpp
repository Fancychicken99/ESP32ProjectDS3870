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
                    bool backwards, int room, const GFXfont *font) {
  TextRun run;
  while (run.count < sizeof(run.text) - 1 && (backwards ? cursor > 0 : cursor < length)) {
    const char source = text[backwards ? cursor - 1 : cursor];
    const char c = whitespace(source) ? ' ' : visibleChar(source);
    const bool repeatedSpace = c == ' ' && (run.count == 0 || run.text[run.count - 1] == ' ');
    const int advance = repeatedSpace ? 0 : glyph(font, c).xAdvance;
    if (run.width + advance > room) break;
    if (backwards) --cursor;
    else ++cursor;
    if (repeatedSpace) continue;
    run.text[run.count++] = c;
    run.width += advance;
  }
  if (run.count && run.text[run.count - 1] == ' ') {
    --run.count;
    run.width -= glyph(font, ' ').xAdvance;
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

void drawContext(const TextRun &run, int x, int baseline, const GFXfont *font) {
  line->setFont(font);
  line->setTextSize(1);
  line->setTextColor(kContext);
  line->setCursor(x, baseline);
  for (size_t i = 0; i < run.count; ++i) line->write(run.text[i]);
}

struct WordLayout {
  int x;
  int right;
};

WordLayout layoutWord(const char *word, int count, int focus, int anchor, const GFXfont *font) {
  int advance = 0;
  int focusCenter = 0;
  int right = 0;

  for (int i = 0; i < count; ++i) {
    const auto &letter = glyph(font, word[i]);
    if (i == focus) focusCenter = advance + letter.xOffset + letter.width / 2;

    right = max(right, advance + letter.xOffset + letter.width);
    advance += letter.xAdvance;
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
  line = new GFXcanvas16(screen.width(), 84);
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
                 uint8_t red, uint8_t green, uint8_t blue, uint8_t font, uint8_t textSize) {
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
  const GFXfont *wordFont = kReaderFonts[font][textSize];
  WordLayout layout = layoutWord(text + start, visibleLength, focus, anchor, wordFont);
  while (textSize > 0 && (layout.x < 3 || layout.right > width - 3)) {
    wordFont = kReaderFonts[font][--textSize];
    layout = layoutWord(text + start, visibleLength, focus, anchor, wordFont);
  }

  const GFXfont *contextFont = kReaderFonts[font][0];
  constexpr int margin = 5;
  constexpr int gap = 7;
  size_t before = start;
  size_t after = end;
  const TextRun left = readContext(text, length, before, true, layout.x - gap - margin, contextFont);
  const TextRun right = readContext(text, length, after, false, width - layout.right - gap - margin, contextFont);
  const TextRun above = readContext(text, length, before, true, width - margin * 2, contextFont);
  const TextRun below = readContext(text, length, after, false, width - margin * 2, contextFont);
  const int baseline = height / 2 + 7;

  drawContext(above, (width - above.width) / 2, baseline - 30, contextFont);
  drawContext(left, layout.x - gap - left.width, baseline, contextFont);
  drawContext(right, layout.right + gap, baseline, contextFont);
  drawContext(below, (width - below.width) / 2, baseline + 25, contextFont);

  line->setFont(wordFont);
  line->setCursor(layout.x, baseline);
  for (int i = 0; i < visibleLength; ++i) {
    line->setTextColor(i == focus ? screen.color565(red, green, blue) : ST77XX_WHITE);
    line->write(visibleChar(text[start + i]));
  }
  screen.drawRGBBitmap(0, (screen.height() - height) / 2, line->getBuffer(), width, height);
#endif
}
