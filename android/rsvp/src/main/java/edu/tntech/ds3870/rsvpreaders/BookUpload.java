package edu.tntech.ds3870.rsvpreaders;

import android.annotation.SuppressLint;
import android.bluetooth.BluetoothGatt;
import android.bluetooth.BluetoothGattCharacteristic;
import android.bluetooth.BluetoothGattService;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;

import java.util.Arrays;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.IntConsumer;

@SuppressLint("MissingPermission")
final class BookUpload {
    static final UUID SERVICE = UUID.fromString("ac4a9f3c-6c4a-4f33-aaae-b650f17d63a0");
    private static final UUID UPLOAD = UUID.fromString("ac4a9f3c-6c4a-4f33-aaae-b650f17d63a1");
    static final int MAX_BYTES = 128 * 1024;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable timeout = () -> stop("Upload timed out. Reconnect before retrying.");
    private BluetoothGatt connection;
    private BluetoothGattCharacteristic channel;
    private byte[] book;
    private int sent;
    private boolean ending;
    private Consumer<String> status;
    private IntConsumer progress;
    private int reportedPercent;
    private boolean cancelling, aborting;
    private long startedAt;
    private int acknowledged;
    private boolean verified;
    boolean verified() { return verified; }

    long elapsedSeconds() {
        return Math.max(0, (android.os.SystemClock.elapsedRealtime() - startedAt) / 1000);
    }

    long remainingSeconds() {
        if (acknowledged == 0 || book == null) return -1;
        long elapsed = android.os.SystemClock.elapsedRealtime() - startedAt;
        return (elapsed * (book.length - acknowledged) / acknowledged + 999) / 1000;
    }

    boolean cancel() {
        if (!busy() || ending) return false;
        cancelling = true;
        status.accept("Cancelling the upload…");
        return true;
    }

    static BluetoothGattCharacteristic find(BluetoothGatt gatt) {
        BluetoothGattService service = gatt.getService(SERVICE);
        return service == null ? null : service.getCharacteristic(UPLOAD);
    }

    boolean busy() {
        return connection != null;
    }

    void start(BluetoothGatt gatt, byte[] bytes, ReaderProfile profile,
               boolean includeTypography, Consumer<String> report, IntConsumer progressReport) {
        // ReaderProfile appends the context mode for nondefault layouts.
        channel = find(gatt);
        if (channel == null || bytes.length == 0 || bytes.length > MAX_BYTES) {
            report.accept("Connect to the RSVP reader and choose a nonempty file up to 128 KiB.");
            return;
        }
        connection = gatt;
        book = bytes;
        status = report;
        progress = progressReport;
        reportedPercent = 0;
        cancelling = aborting = false;
        acknowledged = 0;
        startedAt = android.os.SystemClock.elapsedRealtime();
        verified = false;
        sent = 0;
        ending = false;
        status.accept("Sending to reader…");
        progress.accept(0);
        write(profile.uploadHeader(bytes.length, checksum(bytes), includeTypography));
    }

    static int checksum(byte[] bytes) {
        int checksum = 0x811c9dc5;
        for (byte value : bytes) {
            checksum = (checksum ^ (value & 255)) * 0x01000193;
        }
        return checksum;
    }

    private void write(byte[] bytes) {
        armTimeout();
        if (!writeWithResponse(connection, channel, bytes)) {
            stop("Could not send to reader. Try reconnecting.");
        }
    }

    @SuppressWarnings("deprecation")
    static boolean writeWithResponse(BluetoothGatt connection,
                                     BluetoothGattCharacteristic channel, byte[] bytes) {
        if (Build.VERSION.SDK_INT >= 33) {
            return connection.writeCharacteristic(channel, bytes,
                    BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT) == BluetoothGatt.GATT_SUCCESS;
        }
        channel.setWriteType(BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT);
        channel.setValue(bytes);
        return connection.writeCharacteristic(channel);
    }

    void written(BluetoothGatt gatt, BluetoothGattCharacteristic characteristic, int result) {
        if (connection != gatt || !UPLOAD.equals(characteristic.getUuid())) {
            return;
        }
        if (result != BluetoothGatt.GATT_SUCCESS) {
            stop("Reader write failed. Try again.");
            return;
        }
        if (aborting) {
            stop("Upload cancelled. The previous verified book is kept.");
            return;
        }
        if (cancelling && !ending) {
            aborting = true;
            write(new byte[]{4});
            return;
        }
        // sent includes the data write whose acknowledgement just arrived.
        acknowledged = sent;
        int percent = sent * 100 / book.length;
        if (percent != reportedPercent) {
            reportedPercent = percent;
            progress.accept(percent);
        }
        if (ending) {
            armTimeout();
            if (!connection.readCharacteristic(channel)) {
                stop("Could not verify the upload. Try again.");
            }
        } else if (sent == book.length) {
            ending = true;
            status.accept("All bytes sent. Verifying the book on the reader…");
            write(new byte[]{3});
        } else {
            int count = Math.min(19, book.length - sent);
            byte[] packet = new byte[count + 1];
            packet[0] = 2;
            System.arraycopy(book, sent, packet, 1, count);
            sent += count;
            write(packet);
        }
    }

    void read(BluetoothGatt gatt, BluetoothGattCharacteristic characteristic, byte[] value, int result) {
        if (connection == gatt && UPLOAD.equals(characteristic.getUuid())) {
            boolean accepted = result == BluetoothGatt.GATT_SUCCESS
                    && Arrays.equals(value, new byte[]{3});
            verified = accepted;
            stop(accepted ? "Book received. Tap Play when you’re ready."
                    : "Reader could not verify this book. Try a short plain-text file.");
        }
    }

    void stop(String message) {
        handler.removeCallbacks(timeout);
        connection = null;
        channel = null;
        book = null;
        progress = null;
        if (status != null) {
            Consumer<String> report = status;
            status = null;
            report.accept(message);
        }
    }

    private void armTimeout() {
        handler.removeCallbacks(timeout);
        handler.postDelayed(timeout, 8000);
    }
}
