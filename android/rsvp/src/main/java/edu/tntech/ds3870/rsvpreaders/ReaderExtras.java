package edu.tntech.ds3870.rsvpreaders;

import android.app.AlertDialog;
import android.bluetooth.BluetoothGatt;
import android.bluetooth.BluetoothGattCharacteristic;
import android.bluetooth.BluetoothGattService;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.Spinner;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

final class ReaderExtras {
    static final UUID STATUS = UUID.fromString("ac4a9f3c-6c4a-4f33-aaae-b650f17d63a8");
    private static final Pattern PART = Pattern.compile("^(.*) · Part (\\d+) of (\\d+)$");
    private static final String[] PROFILE_KEYS = {
            "reader_font", "reader_size", "reader_context", "pace", "focus",
            "reader_countdown", "reader_chapter"
    };
    private final MainActivity app;
    private BluetoothGattCharacteristic characteristic;
    private TextView info;
    private TextView hint;
    private Button cancel, nextPart;
    private Button reconnect, refresh, saveMark, marks, recap;
    private Spinner countdown, chapter;
    private ReaderStatus status;
    private Runnable afterRead;
    private Integer selectedChecksum;
    private long selectedBytes;
    private boolean polling;
    private boolean timingPending;
    private ReaderStatus sessionStart;
    private Long sessionXpBalance;
    private final Runnable poll = new Runnable() {
        @Override public void run() {
            if (!polling) return;
            if (app.gatt != null && characteristic != null && !app.controlBusy && !app.upload.busy()) {
                requestInfo(null);
            }
            app.controlHandler.postDelayed(this, 5000);
        }
    };

    ReaderExtras(MainActivity app) { this.app = app; }

    private Button action(LinearLayout parent, String text, Runnable action) {
        Button button = app.btn(text);
        button.setOnClickListener(view -> action.run());
        parent.addView(button);
        return button;
    }

    void addConnection(LinearLayout parent) {
        reconnect = action(parent, "Connect to my reader", () -> {
            String address = app.prefs().getString("last_reader", "");
            if (address.isEmpty()) {
                app.scan();
            } else if (app.a == null || !app.allowed() || !app.a.isEnabled()) {
                app.scan();
            } else {
                try {
                    app.connect(app.a.getRemoteDevice(address));
                } catch (IllegalArgumentException | SecurityException error) {
                    app.connection.setText("Find nearby readers to choose your reader again.");
                }
            }
        });
    }

    void addLibrary(LinearLayout parent) {
        Button toggle = app.btn("More reading tools ▾");
        parent.addView(toggle);
        LinearLayout tools = new LinearLayout(app);
        tools.setOrientation(LinearLayout.VERTICAL);
        tools.setVisibility(android.view.View.GONE);
        parent.addView(tools);
        toggle.setContentDescription("More reading tools, collapsed");
        toggle.setOnClickListener(view -> {
            boolean expand = tools.getVisibility() != android.view.View.VISIBLE;
            tools.setVisibility(expand ? android.view.View.VISIBLE : android.view.View.GONE);
            toggle.setText(expand ? "Fewer reading tools ▴" : "More reading tools ▾");
            toggle.setContentDescription("More reading tools, " + (expand ? "expanded" : "collapsed"));
        });
        parent.removeView(app.readBook);
        tools.addView(app.readBook);
        nextPart = action(tools, "Send next part", this::sendNextPart);
        refresh = action(tools, "Refresh reader progress", () -> requestInfo(null));
        saveMark = action(tools, "Save a bookmark", () -> requestInfo(this::saveBookmark));
        marks = action(tools, "Bookmarks", this::showBookmarks);
        recap = action(tools, "Session recap", () -> requestInfo(this::showRecap));
    }

    void addLibraryStatus(LinearLayout parent) {
        hint = app.txt(parent, "", 13, MainActivity.MUTED, false);
        info = app.txt(parent, "Connect to see your place and time remaining.", 13, MainActivity.MUTED, false);
        cancel = action(parent, "Cancel upload", () -> {
            if (!app.upload.cancel()) app.uploadStatus.setText("The book is already being verified. Wait for the result.");
        });
        cancel.setVisibility(android.view.View.GONE);
    }

