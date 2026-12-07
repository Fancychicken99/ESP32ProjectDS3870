package edu.tntech.ds3870.rsvpreaders;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.pdf.PdfRenderer;
import android.os.ParcelFileDescriptor;

import com.google.android.gms.tasks.Tasks;
import com.google.android.gms.tasks.Task;
import com.google.mlkit.vision.common.InputImage;
import com.google.mlkit.vision.text.Text;
import com.google.mlkit.vision.text.TextRecognition;
import com.google.mlkit.vision.text.TextRecognizer;
import com.google.mlkit.vision.text.latin.TextRecognizerOptions;

import com.tom_roush.pdfbox.android.PDFBoxResourceLoader;
import com.tom_roush.pdfbox.io.MemoryUsageSetting;
import com.tom_roush.pdfbox.pdmodel.PDDocument;
import com.tom_roush.pdfbox.pdmodel.encryption.InvalidPasswordException;
import com.tom_roush.pdfbox.text.PDFTextStripper;

import org.xmlpull.v1.XmlPullParser;
import org.xmlpull.v1.XmlPullParserException;
import org.xmlpull.v1.XmlPullParserFactory;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.Writer;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

final class DocumentImport {
    private static final int MAX_SOURCE = 24 * 1024 * 1024;
    private static final int MAX_TEXT = 2 * 1024 * 1024;
    private static final int MAX_XML = 4 * 1024 * 1024;
    private static final int MAX_EPUB_ENTRIES = 512;

    static final class Result {
        final String text;
        final List<String> parts;

        Result(String text) {
            this.text = text;
            parts = new ArrayList<>();
            int start = 0;
            while (start < text.length()) {
                int end = Math.min(start + BookUpload.MAX_BYTES, text.length());
                if (end < text.length()) {
                    while (end > start && !Character.isWhitespace(text.charAt(end))) end--;
                    if (end == start) end = start + BookUpload.MAX_BYTES;
                }
                parts.add(text.substring(start, end).trim());
                start = end;
                while (start < text.length() && Character.isWhitespace(text.charAt(start))) start++;
            }
        }
    }

    static Result convert(Context context, InputStream source, String name, String mime)
            throws IOException {
        String file = name.toLowerCase(Locale.ROOT);
        String type;
        if (file.endsWith(".pdf") || "application/pdf".equals(mime)) type = "pdf";
        else if (file.endsWith(".docx") || "application/vnd.openxmlformats-officedocument.wordprocessingml.document".equals(mime)) type = "docx";
        else if (file.endsWith(".epub") || "application/epub+zip".equals(mime)) type = "epub";
        else if (file.endsWith(".txt") || "text/plain".equals(mime)) type = "txt";
        else throw new IOException("Choose a TXT, DOCX, EPUB, or PDF file.");

        String raw;
        if ("txt".equals(type)) {
            raw = new String(readLimited(source, MAX_TEXT), StandardCharsets.UTF_8);
        } else {
            File temporary = File.createTempFile("reader-import-", "." + type, context.getCacheDir());
            try {
                try (java.io.OutputStream output = Files.newOutputStream(temporary.toPath())) {
                    copyLimited(source, output, MAX_SOURCE);
                }
                if ("pdf".equals(type)) {
                    raw = pdf(context, temporary);
                    if (readerText(raw).isEmpty()) raw = recognizeScannedPdf(temporary);
                }
                else try (ZipFile zip = new ZipFile(temporary)) {
                    if (zip.size() > 4096) throw new IOException("This document has too many entries.");
                    raw = "docx".equals(type) ? docx(zip) : epub(zip);
                }
            } catch (XmlPullParserException malformed) {
                throw new IOException("The document contains invalid or unsupported markup.", malformed);
            } finally {
                temporary.delete();
            }
        }
        String text = readerText(raw);
        if (text.isEmpty()) {
            throw new IOException("pdf".equals(type)
                    ? "No readable text found. Try a clearer scan or a text-based PDF."
                    : "No text found that the reader can display.");
        }
        return new Result(text);
    }

