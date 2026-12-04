import java.awt.*;
import java.awt.font.GlyphVector;
import java.awt.image.BufferedImage;
import java.io.File;
import java.util.ArrayList;
import java.util.List;

class GenerateReaderFonts {
    private static void writeFont(String name, Font font, int size) {
        List<Integer> bitmap = new ArrayList<>();
        List<String> glyphs = new ArrayList<>();
        Graphics2D metrics = new BufferedImage(1, 1, BufferedImage.TYPE_BYTE_BINARY).createGraphics();
        for (char ch = 32; ch <= 126; ch++) {
            GlyphVector glyph = font.createGlyphVector(metrics.getFontRenderContext(), new char[]{ch});
            Rectangle bounds = glyph.getPixelBounds(null, 0, 0);
            int advance = Math.round(glyph.getGlyphMetrics(0).getAdvanceX());
            glyphs.add(String.format("  {%d, %d, %d, %d, %d, %d},",
                    bitmap.size(), bounds.width, bounds.height, advance, bounds.x, bounds.y));
            if (bounds.isEmpty()) continue;
            BufferedImage image = new BufferedImage(bounds.width, bounds.height, BufferedImage.TYPE_BYTE_BINARY);
            Graphics2D draw = image.createGraphics();
            draw.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_OFF);
            draw.setColor(Color.WHITE);
            draw.drawGlyphVector(glyph, -bounds.x, -bounds.y);
            draw.dispose();
            int value = 0;
            int bits = 0;
            for (int y = 0; y < bounds.height; y++) {
                for (int x = 0; x < bounds.width; x++) {
                    value = (value << 1) | image.getRaster().getSample(x, y, 0);
                    if (++bits == 8) {
                        bitmap.add(value);
                        value = bits = 0;
                    }
                }
            }
            if (bits != 0) bitmap.add(value << (8 - bits));
        }
        metrics.dispose();
        System.out.printf("static const uint8_t %sBitmap[] PROGMEM = {%n", name);
        for (int i = 0; i < bitmap.size(); i++) {
            System.out.printf("0x%02x,%s", bitmap.get(i), i % 16 == 15 || i == bitmap.size() - 1 ? "\n" : " ");
        }
        System.out.printf("};%nstatic const GFXglyph %sGlyphs[] PROGMEM = {%n", name);
        glyphs.forEach(System.out::println);
        System.out.printf("};%nstatic const GFXfont %s PROGMEM = {%n"
                + "  const_cast<uint8_t *>(%sBitmap), const_cast<GFXglyph *>(%sGlyphs),"
                + " 32, 126, %d%n};%n%n", name, name, name, size + 4);
    }

    public static void main(String[] args) throws Exception {
        System.out.println("// Generated ASCII bitmaps. See fonts/README.md.");
        System.out.println("#pragma once\n#include <gfxfont.h>\n");
        String[] names = {"Arimo", "Gelasio", "Tinos", "OpenSans", "Roboto"};
        for (String name : names) {
            Font font = Font.createFont(Font.TRUETYPE_FONT, new File(args[0], name + ".ttf"));
            for (int size : new int[]{14, 20, 26}) writeFont(name + size, font.deriveFont((float) size), size);
        }
        System.out.println("static const GFXfont *const kReaderFonts[][3] = {");
        for (String name : names) System.out.printf("  {&%s14, &%s20, &%s26},%n", name, name, name);
        System.out.println("};");
    }
}