    void addProfile(LinearLayout parent) {
        countdown = app.addProfilePicker(parent, "Play countdown",
                new String[]{"Off", "1 second", "2 seconds", "3 seconds"}, "reader_countdown", 3);
        chapter = app.addProfilePicker(parent, "Chapter reminder",
                new String[]{"Off", "1 second", "2 seconds", "3 seconds"}, "reader_chapter", 1);
        action(parent, "Saved profiles", () -> new AlertDialog.Builder(app)
                .setTitle("Saved profiles")
                .setItems(new String[]{"Choose a profile", "Save current profile"}, (dialog, index) -> {
                    if (index == 0) chooseProfile(); else saveProfile();
                }).setNegativeButton("Cancel", null).show());
        app.updateReaderButtons();
    }

    void applyTiming() {
        if (app.control == null || app.controlBusy || app.upload.busy()) return;
        timingPending = true;
        app.sendReaderCommand(new byte[]{9, (byte) countdown.getSelectedItemPosition(),
                (byte) chapter.getSelectedItemPosition()}, app.profileStatus);
    }

    void profileResponse(boolean accepted) {
        if (timingPending) {
            timingPending = false;
        } else if (accepted) {
            applyTiming();
        }
    }

    void uploadProgress(int percent) {
        long remaining = app.upload.remainingSeconds();
        app.uploadPercent.setText(percent + "% transferred · "
                + duration(app.upload.elapsedSeconds()) + " elapsed"
                + (remaining < 0 ? "" : " · about " + duration(remaining) + " left"));
    }

    void selected() {
        selectedChecksum = null;
        if (app.selectedBook == null) return;
        selectedBytes = app.selectedBook.file.length();
        if (selectedBytes <= 0 || selectedBytes > BookUpload.MAX_BYTES) return;
        try {
            selectedChecksum = BookUpload.checksum(Files.readAllBytes(app.selectedBook.file.toPath()));
        } catch (IOException ignored) {
            // The normal upload path reports a missing or unreadable file.
        }
        app.prefs().edit().putLong("recent_" + app.selectedBook.id, System.currentTimeMillis()).apply();
    }

    private boolean matches() {
        return status != null && status.loaded() && selectedChecksum != null &&
                status.checksum == selectedChecksum && status.bytes == selectedBytes;
    }

    boolean hasLoadedBook() {
        return characteristic == null ? app.control != null : status != null && status.loaded();
    }

    void update(boolean idle) {
        if (hint == null) return;
        if (app.upload.busy()) hint.setText("Keep the reader nearby until verification finishes.");
        else if (app.gatt == null || BookUpload.find(app.gatt) == null) hint.setText("Connect your reader to upload.");
        else if (app.selectedBook == null) hint.setText("Choose a book from your library first.");
        else if (app.controlBusy) hint.setText("Wait for the current reader request to finish.");
        else hint.setText("Ready to upload. The book waits for Play after transfer.");
        cancel.setEnabled(app.upload.busy());
        cancel.setVisibility(app.upload.busy() ? android.view.View.VISIBLE : android.view.View.GONE);
        MainActivity.available(nextPart, matches() && status.finished() && findNextPart() != null, idle);
        MainActivity.available(reconnect, app.gatt == null, true);
        MainActivity.available(refresh, characteristic != null, idle);
        MainActivity.available(saveMark, matches() && !status.finished(), idle);
        MainActivity.available(marks, bookmarks().length() > 0, true);
        MainActivity.available(recap, characteristic != null && hasLoadedBook(), idle);
    }

    void connected(BluetoothGattService service) {
        characteristic = service == null ? null : service.getCharacteristic(STATUS);
        status = null;
        requestInfo(null);
    }

    void close() {
        characteristic = null;
        status = null;
        afterRead = null;
        timingPending = false;
        sessionStart = null;
        sessionXpBalance = null;
        if (info != null) info.setText("Connect to see your place and time remaining.");
    }

    void startPolling() {
        polling = true;
        app.controlHandler.removeCallbacks(poll);
        app.controlHandler.postDelayed(poll, 5000);
    }

