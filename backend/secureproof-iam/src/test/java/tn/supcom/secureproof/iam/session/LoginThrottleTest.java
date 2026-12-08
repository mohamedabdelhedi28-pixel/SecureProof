package tn.supcom.secureproof.iam.session;

import org.junit.jupiter.api.Test;

import java.util.concurrent.atomic.AtomicLong;

import static org.junit.jupiter.api.Assertions.*;

class LoginThrottleTest {

    private final AtomicLong now = new AtomicLong(10_000_000);
    private final InMemoryLoginLockStore store = new InMemoryLoginLockStore();
    private final LoginThrottle throttle = new LoginThrottle(store, now::get);

    @Test
    void fiveFailures_lockFor15Minutes() {
        for (int i = 1; i < LoginThrottle.MAX_FAILURES; i++) {
            assertFalse(throttle.recordFailure("bob@x.tn"));
            assertEquals(0, throttle.lockedForSeconds("bob@x.tn"));
        }
        assertTrue(throttle.recordFailure("bob@x.tn"), "5th failure locks");
        assertEquals(15 * 60, throttle.lockedForSeconds("bob@x.tn"));

        now.addAndGet(LoginThrottle.LOCK_DURATION_MS);
        assertEquals(0, throttle.lockedForSeconds("bob@x.tn"), "lock lifts after 15 min");
    }

    @Test
    void failuresOutsideWindow_doNotAccumulate() {
        for (int i = 0; i < 4; i++) throttle.recordFailure("a@x.tn");
        now.addAndGet(LoginThrottle.FAILURE_WINDOW_MS);
        assertFalse(throttle.recordFailure("a@x.tn"));
    }

    @Test
    void success_resetsCounter() {
        for (int i = 0; i < 4; i++) throttle.recordFailure("a@x.tn");
        throttle.recordSuccess("a@x.tn");
        assertFalse(throttle.recordFailure("a@x.tn"));
    }

    @Test
    void locksArePerLogin() {
        for (int i = 0; i < 5; i++) throttle.recordFailure("victim@x.tn");
        assertEquals(0, throttle.lockedForSeconds("other@x.tn"));
    }

    @Test
    void tenGlobalFailuresIn5Minutes_raiseOneAlert() {
        int alerts = 0;
        for (int i = 0; i < 25; i++) {
            if (throttle.recordGlobalFailureAndCheckAlert()) alerts++;
        }
        assertEquals(1, alerts, "alert fires once per window, not on every failure");
        now.addAndGet(LoginThrottle.ALERT_WINDOW_MS);
        for (int i = 0; i < 9; i++) assertFalse(throttle.recordGlobalFailureAndCheckAlert());
        assertTrue(throttle.recordGlobalFailureAndCheckAlert());
    }

    @Test
    void lockSurvivesARestart_becauseItIsInTheStore() {
        for (int i = 0; i < 5; i++) throttle.recordFailure("bob@x.tn");
        LoginThrottle afterRestart = new LoginThrottle(store, now::get);
        assertEquals(15 * 60, afterRestart.lockedForSeconds("bob@x.tn"));
    }

    @Test
    void storeNeverSeesTheLoginInClear() {
        for (int i = 0; i < 5; i++) throttle.recordFailure("bob@x.tn");
        assertEquals(1, store.locks.size());
        String key = store.locks.keySet().iterator().next();
        assertFalse(key.contains("bob"));
        assertEquals(64, key.length(), "SHA-256 hex");
    }
}
