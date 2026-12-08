package tn.supcom.secureproof.api.filter;

import org.junit.jupiter.api.Test;

import java.util.concurrent.atomic.AtomicLong;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RefusalMonitorTest {

    private final AtomicLong now = new AtomicLong(10_000_000);
    private final RefusalMonitor monitor = new RefusalMonitor(now::get);

    private boolean refuse(int times, String key) {
        boolean alert = false;
        for (int i = 0; i < times; i++) alert |= monitor.refused(key);
        return alert;
    }

    @Test
    void tenthRefusal_alertsOnce_perKey() {
        assertFalse(refuse(9, "a"));
        assertFalse(monitor.refused("b"));
        assertTrue(monitor.refused("a"));
        assertFalse(refuse(50, "a"));
    }

    @Test
    void spreadOutRefusals_neverAlert_andANewBurstAlertsAgain() {
        for (int i = 0; i < 30; i++) {
            assertFalse(monitor.refused("slow"));
            now.addAndGet(RefusalMonitor.WINDOW_MS / 9 + 1);
        }
        assertTrue(refuse(10, "x"));
        now.addAndGet(RefusalMonitor.WINDOW_MS + 1);
        assertTrue(refuse(10, "x"));
    }
}
