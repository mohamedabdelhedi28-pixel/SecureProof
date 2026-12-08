package tn.supcom.secureproof.api.audit;

import org.junit.jupiter.api.Test;
import tn.supcom.secureproof.audit.AuditEventType;
import tn.supcom.secureproof.common.web.ProblemException;

import java.time.Instant;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

class AuditFiltersTest {

    @Test
    void blankFilters_doNotFilter() {
        var q = AuditFilters.parse(null, "", " ", null, "", null);
        assertNull(q.type());
        assertNull(q.actor());
        assertNull(q.outcome());
        assertNull(q.from());
        assertNull(q.to());
    }

    @Test
    void dates_coverWholeUtcDays() {
        var q = AuditFilters.parse("LOGIN_FAILURE", null, "FAILURE", "2026-03-01", "2026-03-01", null);
        assertEquals(AuditEventType.LOGIN_FAILURE, q.type());
        assertEquals(Instant.parse("2026-03-01T00:00:00Z"), q.from());
        assertEquals(Instant.parse("2026-03-02T00:00:00Z"), q.to());
    }

    @Test
    void invalidValues_areRejected() {
        assertThrows(ProblemException.class, () -> AuditFilters.parse("NOPE", null, null, null, null, null));
        assertThrows(ProblemException.class, () -> AuditFilters.parse(null, null, "x'--", null, null, null));
        assertThrows(ProblemException.class, () -> AuditFilters.parse(null, null, null, "yesterday", null, null));
        assertThrows(ProblemException.class,
                () -> AuditFilters.parse(null, null, null, "2026-03-02", "2026-03-01", null));
        assertThrows(ProblemException.class,
                () -> AuditFilters.parse(null, "a".repeat(129), null, null, null, null));
    }
}
