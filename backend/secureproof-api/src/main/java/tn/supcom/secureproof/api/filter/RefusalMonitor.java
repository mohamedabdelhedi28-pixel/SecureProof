package tn.supcom.secureproof.api.filter;

import jakarta.enterprise.context.ApplicationScoped;

import java.time.Duration;
import java.util.ArrayDeque;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.LongSupplier;

/**
 * Counts refused requests (401/403) per account and per address (SEC-AUD-04): 10 within
 * 5 minutes raise one alert, then none for that key during the next 5 minutes. Kept in
 * memory (per node, reset by a restart); the number of tracked keys is bounded.
 */
@ApplicationScoped
public class RefusalMonitor {

    static final int THRESHOLD = 10;
    static final long WINDOW_MS = Duration.ofMinutes(5).toMillis();
    private static final int MAX_KEYS = 10_000;

    private final LongSupplier clock;
    private final Map<String, State> states = new LinkedHashMap<>(16, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<String, State> eldest) {
            return size() > MAX_KEYS;
        }
    };

    private static final class State {
        final ArrayDeque<Long> refusals = new ArrayDeque<>();
        long quietUntil;
    }

    public RefusalMonitor() {
        this(System::currentTimeMillis);
    }

    RefusalMonitor(LongSupplier clock) {
        this.clock = clock;
    }

    /** @return true when this refusal must raise an alert */
    public synchronized boolean refused(String key) {
        long now = clock.getAsLong();
        State s = states.computeIfAbsent(key, k -> new State());
        s.refusals.addLast(now);
        while (!s.refusals.isEmpty()
                && (s.refusals.peekFirst() <= now - WINDOW_MS || s.refusals.size() > THRESHOLD)) {
            s.refusals.removeFirst();
        }
        if (s.refusals.size() < THRESHOLD || now < s.quietUntil) return false;
        s.quietUntil = now + WINDOW_MS;
        return true;
    }
}