    void stopPolling() {
        polling = false;
        app.controlHandler.removeCallbacks(poll);
    }

    void requestInfo(Runnable action) {
        if (app.gatt == null || characteristic == null) {
            info.setText("Connect with the updated reader firmware to use progress and bookmarks.");
            return;
        }
        if (app.controlBusy || app.upload.busy()) {
            if (action != null) info.setText("Wait for the current transfer or request to finish.");
            return;
        }
        afterRead = action;
        app.commandStatus = info;
        app.controlBusy = true;
        app.updateReaderButtons();
        if (app.gatt.readCharacteristic(characteristic)) {
            app.controlHandler.postDelayed(app.controlTimeout, 8000);
        } else {
            afterRead = null;
            app.finishPlaybackCommand("Could not read your place. Reconnect and try again.");
        }
    }

    boolean receive(BluetoothGatt gatt, BluetoothGattCharacteristic c, byte[] packet, int result) {
        if (gatt != app.gatt || !STATUS.equals(c.getUuid()) || !app.controlBusy) return false;
        ReaderStatus previous = status;
        status = result == BluetoothGatt.GATT_SUCCESS ? ReaderStatus.parse(packet) : null;
        Runnable action = afterRead;
        afterRead = null;
        if (status == null) app.finishPlaybackCommand("Could not read reader progress.");
        else if (!status.loaded()) app.finishPlaybackCommand("Upload a book to start reading.");
        else {
            if (sessionStart == null || sessionStart.checksum != status.checksum ||
                    sessionStart.bytes != status.bytes || status.activeSeconds < sessionStart.activeSeconds) {
                sessionStart = status;
                sessionXpBalance = xpBalance();
            }
            long seconds = (status.remainingWords * 60L + status.wpm - 1) / status.wpm;
            app.finishPlaybackCommand((status.finished() ? "Book finished" : status.atStart() ? "Start of book"
                    : "About " + duration(seconds) + " remaining")
                    + " · " + status.pendingXp + " pending XP");
            if (action != null) action.run();
            else if (previous != null && previous.checksum == status.checksum &&
                    previous.bytes == status.bytes && !previous.finished() && status.finished()) showRecap();
        }
        return true;
    }

    private static String duration(long seconds) {
        return seconds / 60 + "m " + seconds % 60 + "s";
    }

    private static String groupName(String title) {
        Matcher match = PART.matcher(title);
        return match.matches() ? match.group(1) : title;
    }

    void showLibrary() {
        List<BookLibrary.Entry> books = app.library.entries();
        books.sort(Comparator.comparingLong((BookLibrary.Entry b) ->
                app.prefs().getLong("recent_" + b.id, 0)).reversed());
        Map<String, List<BookLibrary.Entry>> groups = new LinkedHashMap<>();
        for (BookLibrary.Entry book : books) {
            groups.computeIfAbsent(groupName(book.title), name -> new ArrayList<>()).add(book);
        }
        List<String> names = new ArrayList<>(groups.keySet());
        String[] labels = new String[names.size()];
        for (int i = 0; i < labels.length; i++) {
            int count = groups.get(names.get(i)).size();
            labels[i] = names.get(i) + (count > 1 ? " · " + count + " saved parts" : "");
        }
        new AlertDialog.Builder(app).setTitle("Library").setItems(labels, (dialog, index) -> {
            List<BookLibrary.Entry> parts = groups.get(names.get(index));
            parts.sort(Comparator.comparingInt(book -> partNumber(book.title)));
            if (parts.size() == 1) app.selectBook(parts.get(0));
            else new AlertDialog.Builder(app).setTitle(names.get(index))
                    .setItems(parts.stream().map(book -> book.title).toArray(String[]::new),
                            (choice, part) -> app.selectBook(parts.get(part)))
                    .setNegativeButton("Cancel", null).show();
        }).setNegativeButton("Cancel", null).show();
    }

