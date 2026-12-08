package edu.tntech.ds3870.rsvpreaders;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;

final class ReaderProfile {
    private final int font;
    private final int size;
    private final int wpm;
    private final int focusColor;
    private final int contextMode;

    ReaderProfile(int font, int size, int wpm, int focusColor, int contextMode) {
        this.font = font;
        this.size = size;
        this.wpm = wpm;
        this.focusColor = focusColor;
        this.contextMode = contextMode;
    }

    byte[] uploadHeader(int length, int checksum, boolean includeTypography) {
        ByteBuffer header = ByteBuffer.allocate(includeTypography ? (contextMode == 0 ? 16 : 17) : 14)
                .order(ByteOrder.LITTLE_ENDIAN);
        header.put((byte) 1).putInt(length).putInt(checksum);
        putPaceAndColor(header);
        if (includeTypography) {
            header.put((byte) font).put((byte) size);
            if (contextMode != 0) header.put((byte) contextMode);
        }
        return header.array();
    }

    byte[] controlPacket() {
        ByteBuffer packet = ByteBuffer.allocate(contextMode == 0 ? 8 : 9).order(ByteOrder.LITTLE_ENDIAN);
        packet.put((byte) 4).put((byte) font).put((byte) size);
        putPaceAndColor(packet);
        if (contextMode != 0) packet.put((byte) contextMode);
        return packet.array();
    }

    private void putPaceAndColor(ByteBuffer packet) {
        packet.putShort((short) wpm)
                .put((byte) (focusColor >> 16)).put((byte) (focusColor >> 8))
                .put((byte) focusColor);
    }
}
