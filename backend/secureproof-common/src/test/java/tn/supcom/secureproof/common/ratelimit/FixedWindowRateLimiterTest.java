package tn.supcom.secureproof.common.ratelimit;

import org.junit.jupiter.api.Test;

import java.util.concurrent.atomic.AtomicLong;

import static org.junit.jupiter.api.Assertions.*;

class FixedWindowRateLimiterTest {

    private final AtomicLong now = new AtomicLong(1_000_000);

    @Test
    void allowsUpToLimit_thenRejectsWithRetryAfter() {
        FixedWindowRateLimiter rl = new FixedWindowRateLimiter(5, 60_000, 1000, now::get);
        for (int i = 0; i < 5; i++) assertEquals(0, rl.tryAcquire("user"));
        long retry = rl.tryAcquire("user");
        assertTrue(retry > 0 && retry <= 60, "6th import within a minute must be refused");
    }

    @Test
    void keysAreIndependent() {
        FixedWindowRateLimiter rl = new FixedWindowRateLimiter(1, 60_000, 1000, now::get);
        assertEquals(0, rl.tryAcquire("10.0.0.1"));
        assertEquals(0, rl.tryAcquire("10.0.0.2"));
        assertTrue(rl.tryAcquire("10.0.0.1") > 0);
    }

    @Test
    void newWindow_resetsTheCounter() {
        FixedWindowRateLimiter rl = new FixedWindowRateLimiter(1, 60_000, 1000, now::get);
        assertEquals(0, rl.tryAcquire("k"));
        assertTrue(rl.tryAcquire("k") > 0);
        now.addAndGet(60_000);
        assertEquals(0, rl.tryAcquire("k"));
    }

    @Test
    void trackedKeys_stayBounded() {
        FixedWindowRateLimiter rl = new FixedWindowRateLimiter(1, 1_000, 10, now::get);
        for (int i = 0; i < 10; i++) rl.tryAcquire("old-" + i);
        now.addAndGet(2_000);
        rl.tryAcquire("new");
        assertTrue(rl.trackedKeys() <= 10, "expired keys must be evicted");
    }
}
