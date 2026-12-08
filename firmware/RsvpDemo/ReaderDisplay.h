#pragma once

#include <Arduino.h>

void displayBegin();
void displayXp(uint16_t pending, uint16_t capacity);
void displayMessage(const char *title, const char *detail);
void displayUpload(uint8_t percent, bool verifying, bool pageTurn, bool firstFrame);
void displayPage(unsigned page, unsigned total, unsigned remainingSeconds);
void displayWord(const char *text, size_t length, size_t start, size_t end,
                 uint8_t red, uint8_t green, uint8_t blue, uint8_t font, uint8_t textSize,
                 uint8_t contextMode, bool paused);