    private BookLibrary.Entry findNextPart() {
        if (app.selectedBook == null) return null;
        Matcher selected = PART.matcher(app.selectedBook.title);
        if (!selected.matches()) return null;
        int next = Integer.parseInt(selected.group(2)) + 1;
        for (BookLibrary.Entry book : app.library.entries()) {
            Matcher match = PART.matcher(book.title);
            if (match.matches() && match.group(1).equals(selected.group(1)) &&
                    Integer.parseInt(match.group(2)) == next &&
                    match.group(3).equals(selected.group(3))) return book;
        }
        return null;
    }

    private static int partNumber(String title) {
        Matcher match = PART.matcher(title);
        if (!match.matches()) return 0;
        try { return Integer.parseInt(match.group(2)); }
        catch (NumberFormatException error) { return 0; }
    }

    private void sendNextPart() {
        if (!matches() || !status.finished()) return;
        BookLibrary.Entry next = findNextPart();
        if (next == null) return;
        app.selectBook(next);
        app.sendSelectedBook();
    }

    private JSONArray bookmarks() {
        try { return new JSONArray(app.prefs().getString("reader_bookmarks", "[]")); }
        catch (JSONException error) { return new JSONArray(); }
    }

    private void saveBookmark() {
        if (!matches()) {
            info.setText("Select the book currently loaded on your reader before bookmarking it.");
            return;
        }
        ReaderStatus place = status;
        BookLibrary.Entry book = app.selectedBook;
        EditText note = new EditText(app);
        note.setHint("Optional bookmark note");
        note.setMaxLines(3);
        new AlertDialog.Builder(app).setTitle("Bookmark this word").setView(note)
                .setNegativeButton("Cancel", null).setPositiveButton("Save", (dialog, which) -> {
                    JSONArray all = bookmarks();
                    if (all.length() >= 200) { info.setText("You have 200 bookmarks. Remove one before saving another."); return; }
                    try {
                        String text = note.getText().toString();
                        if (text.length() > 200) text = text.substring(0, 200);
                        all.put(new JSONObject().put("book", book.id).put("title", book.title)
                                .put("checksum", place.checksum).put("bytes", place.bytes)
                                .put("position", place.position).put("note", text));
                        app.prefs().edit().putString("reader_bookmarks", all.toString()).apply();
                        info.setText("Bookmark saved on this phone.");
                        app.updateReaderButtons();
                    } catch (JSONException error) { info.setText("Could not save the bookmark."); }
                }).show();
    }

    private void showBookmarks() {
        JSONArray all = bookmarks();
        if (all.length() == 0) {
            new AlertDialog.Builder(app).setMessage("No bookmarks yet. Save one while a book is on the reader.")
                    .setPositiveButton("Close", null).show();
            return;
        }
        String[] labels = new String[all.length()];
        for (int i = 0; i < all.length(); i++) {
            JSONObject mark = all.optJSONObject(i);
            labels[i] = mark == null ? "Unavailable bookmark" : mark.optString("title") + " · " + mark.optString("note");
        }
        new AlertDialog.Builder(app).setTitle("Bookmarks").setItems(labels, (dialog, index) -> {
            JSONObject mark = all.optJSONObject(index);
            if (mark == null) return;
            new AlertDialog.Builder(app).setTitle(labels[index])
                    .setPositiveButton("Go to word", (choice, which) -> requestInfo(() -> {
                        if (status == null || status.checksum != mark.optInt("checksum") ||
                                status.bytes != mark.optInt("bytes")) {
                            info.setText("Upload this bookmark’s book first, then return to Bookmarks.");
                            return;
                        }
                        byte[] seek = ByteBuffer.allocate(13).order(ByteOrder.LITTLE_ENDIAN)
                                .put((byte) 8).putInt(status.checksum).putInt(status.bytes)
                                .putInt(mark.optInt("position")).array();
                        app.sendReaderCommand(seek, app.playbackStatus);
                    }))
                    .setNeutralButton("Delete", (choice, which) -> {
                        all.remove(index);
                        app.prefs().edit().putString("reader_bookmarks", all.toString()).apply();
                        app.updateReaderButtons();
                    }).setNegativeButton("Cancel", null).show();
        }).setNegativeButton("Close", null).show();
    }

