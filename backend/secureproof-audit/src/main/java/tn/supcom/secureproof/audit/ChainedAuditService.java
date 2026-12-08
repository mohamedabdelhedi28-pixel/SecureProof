package tn.supcom.secureproof.audit;

import jakarta.annotation.PostConstruct;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import tn.supcom.secureproof.common.crypto.KeyLoader;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.io.ByteArrayOutputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.HexFormat;
import java.util.List;
import java.util.concurrent.locks.ReentrantLock;

/**
 * Append-only audit log with HMAC-SHA256 chaining (R-01, SEC-AUD-01/02).
 *
 * Each entry's HMAC covers every field of the entry plus the previous entry's HMAC.
 * Fields are length-prefixed before hashing, so moving characters from one field to
 * another (e.g. an actor containing a separator) always changes the HMAC.
 *
 * Entries are persisted through {@link AuditStore} (MySQL in production) and the chain
 * continues across restarts: the head is reloaded from the database on first use.
 * The HMAC key comes from {@code secureproof.audit.hmac-key} (32 bytes, base64); it must
 * stay the same across restarts, or older entries can no longer be verified.
 *
 * Values are made storable *before* hashing (unpaired surrogates replaced, length capped
 * to the column size): what is stored is exactly what was signed, so a reload never
 * reports a false "chain broken".
 */
@ApplicationScoped
public class ChainedAuditService {

    public static final String KEY_SETTING = "secureproof.audit.hmac-key";
    /** Column sizes of table audit_log. */
    static final int MAX_ACTOR = 128;
    static final int MAX_REQUEST_ID = 64;
    static final int MAX_SOURCE_IP = 64;
    static final int MAX_OUTCOME = 16;
    static final int MAX_DETAIL = 1024;

    private static final String GENESIS_HMAC = "0".repeat(64);
    private static final String HMAC_ALGO = "HmacSHA256";
    private static final int VERIFY_BATCH = 500;

    @Inject
    AuditStore store;

    private byte[] hmacKey;
    private final ReentrantLock chainLock = new ReentrantLock();
    /** Guarded by chainLock. */
    private boolean headLoaded;
    private long sequence;
    private String lastHmac;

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

    /** For tests outside the container. */
    void init(byte[] key, AuditStore auditStore) {
        init(key);
        this.store = auditStore;
    }

    /** Kept for callers that have no client IP (background jobs, tests). */
    public void record(AuditEventType type, String actor, String correlationId,
                       String outcome, String detail) {
        record(type, new AuditContext(actor, correlationId, null), outcome, detail);
    }

    /**
     * Fails closed: if the entry cannot be stored, the exception propagates and the
     * request fails, rather than an action happening without a trace.
     */
    public void record(AuditEventType type, AuditContext ctx, String outcome, String detail) {
        AuditContext c = ctx == null ? AuditContext.system() : ctx;
        String actor = clean(c.actor(), MAX_ACTOR);
        String requestId = clean(c.requestId(), MAX_REQUEST_ID);
        String sourceIp = clean(c.sourceIp(), MAX_SOURCE_IP);
        String safeOutcome = clean(outcome, MAX_OUTCOME);
        String safeDetail = clean(detail, MAX_DETAIL);

        chainLock.lock();
        try {
            loadHeadIfNeeded();
            long seq = sequence + 1;
            // the database keeps microseconds: same value, hence same HMAC, after a reload
            Instant now = Instant.now().truncatedTo(ChronoUnit.MICROS);
            String hmac = computeHmac(seq, type, actor, requestId, sourceIp, now, safeOutcome, safeDetail, lastHmac);
            try {
                store.append(new AuditEntry(seq, type, actor, requestId, sourceIp, now,
                        safeOutcome, safeDetail, lastHmac, hmac));
            } catch (RuntimeException e) {
                // e.g. another node took this sequence number: re-read the head next time
                headLoaded = false;
                throw e;
            }
            sequence = seq;
            lastHmac = hmac;
        } finally {
            chainLock.unlock();
        }
    }

    /**
     * Re-reads the whole log from the store, in batches, and checks sequence continuity,
     * links and HMACs.
     */
    public boolean verifyChain() {
        String prev = GENESIS_HMAC;
        long expectedSeq = 1;
        while (true) {
            List<AuditEntry> batch = store.range(expectedSeq, VERIFY_BATCH);
            for (AuditEntry e : batch) {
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
            if (batch.size() < VERIFY_BATCH) return true;
        }
    }

    /** Sequence number and HMAC of the last entry: the value to anchor externally. */
    public ChainHead head() {
        chainLock.lock();
        try {
            loadHeadIfNeeded();
            return new ChainHead(sequence, lastHmac);
        } finally {
            chainLock.unlock();
        }
    }

    /** Newest first. */
    public List<AuditEntry> latest(int limit, int offset) {
        return store.latest(limit, offset);
    }

    public long count() {
        return store.count();
    }

    /** Matching entries, newest first (EF-19). */
    public List<AuditEntry> search(AuditQuery query, int limit, int offset) {
        return store.search(query, limit, offset);
    }

    public long count(AuditQuery query) {
        return store.count(query);
    }

    public record ChainHead(long sequenceNumber, String hmac) {}

    private void loadHeadIfNeeded() {
        if (headLoaded) return;
        var last = store.last();
        sequence = last.map(AuditEntry::sequenceNumber).orElse(0L);
        lastHmac = last.map(AuditEntry::hmac).orElse(GENESIS_HMAC);
        headLoaded = true;
    }

    /** Sanitised (CRLF, secrets), valid UTF-16 and at most {@code max} characters. */
    static String clean(String value, int max) {
        String s = LogSanitizer.sanitize(value);
        StringBuilder out = new StringBuilder(Math.min(s.length(), max));
        for (int i = 0; i < s.length() && out.length() < max; i++) {
            char ch = s.charAt(i);
            if (Character.isHighSurrogate(ch) && i + 1 < s.length() && Character.isLowSurrogate(s.charAt(i + 1))) {
                if (out.length() + 2 > max) break; // never cut a character in half
                out.append(ch).append(s.charAt(++i));
            } else if (Character.isSurrogate(ch)) {
                out.append('�'); // unpaired: not storable as UTF-8
            } else {
                out.append(ch);
            }
        }
        return out.toString();
    }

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
