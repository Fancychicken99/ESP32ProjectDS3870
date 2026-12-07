package edu.tntech.ds3870.rsvpreaders;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

final class BookLibrary {
    static final class Entry {
        final String id;
        final String title;
        final File file;

        Entry(File folder, String title) {
            this.id = folder.getName();
            this.title = title;
            this.file = new File(folder, "story.txt");
        }
    }

    private final File root;

    BookLibrary(File filesDir) {
        root = new File(filesDir, "library");
    }

    List<Entry> entries() {
        List<Entry> books = new ArrayList<>();
        File[] folders = root.listFiles(file -> file.isDirectory()
                && file.getName().matches("[0-9a-f]{64}"));
        if (folders != null) {
            for (File folder : folders) {
                try {
                    books.add(readEntry(folder));
                } catch (IOException ignored) {
                    // An unreadable entry should not hide the rest of the library.
                }
            }
        }
        books.sort(Comparator.comparing((Entry book) -> book.title, String.CASE_INSENSITIVE_ORDER)
                .thenComparing(book -> book.id));
        return books;
    }

    Entry importBook(InputStream source, String title) throws IOException {
        ByteArrayOutputStream contents = new ByteArrayOutputStream();
        byte[] buffer = new byte[8192];
        for (int count; (count = source.read(buffer)) != -1; ) {
            if (count > BookUpload.MAX_BYTES - contents.size()) {
                throw new IOException("The reader accepts text files up to 128 KiB.");
            }
            contents.write(buffer, 0, count);
        }
        byte[] bytes = contents.toByteArray();
        if (new String(bytes, StandardCharsets.UTF_8).trim().isEmpty()) {
            throw new IOException("Choose a text file that contains a story.");
        }
        if (!root.isDirectory() && !root.mkdirs()) {
            throw new IOException("Could not open the book library.");
        }
        File destination = new File(root, contentId(bytes));
        if (destination.isDirectory()) {
            return readEntry(destination);
        }

        File staging = Files.createTempDirectory(root.toPath(), ".import-").toFile();
        Entry book = new Entry(staging, title);
        File label = new File(staging, "title.txt");
        try {
            Files.write(book.file.toPath(), bytes);
            Files.write(label.toPath(), title.getBytes(StandardCharsets.UTF_8));
            Files.move(staging.toPath(), destination.toPath());
            return new Entry(destination, title);
        } finally {
            // Only staging files can remain after a failed import.
            book.file.delete();
            label.delete();
            staging.delete();
        }
    }

    private static Entry readEntry(File folder) throws IOException {
        String title = new String(Files.readAllBytes(new File(folder, "title.txt").toPath()),
                StandardCharsets.UTF_8);
        Entry book = new Entry(folder, title);
        if (!book.file.isFile() || book.file.length() < 1
                || book.file.length() > BookUpload.MAX_BYTES) {
            throw new IOException("The saved book is unavailable.");
        }
        return book;
    }

    private static String contentId(byte[] bytes) {
        try {
            StringBuilder id = new StringBuilder(64);
            for (byte value : MessageDigest.getInstance("SHA-256").digest(bytes)) {
                id.append(Character.forDigit((value >>> 4) & 15, 16));
                id.append(Character.forDigit(value & 15, 16));
            }
            return id.toString();
        } catch (NoSuchAlgorithmException impossible) {
            throw new AssertionError(impossible);
        }
    }
}
