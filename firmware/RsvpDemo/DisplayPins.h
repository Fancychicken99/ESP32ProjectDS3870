#pragma once

// 2.4-inch ST7789. VCC and BL both connect directly to 3V3.
#define RSVP_DISPLAY_CONFIGURED
#define RSVP_DISPLAY_WIDTH 240
#define RSVP_DISPLAY_HEIGHT 320
#define RSVP_DISPLAY_SCK 12
#define RSVP_DISPLAY_MOSI 11
#define RSVP_DISPLAY_CS 10
#define RSVP_DISPLAY_DC 9
#define RSVP_DISPLAY_RST 14
#define RSVP_DISPLAY_ROTATION 3
// This panel renders the intended RGB565 colors with inversion disabled.
#define RSVP_DISPLAY_INVERT false
