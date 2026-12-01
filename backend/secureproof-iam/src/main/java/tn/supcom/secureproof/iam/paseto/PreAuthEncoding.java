package tn.supcom.secureproof.iam.paseto;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;

/**
 * PASETO v4 Pre-Authentication Encoding (PAE).
 * Binds the header, payload, and optional footer into one message
 * before signing, so a token cannot be reinterpreted under a different header.
 */
public final class PreAuthEncoding {

    private PreAuthEncoding() {}

    public static byte[] encode(byte[]... pieces) {
        int totalLen = 8;
        for (byte[] piece : pieces) {
            totalLen += 8 + piece.length;
        }
        ByteBuffer buf = ByteBuffer.allocate(totalLen).order(ByteOrder.LITTLE_ENDIAN);
        buf.putLong(pieces.length);
        for (byte[] piece : pieces) {
            buf.putLong(piece.length);
            buf.put(piece);
        }
        return buf.array();
    }
}
