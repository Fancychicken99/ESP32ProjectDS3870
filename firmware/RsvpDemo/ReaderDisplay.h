#pragma once

#include <Arduino.h>

void displayBegin();
void displayMessage(const char *title, const char *detail);
void displayWord(const char *text, size_t length, size_t start, size_t end,
                 uint8_t red, uint8_t green, uint8_t blue, uint8_t font, uint8_t textSize);