    private static String pdf(Context context, File source) throws IOException {
        PDFBoxResourceLoader.init(context.getApplicationContext());
        MemoryUsageSetting memory = MemoryUsageSetting.setupMixed(8L * 1024 * 1024, 64L * 1024 * 1024)
                .setTempDir(context.getCacheDir());
        try (PDDocument document = PDDocument.load(source, memory)) {
            if (document.isEncrypted()) throw new IOException("Protected PDFs are not supported.");
            if (document.getNumberOfPages() > 1000) throw new IOException("This PDF has too many pages.");
            PDFTextStripper stripper = new PDFTextStripper();
            stripper.setSortByPosition(true);
            StringBuilder text = new StringBuilder();
            stripper.writeText(document, new Writer() {
                @Override public void write(char[] chars, int offset, int length) throws IOException {
                    if (length > MAX_TEXT - text.length()) throw tooLarge();
                    text.append(chars, offset, length);
                }
                @Override public void flush() {}
                @Override public void close() {}
            });
            return text.toString();
        } catch (InvalidPasswordException protectedPdf) {
            throw new IOException("Password-protected PDFs are not supported.", protectedPdf);
        }
    }

    private static String recognizeScannedPdf(File source) throws IOException {
        StringBuilder text = new StringBuilder();
        try (ParcelFileDescriptor descriptor = ParcelFileDescriptor.open(
                source, ParcelFileDescriptor.MODE_READ_ONLY);
             PdfRenderer renderer = new PdfRenderer(descriptor);
             TextRecognizer recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)) {
            if (renderer.getPageCount() > 100) {
                throw new IOException("Scanned PDFs are limited to 100 pages. Import a smaller section.");
            }
            for (int index = 0; index < renderer.getPageCount(); index++) {
                if (Thread.currentThread().isInterrupted()) throw new IOException("Import cancelled.");
                try (PdfRenderer.Page page = renderer.openPage(index)) {
                    float scale = 1800f / Math.max(page.getWidth(), page.getHeight());
                    int width = Math.max(1, Math.round(page.getWidth() * scale));
                    int height = Math.max(1, Math.round(page.getHeight() * scale));
                    Bitmap bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
                    bitmap.eraseColor(Color.WHITE);
                    Task<Text> result = renderAndRecognize(page, recognizer, bitmap);
                    try {
                        append(text, Tasks.await(result).getText());
                        append(text, "\n");
                    } finally {
                        if (result.isComplete()) bitmap.recycle();
                    }
                }
            }
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            throw new IOException("Import cancelled.", interrupted);
        } catch (java.util.concurrent.ExecutionException failed) {
            throw new IOException("The phone could not read this scan.", failed);
        }
        return text.toString();
    }

    private static Task<Text> renderAndRecognize(
            PdfRenderer.Page page, TextRecognizer recognizer, Bitmap bitmap) {
        try {
            page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY);
            return recognizer.process(InputImage.fromBitmap(bitmap, 0));
        } catch (RuntimeException error) {
            bitmap.recycle();
            throw error;
        }
    }

    private static String docx(ZipFile zip) throws IOException, XmlPullParserException {
        XmlPullParser xml = parse(zip, "word/document.xml");
        StringBuilder text = new StringBuilder();
        for (int event; (event = next(xml)) != XmlPullParser.END_DOCUMENT; ) {
            String namespace = xml.getNamespace();
            if (!"http://schemas.openxmlformats.org/wordprocessingml/2006/main".equals(namespace)
                    && !"http://purl.oclc.org/ooxml/wordprocessingml/main".equals(namespace)) continue;
            String tag = xml.getName();
            if (event == XmlPullParser.START_TAG && "t".equals(tag)) {
                append(text, xml.nextText());
            } else if ((event == XmlPullParser.END_TAG && "p".equals(tag))
                    || (event == XmlPullParser.START_TAG
                    && ("tab".equals(tag) || "br".equals(tag) || "cr".equals(tag)))) {
                append(text, "\n");
            }
        }
        return text.toString();
    }

    private static String epub(ZipFile zip) throws IOException, XmlPullParserException {
        if (zip.getEntry("META-INF/encryption.xml") != null) {
            XmlPullParser encryption = parse(zip, "META-INF/encryption.xml");
            for (int event; (event = next(encryption)) != XmlPullParser.END_DOCUMENT; ) {
                if (event == XmlPullParser.START_TAG && "EncryptionMethod".equals(encryption.getName())) {
                    String algorithm = encryption.getAttributeValue(null, "Algorithm");
                    if (!"http://www.idpf.org/2008/embedding".equals(algorithm)
                            && !"http://ns.adobe.com/pdf/enc#RC".equals(algorithm)) {
                        throw new IOException("Protected EPUB books are not supported.");
                    }
                }
            }
        }
        XmlPullParser container = parse(zip, "META-INF/container.xml");
        String packagePath = null;
        for (int event; (event = next(container)) != XmlPullParser.END_DOCUMENT; ) {
            if (event == XmlPullParser.START_TAG && "rootfile".equals(container.getName())) {
                packagePath = container.getAttributeValue(null, "full-path");
                break;
            }
        }
        if (packagePath == null) throw new IOException("Could not find the EPUB reading order.");
        XmlPullParser opf = parse(zip, packagePath);
        Map<String, String> pages = new HashMap<>();
        List<String> order = new ArrayList<>();
        for (int event; (event = next(opf)) != XmlPullParser.END_DOCUMENT; ) {
            if (event != XmlPullParser.START_TAG) continue;
            if ("item".equals(opf.getName())) {
                String media = opf.getAttributeValue(null, "media-type");
                if ("application/xhtml+xml".equals(media) || "text/html".equals(media)) {
                    pages.put(opf.getAttributeValue(null, "id"), opf.getAttributeValue(null, "href"));
                }
            } else if ("itemref".equals(opf.getName())
                    && !"no".equals(opf.getAttributeValue(null, "linear"))) {
                if (order.size() >= MAX_EPUB_ENTRIES) throw tooLarge();
                order.add(opf.getAttributeValue(null, "idref"));
            }
        }
        if (order.isEmpty()) throw new IOException("Could not find EPUB chapters.");
        StringBuilder text = new StringBuilder();
        long chapterBytes = 0;
        for (String id : order) {
            String href = pages.get(id);
            if (href == null) continue;
            String path = chapterPath(packagePath, href);
            ZipEntry entry = zip.getEntry(path);
            if (entry == null || entry.getSize() < 0) {
                throw new IOException("A required EPUB chapter is missing or unreadable.");
            }
            chapterBytes += entry.getSize();
            if (chapterBytes > MAX_SOURCE) throw tooLarge();
            appendChapter(parse(zip, path), text);
            append(text, "\n");
        }
        return text.toString();
    }

    private static String chapterPath(String packagePath, String href) throws IOException {
        try {
            URI base = new URI(null, null, "/" + packagePath, null);
            URI chapter = base.resolve(href).normalize();
            String path = chapter.getPath();
            if (!chapter.isAbsolute() && chapter.getAuthority() == null && path != null
                    && path.startsWith("/") && !path.startsWith("/../")) {
                return path.substring(1);
            }
        } catch (IllegalArgumentException | java.net.URISyntaxException invalid) {
            throw new IOException("The EPUB contains an invalid chapter path.", invalid);
        }
        throw new IOException("The EPUB contains an unsupported chapter location.");
    }

    private static void appendChapter(XmlPullParser xml, StringBuilder text)
            throws IOException, XmlPullParserException {
        int body = -1;
        int hidden = -1;
        for (int event; (event = next(xml, true)) != XmlPullParser.END_DOCUMENT; ) {
            if (event == XmlPullParser.START_TAG) {
                String tag = xml.getName();
                if ("body".equals(tag)) body = xml.getDepth();
                if (body < 0 || hidden >= 0) continue;
                if ("script".equals(tag) || "style".equals(tag) || "nav".equals(tag)
                        || "svg".equals(tag)) {
                    hidden = xml.getDepth();
                } else if ("br".equals(tag)) {
                    append(text, "\n");
                }
            } else if (event == XmlPullParser.END_TAG) {
                if (xml.getDepth() == body) break;
                if (hidden >= 0) {
                    if (xml.getDepth() == hidden) hidden = -1;
                } else if (body >= 0 && xml.getName().matches("p|div|h[1-6]|li|tr|section|blockquote")) {
                    append(text, "\n");
                }
            } else if ((event == XmlPullParser.TEXT || event == XmlPullParser.CDSECT)
                    && body >= 0 && hidden < 0) {
                append(text, xml.getText());
            } else if (event == XmlPullParser.ENTITY_REF && body >= 0 && hidden < 0) {
                append(text, xml.getText() == null ? " " : xml.getText());
            }
        }
    }

    private static XmlPullParser parse(ZipFile zip, String name)
            throws IOException, XmlPullParserException {
        ZipEntry entry = zip.getEntry(name);
        if (entry == null || entry.isDirectory()) throw new IOException("A required document part is missing.");
        try (InputStream input = zip.getInputStream(entry)) {
            XmlPullParser xml = XmlPullParserFactory.newInstance().newPullParser();
            xml.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, true);
            if (xml.getFeature(XmlPullParser.FEATURE_PROCESS_DOCDECL)) {
                xml.setFeature(XmlPullParser.FEATURE_PROCESS_DOCDECL, false);
            }
            xml.setInput(new ByteArrayInputStream(readLimited(input, MAX_XML)), null);
            return xml;
        }
    }

    private static int next(XmlPullParser xml) throws IOException, XmlPullParserException {
        return next(xml, false);
    }

    private static int next(XmlPullParser xml, boolean chapter) throws IOException, XmlPullParserException {
        int event;
        do {
            event = xml.nextToken();
            if (event == XmlPullParser.DOCDECL) {
                String declaration = xml.getText().trim();
                // XHTML chapter declarations are inert with document processing disabled.
                if (!chapter || !declaration.matches("(?s)html(?:\\s+[^\\[]*)?")) {
                    throw new IOException("Document type declarations are not supported.");
                }
            }
        } while (event == XmlPullParser.COMMENT || event == XmlPullParser.PROCESSING_INSTRUCTION
                || event == XmlPullParser.DOCDECL);
        return event;
    }

    private static String readerText(String raw) throws IOException {
        // Normalize smart punctuation and common accented Latin letters for the ESP32 bitmap fonts.
        String normalized = Normalizer.normalize(raw.replace("\u2026", "...")
                .replace('\u2018', '\'').replace('\u2019', '\'')
                .replace('\u201c', '"').replace('\u201d', '"')
                .replace('\u2013', '-').replace('\u2014', '-')
                .replace("\u00ad", "").replace("\ufeff", ""), Normalizer.Form.NFKD);
        StringBuilder output = new StringBuilder();
        boolean readable = false;
        for (int i = 0; i < normalized.length(); ) {
            int c = normalized.codePointAt(i);
            i += Character.charCount(c);
            int type = Character.getType(c);
            if (type == Character.NON_SPACING_MARK || type == Character.COMBINING_SPACING_MARK
                    || type == Character.ENCLOSING_MARK) continue;
            if (c == '\n' || c == '\r') {
                if (output.length() > 0 && output.charAt(output.length() - 1) == ' ') {
                    output.setLength(output.length() - 1);
                }
                if (output.length() > 0 && output.charAt(output.length() - 1) != '\n') output.append('\n');
            } else if (Character.isWhitespace(c) || Character.isSpaceChar(c)) {
                if (output.length() > 0 && !Character.isWhitespace(output.charAt(output.length() - 1))) {
                    output.append(' ');
                }
            } else if (c >= 33 && c <= 126) {
                output.append((char) c);
                readable |= Character.isLetterOrDigit(c);
            } else if (!Character.isISOControl(c)) {
                output.append('?');
            }
            if (output.length() > MAX_TEXT) throw tooLarge();
        }
        return readable ? output.toString().trim() : "";
    }

    private static void append(StringBuilder text, String fragment) throws IOException {
        if (fragment.length() > MAX_TEXT - text.length()) throw tooLarge();
        text.append(fragment);
    }

    private static byte[] readLimited(InputStream source, int limit) throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        copyLimited(source, bytes, limit);
        return bytes.toByteArray();
    }

    private static void copyLimited(InputStream input, java.io.OutputStream output, int limit)
            throws IOException {
        byte[] buffer = new byte[8192];
        int remaining = limit;
        for (int count; (count = input.read(buffer)) != -1; ) {
            if (Thread.currentThread().isInterrupted()) throw new IOException("Import cancelled.");
            if (count > remaining) throw tooLarge();
            output.write(buffer, 0, count);
            remaining -= count;
        }
    }

    private static IOException tooLarge() {
        return new IOException("This document is too large to import. Try a shorter document.");
    }
}
