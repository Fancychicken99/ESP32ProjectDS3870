package edu.tntech.ds3870.rsvpreaders;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;

final class ReaderStatus {
    final int flags, checksum, bytes, position, activeSeconds, remainingWords, pendingXp, wpm;

    private ReaderStatus(ByteBuffer data) {
        flags = data.get(1);
        checksum = data.getInt(2);
        bytes = data.getInt(6);
        position = data.getInt(10);
        activeSeconds = data.getInt(14);
        remainingWords = data.getInt(18);
        pendingXp = Short.toUnsignedInt(data.getShort(22));
        wpm = Short.toUnsignedInt(data.getShort(26));
    }

    static ReaderStatus parse(byte[] packet) {
        if (packet == null || packet.length != 28 || packet[0] != 1) return null;
        ReaderStatus status = new ReaderStatus(ByteBuffer.wrap(packet).order(ByteOrder.LITTLE_ENDIAN));
        if (status.bytes < 0 || status.bytes > BookUpload.MAX_BYTES || status.position < 0 ||
                status.position > status.bytes || status.activeSeconds < 0 || status.remainingWords < 0 ||
                status.pendingXp > 500 || (status.flags & ~15) != 0 ||
                status.wpm < 100 || status.wpm > 700) return null;
        return status;
    }

    boolean loaded() { return (flags & 1) != 0; }
    boolean atStart() { return (flags & 12) == 12; }
    boolean finished() { return (flags & 4) != 0 && (flags & 8) == 0; }
}
