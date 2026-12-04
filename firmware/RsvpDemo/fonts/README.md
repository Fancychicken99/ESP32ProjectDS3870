# Reader font assets

The firmware uses ASCII glyph bitmaps generated at 14, 20, and 26 pixels.
Arimo, Gelasio, and Tinos are the open equivalents for Arial, Georgia, and
Times New Roman. The other faces are Open Sans and Roboto. See the license
file beside this README for each family.

Download the regular (non-italic) TTF from each family directory at
https://github.com/google/fonts/tree/ea38d571f5afd617cab890d5e86377c75ced3e99/ofl.
Name the local source files Arimo.ttf, Gelasio.ttf, Tinos.ttf, OpenSans.ttf,
and Roboto.ttf. The Tinos license is from its upstream revision
https://github.com/googlefonts/tinos/tree/3b4482a99b80ea5fc75f187b1be3120a3f5905b3.

From firmware/RsvpDemo, run with JDK 17 and write the output as UTF-8:

    java -Djava.awt.headless=true fonts/GenerateReaderFonts.java PATH_TO_TTFS > ReaderFonts.h

The sketch compiles with the checked-in header. The TTF sources and Java
generator are not needed at firmware build time.
