package edu.tntech.ds3870.rsvpreaders;

import android.annotation.SuppressLint;
import android.bluetooth.BluetoothGatt;
import android.bluetooth.BluetoothGattCharacteristic;
import android.bluetooth.BluetoothGattService;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.Arrays;
import java.util.UUID;
import java.util.function.Consumer;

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

    static BluetoothGattCharacteristic find(BluetoothGatt gatt) {
        BluetoothGattService service = gatt.getService(SERVICE);
        return service == null ? null : service.getCharacteristic(UPLOAD);
    }

    boolean busy() {
        return connection != null;
    }

    void start(BluetoothGatt gatt, byte[] bytes, int wpm, int color, Consumer<String> report) {
        channel = find(gatt);
        if (channel == null || bytes.length == 0 || bytes.length > MAX_BYTES) {
            report.accept("Connect to the RSVP reader and choose a nonempty file up to 128 KiB.");
            return;
        }
        connection = gatt;
        book = bytes;
        status = report;
        sent = 0;
        ending = false;
        int checksum = 0x811c9dc5;
        for (byte value : bytes) {
            checksum = (checksum ^ (value & 255)) * 0x01000193;
        }
        byte[] begin = ByteBuffer.allocate(14).order(ByteOrder.LITTLE_ENDIAN)
                .put((byte) 1).putInt(bytes.length).putInt(checksum).putShort((short) wpm)
                .put((byte) (color >> 16)).put((byte) (color >> 8)).put((byte) color).array();
        status.accept("Sending to reader…");
        write(begin);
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
        } else if (ending) {
            armTimeout();
            if (!connection.readCharacteristic(channel)) {
                stop("Could not verify the upload. Try again.");
            }
        } else if (sent == book.length) {
            ending = true;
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
            stop(accepted ? "Book received. Playback starts on the reader."
                    : "Reader could not verify this book. Try a short plain-text file.");
        }
    }

    void stop(String message) {
        handler.removeCallbacks(timeout);
        connection = null;
        channel = null;
        book = null;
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
