package tn.supcom.secureproof.common.ratelimit;

import java.util.concurrent.ConcurrentHashMap;
import java.util.function.LongSupplier;

/**
 * Thread-safe fixed-window rate limiter keyed by an arbitrary string (IP, user id...).
 *
 * Used for D-02 / SEC-RES-01: 100 requests/min/IP and 5 imports/min/user.
 * The number of tracked keys is bounded so that the limiter itself cannot be used
 * to exhaust memory with random keys.
 */
public final class FixedWindowRateLimiter {

    private record Window(long startMillis, int count) {}

    private final int limit;
    private final long windowMillis;
    private final int maxTrackedKeys;
    private final LongSupplier clock;
    private final ConcurrentHashMap<String, Window> windows = new ConcurrentHashMap<>();

    public FixedWindowRateLimiter(int limit, long windowMillis) {
        this(limit, windowMillis, 100_000, System::currentTimeMillis);
    }

    public FixedWindowRateLimiter(int limit, long windowMillis, int maxTrackedKeys, LongSupplier clock) {
        if (limit <= 0 || windowMillis <= 0 || maxTrackedKeys <= 0) {
            throw new IllegalArgumentException("limit, window and maxTrackedKeys must be positive");
        }
        this.limit = limit;
        this.windowMillis = windowMillis;
        this.maxTrackedKeys = maxTrackedKeys;
        this.clock = clock;
    }

    /**
     * Records one request for {@code key}.
     *
     * @return 0 if the request is allowed, otherwise the number of seconds to wait.
     */
    public long tryAcquire(String key) {
        long now = clock.getAsLong();
        if (windows.size() >= maxTrackedKeys && !windows.containsKey(key)) {
            evictExpired(now);
        }
        Window w = windows.compute(key, (k, current) -> {
            if (current == null || now - current.startMillis() >= windowMillis) {
                return new Window(now, 1);
            }
            return new Window(current.startMillis(), current.count() + 1);
        });
        if (w.count() <= limit) {
            return 0;
        }
        long remainingMillis = w.startMillis() + windowMillis - now;
        return Math.max(1, (remainingMillis + 999) / 1000);
    }

    int trackedKeys() {
        return windows.size();
    }

    private void evictExpired(long now) {
        windows.entrySet().removeIf(e -> now - e.getValue().startMillis() >= windowMillis);
    }
}
