package tn.supcom.secureproof.audit;

import jakarta.annotation.PostConstruct;
import jakarta.enterprise.context.ApplicationScoped;
import tn.supcom.secureproof.common.crypto.KeyLoader;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.io.ByteArrayOutputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.Collections;
import java.util.HexFormat;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.locks.ReentrantLock;

/**
 * Append-only audit log with HMAC-SHA256 chaining (R-01, SEC-AUD-01/02).
 *
 * Each entry's HMAC covers every field of the entry plus the previous entry's HMAC.
 * Fields are length-prefixed before hashing, so moving characters from one field to
 * another (e.g. an actor containing a separator) always changes the HMAC.
 *
 * The HMAC key comes from {@code secureproof.audit.hmac-key} (32 bytes, base64), so the
 * chain stays verifiable across restarts. In dev mode an ephemeral key may be used.
 *
 * TODO (phase 2): persist entries in the database and anchor {@link #head()} daily
 * in an independent location (SEC-AUD-06).
 */
@ApplicationScoped
public class ChainedAuditService {

    public static final String KEY_SETTING = "secureproof.audit.hmac-key";
    private static final String GENESIS_HMAC = "0".repeat(64);
    private static final String HMAC_ALGO = "HmacSHA256";

    private byte[] hmacKey;
    private final CopyOnWriteArrayList<AuditEntry> log = new CopyOnWriteArrayList<>();
    private final ReentrantLock chainLock = new ReentrantLock();
    private long sequence = 0;
    private String lastHmac = GENESIS_HMAC;

    @PostConstruct
    void init() {
        init(KeyLoader.load(KEY_SETTING, 32));
    }

    void init(byte[] key) {
        if (key == null || key.length < 32) {
            throw new IllegalArgumentException("Audit HMAC key must be at least 32 bytes");
        }
        this.hmacKey = key.clone();
    }

    /** Kept for callers that have no client IP (background jobs, tests). */
    public void record(AuditEventType type, String actor, String correlationId,
                       String outcome, String detail) {
        record(type, new AuditContext(actor, correlationId, null), outcome, detail);
    }

    public void record(AuditEventType type, AuditContext ctx, String outcome, String detail) {
        AuditContext c = ctx == null ? AuditContext.system() : ctx;
        String actor = LogSanitizer.sanitize(c.actor());
        String requestId = LogSanitizer.sanitize(c.requestId());
        String sourceIp = LogSanitizer.sanitize(c.sourceIp());
        String safeOutcome = LogSanitizer.sanitize(outcome);
        String safeDetail = LogSanitizer.sanitize(detail);

        chainLock.lock();
        try {
            long seq = ++sequence;
            Instant now = Instant.now();
            String prev = lastHmac;
            String hmac = computeHmac(seq, type, actor, requestId, sourceIp, now, safeOutcome, safeDetail, prev);
            log.add(new AuditEntry(seq, type, actor, requestId, sourceIp, now, safeOutcome, safeDetail, prev, hmac));
            lastHmac = hmac;
        } finally {
            chainLock.unlock();
        }
    }

    public boolean verifyChain() {
        String prev = GENESIS_HMAC;
        long expectedSeq = 1;
        for (AuditEntry e : List.copyOf(log)) {
            if (e.sequenceNumber() != expectedSeq++) return false;
            if (!e.prevHmac().equals(prev)) return false;
            String expected = computeHmac(e.sequenceNumber(), e.eventType(), e.actor(), e.correlationId(),
                    e.sourceIp(), e.timestamp(), e.outcome(), e.detail(), prev);
            if (!MessageDigest.isEqual(
                    e.hmac().getBytes(StandardCharsets.UTF_8),
                    expected.getBytes(StandardCharsets.UTF_8))) {
                return false;
            }
            prev = e.hmac();
        }
        return true;
    }

    /** Sequence number and HMAC of the last entry: the value to anchor externally. */
    public ChainHead head() {
        chainLock.lock();
        try {
            return new ChainHead(sequence, lastHmac);
        } finally {
            chainLock.unlock();
        }
    }

    public List<AuditEntry> getLog() {
        return Collections.unmodifiableList(log);
    }

    public record ChainHead(long sequenceNumber, String hmac) {}

    private String computeHmac(long seq, AuditEventType type, String actor, String requestId,
                               String sourceIp, Instant ts, String outcome, String detail, String prev) {
        try {
            Mac mac = Mac.getInstance(HMAC_ALGO);
            mac.init(new SecretKeySpec(hmacKey, HMAC_ALGO));
            byte[] data = lengthPrefixed(Long.toString(seq), type.name(), actor, requestId, sourceIp,
                    ts.toString(), outcome, detail, prev);
            return HexFormat.of().formatHex(mac.doFinal(data));
        } catch (Exception e) {
            throw new IllegalStateException("HMAC computation failed", e);
        }
    }

    /** Same idea as PASETO PAE: count, then (length, bytes) for each field, little-endian. */
    static byte[] lengthPrefixed(String... fields) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        out.writeBytes(le64(fields.length));
        for (String f : fields) {
            byte[] b = (f == null ? "" : f).getBytes(StandardCharsets.UTF_8);
            out.writeBytes(le64(b.length));
            out.writeBytes(b);
        }
        return out.toByteArray();
    }

    private static byte[] le64(long v) {
        return ByteBuffer.allocate(8).order(ByteOrder.LITTLE_ENDIAN).putLong(v).array();
    }
}
