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
        super(context, "reader-finished.db", null, 1);
    }

    @Override public void onCreate(SQLiteDatabase database) {
        database.execSQL("CREATE TABLE titles (checksum INTEGER NOT NULL, bytes INTEGER NOT NULL,"
                + " title TEXT NOT NULL, PRIMARY KEY(checksum, bytes))");
        database.execSQL("CREATE TABLE completions (checksum INTEGER NOT NULL, bytes INTEGER NOT NULL,"
                + " seconds INTEGER NOT NULL, received_at INTEGER NOT NULL, PRIMARY KEY(checksum, bytes))");
    }

    @Override public void onUpgrade(SQLiteDatabase database, int previous, int current) {
        throw new IllegalStateException("No migration for this finished-books database version");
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

    List<String> descriptions() {
        List<String> books = new ArrayList<>();
        try (Cursor cursor = getReadableDatabase().rawQuery(
                "SELECT titles.title, completions.checksum, completions.seconds FROM completions"
                + " LEFT JOIN titles USING(checksum, bytes) ORDER BY received_at DESC", null)) {
            while (cursor.moveToNext()) {
                String title = cursor.isNull(0)
                        ? String.format(Locale.ROOT, "Reader book %08x", cursor.getInt(1))
                        : cursor.getString(0);
                long seconds = cursor.getLong(2);
                books.add(title + " — " + seconds / 60 + " min " + seconds % 60 + " sec active");
            }
        }
        return books;
    }
}
