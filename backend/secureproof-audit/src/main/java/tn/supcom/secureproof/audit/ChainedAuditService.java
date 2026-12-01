package tn.supcom.secureproof.audit;

import jakarta.annotation.PostConstruct;
import jakarta.enterprise.context.ApplicationScoped;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.Instant;
import java.util.Collections;
import java.util.HexFormat;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.locks.ReentrantLock;

/**
 * Append-only audit log with HMAC-SHA256 chaining.
 *
 * Each entry's HMAC covers (sequenceNumber, eventType, actor, correlationId,
 * timestamp, outcome, detail, prevHmac).  Any post-write insertion, deletion,
 * or field mutation breaks the chain, which verifyChain() will detect.
 *
 * The HMAC key is generated at startup.
 * TODO: derive from Elytron Credential Store for tamper-evident persistence.
 */
@ApplicationScoped
public class ChainedAuditService {

    private static final String GENESIS_HMAC = "0".repeat(64);
    private static final String HMAC_ALGO = "HmacSHA256";

    private byte[] hmacKey;
    private final CopyOnWriteArrayList<AuditEntry> log = new CopyOnWriteArrayList<>();
    private final AtomicLong sequence = new AtomicLong(0);
    private final ReentrantLock chainLock = new ReentrantLock();
    private volatile String lastHmac = GENESIS_HMAC;

    @PostConstruct
    void init() {
        hmacKey = new byte[32];
        new SecureRandom().nextBytes(hmacKey);
    }

    public void record(AuditEventType type,
                       String actor,
                       String correlationId,
                       String outcome,
                       String detail) {
        String sanitizedDetail = LogSanitizer.sanitize(detail);
        chainLock.lock();
        try {
            long seq = sequence.incrementAndGet();
            Instant now = Instant.now();
            String prev = lastHmac;
            String hmac = computeHmac(seq, type, actor, correlationId, now, outcome, sanitizedDetail, prev);
            log.add(new AuditEntry(seq, type, actor, correlationId, now, outcome, sanitizedDetail, prev, hmac));
            lastHmac = hmac;
        } finally {
            chainLock.unlock();
        }
    }

    public boolean verifyChain() {
        List<AuditEntry> snapshot = Collections.unmodifiableList(log);
        String prev = GENESIS_HMAC;
        for (AuditEntry e : snapshot) {
            if (!e.prevHmac().equals(prev)) return false;
            String expected = computeHmac(e.sequenceNumber(), e.eventType(), e.actor(),
                    e.correlationId(), e.timestamp(), e.outcome(), e.detail(), prev);
            if (!MessageDigest.isEqual(
                    e.hmac().getBytes(StandardCharsets.UTF_8),
                    expected.getBytes(StandardCharsets.UTF_8))) {
                return false;
            }
            prev = e.hmac();
        }
        return true;
    }

    public List<AuditEntry> getLog() {
        return Collections.unmodifiableList(log);
    }

    private String computeHmac(long seq, AuditEventType type, String actor,
                                String corrId, Instant ts, String outcome,
                                String detail, String prev) {
        String data = seq + "|" + type + "|" + actor + "|" + corrId
                + "|" + ts + "|" + outcome + "|" + detail + "|" + prev;
        try {
            Mac mac = Mac.getInstance(HMAC_ALGO);
            mac.init(new SecretKeySpec(hmacKey, HMAC_ALGO));
            return HexFormat.of().formatHex(mac.doFinal(data.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception e) {
            throw new IllegalStateException("HMAC computation failed", e);
        }
    }
}
