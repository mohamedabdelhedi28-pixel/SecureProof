package tn.supcom.secureproof.api.persistence;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tn.supcom.secureproof.api.store.DashboardRepository;
import tn.supcom.secureproof.api.store.JpaDashboardRepository;

import static org.junit.jupiter.api.Assertions.assertTrue;

/** The queries run on the real schema; the counting itself is checked end to end. */
class JpaDashboardRepositoryTest {

    private JpaTestSupport jpa;
    private DashboardRepository dashboard;

    @BeforeEach
    void setUp() {
        jpa = new JpaTestSupport();
        dashboard = new JpaDashboardRepository(jpa.em);
    }

    @AfterEach
    void tearDown() {
        jpa.close();
    }

    @Test
    void everyQueryIsValid_andAnEmptyDatabaseCountsZero() {
        for (var counters : java.util.List.of(dashboard.issuer("u"), dashboard.recipient("u"),
                dashboard.analyst(), dashboard.platform())) {
            assertTrue(counters.values().stream().allMatch(v -> v == 0L), counters.toString());
        }
    }
}
