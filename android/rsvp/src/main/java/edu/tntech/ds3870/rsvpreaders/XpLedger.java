package edu.tntech.ds3870.rsvpreaders;

import android.content.Context;
import android.database.DatabaseUtils;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;

final class XpLedger extends SQLiteOpenHelper {
    XpLedger(Context context) {
        super(context, "reader-xp.db", null, 1);
    }

    @Override public void onCreate(SQLiteDatabase database) {
        database.execSQL("CREATE TABLE xp (device INTEGER PRIMARY KEY, sequence INTEGER NOT NULL,"
                + " points INTEGER NOT NULL)");
    }

    @Override public void onUpgrade(SQLiteDatabase database, int oldVersion, int newVersion) {
        throw new IllegalStateException("No XP database migration for this version");
    }

    void save(XpBatch batch) {
        SQLiteDatabase database = getWritableDatabase();
        database.beginTransaction();
        try {
            database.execSQL("INSERT OR IGNORE INTO xp (device, sequence, points) VALUES (?, 0, 0)",
                    new Object[]{batch.device});
            database.execSQL("UPDATE xp SET sequence = ?, points = points + ?"
                            + " WHERE device = ? AND sequence < ?",
                    new Object[]{batch.sequence, batch.points, batch.device, batch.sequence});
            database.setTransactionSuccessful();
        } finally {
            database.endTransaction();
        }
    }

    long total() {
        return DatabaseUtils.longForQuery(getReadableDatabase(),
                "SELECT COALESCE(SUM(points), 0) FROM xp", null);
    }
}
