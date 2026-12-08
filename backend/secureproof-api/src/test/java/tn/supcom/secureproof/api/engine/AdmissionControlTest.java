package tn.supcom.secureproof.api.engine;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

/** SEC-RES-02, deterministic: jobs are held by latches, not by timing. */
class AdmissionControlTest {

    private final ExecutorService pool = Executors.newCachedThreadPool();

    @AfterEach
    void tearDown() {
        pool.shutdownNow();
    }

    @Test
    void beyondRunningPlusQueued_isBusyAtOnce_andNeverMoreThanMaxRunJobs() throws Exception {
        AdmissionControl ac = new AdmissionControl(2, 1, Duration.ofSeconds(30));
        CountDownLatch release = new CountDownLatch(1);
        CountDownLatch twoRunning = new CountDownLatch(2);
        AtomicInteger concurrent = new AtomicInteger();
        AtomicInteger peak = new AtomicInteger();
        AdmissionControl.Job<String> blocking = () -> {
            peak.accumulateAndGet(concurrent.incrementAndGet(), Math::max);
            twoRunning.countDown();
            release.await();
            concurrent.decrementAndGet();
            return "done";
        };

        List<Future<String>> jobs = new ArrayList<>();
        jobs.add(pool.submit(() -> ac.admit(blocking)));
        jobs.add(pool.submit(() -> ac.admit(blocking)));
        assertTrue(twoRunning.await(5, TimeUnit.SECONDS));
        jobs.add(pool.submit(() -> ac.admit(blocking))); // third: queued
        waitUntil(() -> admittedIsFull(ac));

        assertThrows(PdfEngine.Busy.class, () -> ac.admit(() -> "fourth"));

        release.countDown();
        for (Future<String> f : jobs) assertEquals("done", f.get(5, TimeUnit.SECONDS));
        assertEquals(2, peak.get(), "never more than 2 running");
        assertEquals("again", ac.admit(() -> "again"), "slots are given back");
    }

    @Test
    void waitingTooLong_isBusy() throws Exception {
        AdmissionControl ac = new AdmissionControl(1, 5, Duration.ofMillis(100));
        CountDownLatch release = new CountDownLatch(1);
        CountDownLatch running = new CountDownLatch(1);
        Future<String> first = pool.submit(() -> ac.admit(() -> {
            running.countDown();
            release.await();
            return "first";
        }));
        assertTrue(running.await(5, TimeUnit.SECONDS));
        assertThrows(PdfEngine.Busy.class, () -> ac.admit(() -> "second"));
        release.countDown();
        assertEquals("first", first.get(5, TimeUnit.SECONDS));
    }

    @Test
    void failingJob_releasesItsSlot() throws Exception {
        AdmissionControl ac = new AdmissionControl(1, 0, Duration.ofSeconds(1));
        assertThrows(IllegalStateException.class, () -> ac.admit(() -> {
            throw new IllegalStateException("boom");
        }));
        assertEquals("ok", ac.admit(() -> "ok"));
    }

    /** The third job is admitted (queued) once a fourth one would exceed the limit. */
    private static boolean admittedIsFull(AdmissionControl ac) {
        try {
            java.lang.reflect.Field f = AdmissionControl.class.getDeclaredField("admitted");
            f.setAccessible(true);
            return ((AtomicInteger) f.get(ac)).get() == 3;
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }

    private static void waitUntil(java.util.function.BooleanSupplier condition) throws InterruptedException {
        long end = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
        while (!condition.getAsBoolean()) {
            if (System.nanoTime() > end) fail("condition not reached");
            Thread.sleep(5);
        }
    }
}
