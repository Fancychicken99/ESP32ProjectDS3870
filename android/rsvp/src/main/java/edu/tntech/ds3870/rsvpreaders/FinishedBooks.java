package edu.tntech.ds3870.rsvpreaders;

import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

final class FinishedBooks extends SQLiteOpenHelper {
    static final class Completion {
        final int checksum;
        final int bytes;
        final int activeSeconds;

        private Completion(int checksum, int bytes, int activeSeconds) {
            this.checksum = checksum;
            this.bytes = bytes;
            this.activeSeconds = activeSeconds;
        }

        static Completion parse(byte[] value) {
            if (value.length != 14 || value[0] != 1 || value[1] != 1) return null;
            ByteBuffer packet = ByteBuffer.wrap(value).order(ByteOrder.LITTLE_ENDIAN);
            int checksum = packet.getInt(2);
            int bytes = packet.getInt(6);
            int seconds = packet.getInt(10);
            return bytes > 0 && bytes <= BookUpload.MAX_BYTES && seconds >= 0
                    ? new Completion(checksum, bytes, seconds) : null;
        }

        static boolean empty(byte[] value) {
            return value.length == 14 && value[0] == 1 && value[1] == 2;
        }

        byte[] acknowledgement() {
            return ByteBuffer.allocate(9).order(ByteOrder.LITTLE_ENDIAN)
                    .put((byte) 1).putInt(checksum).putInt(bytes).array();
        }
    }

    FinishedBooks(Context context) {
        super(context, "reader-finished.db", null, 2);
    }

    @Override public void onCreate(SQLiteDatabase database) {
        database.execSQL("CREATE TABLE titles (checksum INTEGER NOT NULL, bytes INTEGER NOT NULL,"
                + " title TEXT NOT NULL, PRIMARY KEY(checksum, bytes))");
        database.execSQL("CREATE TABLE completions (checksum INTEGER NOT NULL, bytes INTEGER NOT NULL,"
                + " seconds INTEGER NOT NULL, received_at INTEGER NOT NULL, PRIMARY KEY(checksum, bytes))");
        createDocumentTables(database);
    }

    @Override public void onUpgrade(SQLiteDatabase database, int previous, int current) {
        if (previous < 2) createDocumentTables(database);
    }

    private static void createDocumentTables(SQLiteDatabase database) {
        database.execSQL("CREATE TABLE documents (id TEXT PRIMARY KEY NOT NULL, title TEXT NOT NULL)");
        database.execSQL("CREATE TABLE document_parts (document_id TEXT NOT NULL,"
                + " checksum INTEGER NOT NULL, bytes INTEGER NOT NULL,"
                + " PRIMARY KEY(document_id, checksum, bytes))");
    }

    void rememberDocument(String title, DocumentImport.Result document) {
        byte[] text = document.text.getBytes(java.nio.charset.StandardCharsets.US_ASCII);
        String id = BookLibrary.contentId(text);
        SQLiteDatabase database = getWritableDatabase();
        database.beginTransaction();
        try {
            database.execSQL("INSERT OR IGNORE INTO documents VALUES (?, ?)", new Object[]{id, title});
            for (String part : document.parts) {
                byte[] bytes = part.getBytes(java.nio.charset.StandardCharsets.US_ASCII);
                database.execSQL("INSERT OR IGNORE INTO document_parts VALUES (?, ?, ?)",
                        new Object[]{id, BookUpload.checksum(bytes), bytes.length});
            }
            database.setTransactionSuccessful();
        } finally {
            database.endTransaction();
        }
    }

    void rememberTitle(byte[] book, String title) {
        getWritableDatabase().execSQL("INSERT OR IGNORE INTO titles VALUES (?, ?, ?)",
                new Object[]{BookUpload.checksum(book), book.length, title});
    }

    boolean save(Completion completion) {
        SQLiteDatabase database = getWritableDatabase();
        database.beginTransaction();
        try {
            database.execSQL("INSERT OR IGNORE INTO completions VALUES (?, ?, ?, ?)",
                    new Object[]{completion.checksum, completion.bytes, completion.activeSeconds,
                            System.currentTimeMillis()});
            boolean added;
            try (Cursor result = database.rawQuery("SELECT changes()", null)) {
                added = result.moveToFirst() && result.getInt(0) == 1;
            }
            database.setTransactionSuccessful();
            return added;
        } finally {
            database.endTransaction();
        }
    }

    static final class FinishedBook {
        final String id, title;
        final long seconds, receivedAt;

        FinishedBook(String id, String title, long seconds, long receivedAt) {
            this.id = id;
            this.title = title;
            this.seconds = seconds;
            this.receivedAt = receivedAt;
        }
    }

    List<FinishedBook> books() {
        List<FinishedBook> books = new ArrayList<>();
        try (Cursor cursor = getReadableDatabase().rawQuery(
                "SELECT id, title, checksum, seconds, finished_at FROM ("
                + " SELECT printf('part-%08x-%d', c.checksum & 4294967295, c.bytes) AS id,"
                + " titles.title AS title, c.checksum AS checksum, c.seconds AS seconds,"
                + " c.received_at AS finished_at FROM completions c LEFT JOIN titles USING(checksum, bytes)"
                + " WHERE NOT EXISTS (SELECT 1 FROM document_parts p"
                + " WHERE p.checksum = c.checksum AND p.bytes = c.bytes)"
                + " UNION ALL"
                + " SELECT d.id, d.title, 0, SUM(c.seconds), MAX(c.received_at)"
                + " FROM documents d JOIN document_parts p ON p.document_id = d.id"
                + " LEFT JOIN completions c ON p.checksum = c.checksum AND p.bytes = c.bytes"
                + " GROUP BY d.id, d.title HAVING COUNT(c.bytes) = COUNT(*)"
                + ") ORDER BY finished_at DESC", null)) {
            while (cursor.moveToNext()) {
                String title = cursor.isNull(1)
                        ? String.format(Locale.ROOT, "Reader book %08x", cursor.getInt(2))
                        : cursor.getString(1);
                books.add(new FinishedBook(cursor.getString(0), title, cursor.getLong(3), cursor.getLong(4)));
            }
        }
        return books;
    }

    List<String> descriptions() {
        List<String> descriptions = new ArrayList<>();
        for (FinishedBook book : books()) {
            descriptions.add(book.title + " — " + book.seconds / 60 + " min "
                    + book.seconds % 60 + " sec active");
        }
        return descriptions;
    }
}
