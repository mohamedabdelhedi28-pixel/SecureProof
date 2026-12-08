package tn.supcom.secureproof.audit;

import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Test double of {@link AuditStore}. {@link #rows} is exposed so tests can play the
 * attacker with write access to the database (modify / delete / insert rows).
 */
class InMemoryAuditStore implements AuditStore {

    final List<AuditEntry> rows = new CopyOnWriteArrayList<>();

    @Override
    public void append(AuditEntry entry) {
        if (rows.stream().anyMatch(r -> r.sequenceNumber() == entry.sequenceNumber())) {
            throw new IllegalStateException("duplicate primary key");
        }
        rows.add(entry);
    }

    @Override
    public Optional<AuditEntry> last() {
        return rows.stream().max(Comparator.comparingLong(AuditEntry::sequenceNumber));
    }

    @Override
    public List<AuditEntry> range(long fromSequence, int limit) {
        return rows.stream()
                .filter(r -> r.sequenceNumber() >= fromSequence)
                .sorted(Comparator.comparingLong(AuditEntry::sequenceNumber))
                .limit(limit)
                .toList();
    }

    @Override
    public List<AuditEntry> latest(int limit, int offset) {
        return rows.stream()
                .sorted(Comparator.comparingLong(AuditEntry::sequenceNumber).reversed())
                .skip(offset)
                .limit(limit)
                .toList();
    }

    @Override
    public long count() {
        return rows.size();
    }

    @Override
    public List<AuditEntry> search(AuditQuery query, int limit, int offset) {
        throw new UnsupportedOperationException("tested on the JPA store");
    }

    @Override
    public long count(AuditQuery query) {
        throw new UnsupportedOperationException("tested on the JPA store");
    }
}
