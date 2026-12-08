package tn.supcom.secureproof.iam.session;

import jakarta.enterprise.context.ApplicationScoped;

import java.util.ArrayDeque;
import java.util.Deque;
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
 * TODO (phase 2): persist lock state so a restart does not reset it.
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
    private final ConcurrentHashMap<String, Long> lockedUntil = new ConcurrentHashMap<>();
    private final Deque<Long> globalFailures = new ArrayDeque<>();
    private long lastAlertAt = Long.MIN_VALUE;

    public LoginThrottle() {
        this(System::currentTimeMillis);
    }

    LoginThrottle(LongSupplier clock) {
        this.clock = clock;
    }

    /** @return seconds left on the lock, or 0 if the login may be attempted. */
    public long lockedForSeconds(String key) {
        Long until = lockedUntil.get(key);
        if (until == null) return 0;
        long remaining = until - clock.getAsLong();
        if (remaining <= 0) {
            lockedUntil.remove(key, until);
            return 0;
        }
        return (remaining + 999) / 1000;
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
                lockedUntil.put(k, now + LOCK_DURATION_MS);
                locked[0] = true;
                return null; // start counting afresh after the lock
            }
            return d;
        });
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
}
