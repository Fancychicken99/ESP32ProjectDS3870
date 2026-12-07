package edu.tntech.ds3870.rsvpreaders;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;

final class XpBatch {
    final long device;
    final long sequence;
    final int points;

    private XpBatch(long device, long sequence, int points) {
        this.device = device;
        this.sequence = sequence;
        this.points = points;
    }

    static XpBatch parse(byte[] bytes) {
        if (bytes.length != 16 || bytes[0] != 1 || bytes[1] != 1) return null;
        ByteBuffer packet = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN);
        long device = packet.getLong(2);
        long sequence = Integer.toUnsignedLong(packet.getInt(10));
        int points = Short.toUnsignedInt(packet.getShort(14));
        return device == 0 || sequence == 0 || points > 120 ? null
                : new XpBatch(device, sequence, points);
    }

    byte[] acknowledgement() {
        return ByteBuffer.allocate(13).order(ByteOrder.LITTLE_ENDIAN)
                .put((byte) 1).putLong(device).putInt((int) sequence).array();
    }
}
