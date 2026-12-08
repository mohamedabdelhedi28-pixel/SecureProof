package tn.supcom.secureproof.worker;

import java.nio.ByteBuffer;
import java.util.Optional;
import java.util.UUID;
import java.util.zip.CRC32;

/**
 * Bit layout of the hidden identifier, shared by both techniques:
 * <pre>
 *   magic (16 bits, "SP") | version (8 bits) | UUID (128 bits) | CRC-32 of the previous 19 bytes (32 bits)
 * </pre>
 * 184 bits per copy. Techniques write as many copies as their capacity allows (bounded),
 * and extraction scans every bit offset: a copy survives even if other parts of the
 * document were changed. The CRC only detects accidental damage — authenticity comes from
 * the HMAC of the UUID/hash association computed by the server, never from this payload.
 */
public final class Payload {

    public static final int BITS = 184;
    private static final int MAGIC = 0x5350; // "SP"
    private static final int VERSION = 1;
    private static final int BODY_BYTES = 2 + 1 + 16;

    private Payload() {}

    public static boolean[] encode(UUID id) {
        ByteBuffer buf = ByteBuffer.allocate(BODY_BYTES + 4);
        buf.putShort((short) MAGIC);
        buf.put((byte) VERSION);
        buf.putLong(id.getMostSignificantBits());
        buf.putLong(id.getLeastSignificantBits());
        CRC32 crc = new CRC32();
        crc.update(buf.array(), 0, BODY_BYTES);
        buf.putInt((int) crc.getValue());
        byte[] bytes = buf.array();
        boolean[] bits = new boolean[BITS];
        for (int i = 0; i < BITS; i++) {
            bits[i] = ((bytes[i / 8] >> (7 - i % 8)) & 1) == 1;
        }
        return bits;
    }

    /** First valid copy found at any offset. */
    public static Optional<UUID> decode(boolean[] bits, int length) {
        for (int offset = 0; offset + BITS <= length; offset++) {
            if (readInt(bits, offset, 16) != MAGIC) continue;
            byte[] bytes = new byte[BITS / 8];
            for (int i = 0; i < bytes.length; i++) {
                bytes[i] = (byte) readInt(bits, offset + i * 8, 8);
            }
            ByteBuffer buf = ByteBuffer.wrap(bytes);
            buf.getShort();
            int version = buf.get() & 0xff;
            long msb = buf.getLong();
            long lsb = buf.getLong();
            int storedCrc = buf.getInt();
            CRC32 crc = new CRC32();
            crc.update(bytes, 0, BODY_BYTES);
            if (version == VERSION && (int) crc.getValue() == storedCrc) {
                return Optional.of(new UUID(msb, lsb));
            }
        }
        return Optional.empty();
    }

    private static int readInt(boolean[] bits, int from, int count) {
        int v = 0;
        for (int i = 0; i < count; i++) v = (v << 1) | (bits[from + i] ? 1 : 0);
        return v;
    }
}