    private void showRecap() {
        if (status == null || !status.loaded()) return;
        ReaderStatus start = sessionStart == null ? status : sessionStart;
        int words = Math.max(0, start.remainingWords - status.remainingWords);
        Long balance = xpBalance();
        String xp = balance != null && sessionXpBalance != null
                ? Math.max(0, balance - sessionXpBalance) + " XP earned"
                : "Session XP unavailable";
        new AlertDialog.Builder(app).setTitle("Session recap")
                .setMessage("Since connecting to this book\n"
                        + duration(Math.max(0, status.activeSeconds - start.activeSeconds)) + " active reading"
                        + "\n" + words + " net words advanced (about " + words / 250 + " pages)"
                        + "\n" + xp + "\n" + status.pendingXp + " XP waiting for handoff"
                        + "\nSync reading XP and finished books to grow your companion.")
                .setPositiveButton("Close", null).show();
    }

    private Long xpBalance() {
        try { return app.xpLedger.total() + status.pendingXp; }
        catch (android.database.SQLException error) { return null; }
    }

    private JSONObject profiles() {
        try { return new JSONObject(app.prefs().getString("named_profiles", "{}")); }
        catch (JSONException error) { return new JSONObject(); }
    }

    private void saveProfile() {
        EditText name = new EditText(app);
        name.setHint("Profile name");
        new AlertDialog.Builder(app).setTitle("Save reading profile").setView(name)
                .setNegativeButton("Cancel", null).setPositiveButton("Save", (dialog, which) -> {
                    String label = name.getText().toString().trim();
                    if (label.isEmpty() || label.length() > 64) { info.setText("Use a profile name between 1 and 64 characters."); return; }
                    JSONObject all = profiles();
                    if (!all.has(label) && all.length() >= 30) { info.setText("Save up to 30 named profiles."); return; }
                    JSONObject profile = new JSONObject();
                    try {
                        int[] values = {app.fontPicker.getSelectedItemPosition(), app.sizePicker.getSelectedItemPosition(),
                                app.contextPicker.getSelectedItemPosition(), app.currentWpm(), app.focusColor,
                                countdown.getSelectedItemPosition(), chapter.getSelectedItemPosition()};
                        for (int i = 0; i < PROFILE_KEYS.length; i++) {
                            profile.put(PROFILE_KEYS[i], values[i]);
                        }
                        all.put(label, profile);
                        app.prefs().edit().putString("named_profiles", all.toString()).apply();
                        app.profileStatus.setText("Saved profile " + label + ".");
                    } catch (JSONException error) { app.profileStatus.setText("Could not save the profile."); }
                }).show();
    }

    private void chooseProfile() {
        JSONObject all = profiles();
        List<String> names = new ArrayList<>();
        names.add("Comfortable");
        names.add("Fast");
        names.add("Context while paused");
        all.keys().forEachRemaining(names::add);
        new AlertDialog.Builder(app).setTitle("Reading profiles")
                .setItems(names.toArray(new String[0]), (dialog, index) -> {
                    JSONObject profile = index < 3 ? new JSONObject() : all.optJSONObject(names.get(index));
                    if (profile == null) return;
                    int pace = index == 0 ? 200 : index == 1 ? 450 : 300;
                    int context = index == 2 ? 4 : 0;
                    app.pace.setProgress(Math.max(0, Math.min(24, (profile.optInt("pace", pace) - 100) / 25)));
                    app.fontPicker.setSelection(clamp(profile.optInt("reader_font", 3), 4));
                    app.sizePicker.setSelection(clamp(profile.optInt("reader_size", index == 0 ? 2 : 1), 2));
                    app.contextPicker.setSelection(clamp(profile.optInt("reader_context", context), 4));
                    countdown.setSelection(clamp(profile.optInt("reader_countdown", 3), 3));
                    chapter.setSelection(clamp(profile.optInt("reader_chapter", 1), 3));
                    app.focusColor = profile.optInt("focus", MainActivity.RED);
                    app.prefs().edit().putInt("focus", app.focusColor).apply();
                    app.updateSwatches();
                    app.profileStatus.setText("Selected " + names.get(index) + ". Apply profile to reader when ready.");
                }).setNegativeButton("Cancel", null).show();
    }

    private static int clamp(int value, int max) { return Math.max(0, Math.min(max, value)); }
}
