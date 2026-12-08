package tn.supcom.secureproof.iam.session;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HexFormat;
import java.util.OptionalLong;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.LongSupplier;

/**
 * Brute-force / credential-stuffing protection (S-01, SEC-AUTH-03, SEC-AUD-04).
 *
 * - 5 failures for the same login within 15 min lock that login for 15 min.
 * - The key is the submitted (normalised) email, whether or not the account exists,
 *   so the lock itself reveals nothing about which accounts exist.
 * - 10 failures in 5 min across all logins raise a SECURITY_ALERT (once per window).
 *
 * Locks are persisted ({@link LoginLockStore}, keyed by SHA-256 of the login): restarting
 * the server does not unlock an account under attack. The failure counters before a lock
 * stay in memory: a restart only gives an attacker at most 4 more tries per login.
 */
@ApplicationScoped
public class LoginThrottle {

    public static final int MAX_FAILURES = 5;
    public static final long FAILURE_WINDOW_MS = 15 * 60_000L;
    public static final long LOCK_DURATION_MS = 15 * 60_000L;
    public static final int ALERT_THRESHOLD = 10;
    public static final long ALERT_WINDOW_MS = 5 * 60_000L;
    private static final int MAX_TRACKED_KEYS = 100_000;

    private final LongSupplier clock;
    private final ConcurrentHashMap<String, Deque<Long>> failures = new ConcurrentHashMap<>();
    private final Deque<Long> globalFailures = new ArrayDeque<>();
    private long lastAlertAt = Long.MIN_VALUE;

    @Inject
    LoginLockStore locks;

    public LoginThrottle() {
        this.clock = System::currentTimeMillis;
    }

    LoginThrottle(LoginLockStore locks, LongSupplier clock) {
        this.locks = locks;
        this.clock = clock;
    }

    /** @return seconds left on the lock, or 0 if the login may be attempted. */
    public long lockedForSeconds(String key) {
        OptionalLong until = locks.lockedUntil(hash(key));
        if (until.isEmpty()) return 0;
        long remaining = until.getAsLong() - clock.getAsLong();
        return remaining <= 0 ? 0 : (remaining + 999) / 1000;
    }

    /** @return true if this failure just locked the login. */
    public boolean recordFailure(String key) {
        long now = clock.getAsLong();
        if (failures.size() >= MAX_TRACKED_KEYS) {
            failures.entrySet().removeIf(e -> {
                Long last = e.getValue().peekLast();
                return last == null || now - last >= FAILURE_WINDOW_MS;
            });
        }
        boolean[] locked = {false};
        failures.compute(key, (k, deque) -> {
            Deque<Long> d = deque == null ? new ArrayDeque<>() : deque;
            while (!d.isEmpty() && now - d.peekFirst() >= FAILURE_WINDOW_MS) d.pollFirst();
            d.addLast(now);
            if (d.size() >= MAX_FAILURES) {
                locked[0] = true;
                return null; // start counting afresh after the lock
            }
            return d;
        });
        if (locked[0]) {
            locks.lock(hash(key), now + LOCK_DURATION_MS);
        }
        return locked[0];
    }

    public void recordSuccess(String key) {
        failures.remove(key);
    }

    /**
     * Counts a failure for the global alert.
     * @return true when the alert threshold is crossed (at most once per alert window).
     */
    public synchronized boolean recordGlobalFailureAndCheckAlert() {
        long now = clock.getAsLong();
        while (!globalFailures.isEmpty() && now - globalFailures.peekFirst() >= ALERT_WINDOW_MS) {
            globalFailures.pollFirst();
        }
        globalFailures.addLast(now);
        if (globalFailures.size() >= ALERT_THRESHOLD
                && (lastAlertAt == Long.MIN_VALUE || now - lastAlertAt >= ALERT_WINDOW_MS)) {
            lastAlertAt = now;
            return true;
        }
        return false;
    }

    static String hash(String key) {
        try {
            byte[] d = MessageDigest.getInstance("SHA-256").digest(key.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(d);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 unavailable", e);
        }
    }
}
