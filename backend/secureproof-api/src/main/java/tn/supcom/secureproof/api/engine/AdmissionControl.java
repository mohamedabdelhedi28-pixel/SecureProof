package tn.supcom.secureproof.api.engine;

import java.time.Duration;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * SEC-RES-02: at most {@code maxRunning} jobs at once and {@code maxQueued} waiting. A job
 * that finds the queue full, or waits longer than {@code queueWait}, gets {@link PdfEngine.Busy}
 * (→ 503 + Retry-After) instead of piling up threads and memory.
 */
final class AdmissionControl {

    interface Job<T> {
        T run() throws Exception;
    }

    private final int maxRunning;
    private final int maxQueued;
    private final Duration queueWait;
    private final Semaphore running;
    private final AtomicInteger admitted = new AtomicInteger();

    AdmissionControl(int maxRunning, int maxQueued, Duration queueWait) {
        if (maxRunning < 1 || maxQueued < 0) throw new IllegalArgumentException("Invalid admission limits");
        this.maxRunning = maxRunning;
        this.maxQueued = maxQueued;
        this.queueWait = queueWait;
        this.running = new Semaphore(maxRunning, true);
    }

    <T> T admit(Job<T> job) throws Exception {
        if (admitted.incrementAndGet() > maxRunning + maxQueued) {
            admitted.decrementAndGet();
            throw new PdfEngine.Busy();
        }
        try {
            if (!running.tryAcquire(queueWait.toMillis(), TimeUnit.MILLISECONDS)) throw new PdfEngine.Busy();
            try {
                return job.run();
            } finally {
                running.release();
            }
        } finally {
            admitted.decrementAndGet();
        }
    }
}
