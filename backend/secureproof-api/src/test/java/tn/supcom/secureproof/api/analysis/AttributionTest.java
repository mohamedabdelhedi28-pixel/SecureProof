package tn.supcom.secureproof.api.analysis;

import org.junit.jupiter.api.Test;
import tn.supcom.secureproof.api.analysis.Attribution.Confidence;
import tn.supcom.secureproof.api.analysis.Attribution.Evidence;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** SEC-NR-03 / MC-12 / T-04: when may a report say "confirmed"? */
class AttributionTest {

    private static Evidence e(String id, boolean wm, boolean fp, boolean exact, boolean seal, boolean uuid) {
        return new Evidence(id, wm, fp, exact, seal, uuid);
    }

    private static Confidence level(boolean uuidFound, boolean conflict, Evidence... evidence) {
        return Attribution.classify(List.of(evidence), uuidFound, conflict).confidence();
    }

    @Test
    void confirmedNeedsUuidAndFingerprintAndValidSeals() {
        assertEquals(Confidence.CONFIRMED, level(true, false, e("a", true, true, false, true, true)));
        assertEquals(Confidence.CONFIRMED, level(true, false, e("a", false, true, false, true, true)));
    }

    /** Exhaustive over the six booleans: CONFIRMED only when every criterion holds. */
    @Test
    void noOtherCombinationIsEverConfirmed() {
        for (int m = 0; m < 64; m++) {
            boolean wm = (m & 1) != 0, fp = (m & 2) != 0, exact = (m & 4) != 0;
            boolean seal = (m & 8) != 0, uuid = (m & 16) != 0, conflict = (m & 32) != 0;
            Confidence c = level(uuid, conflict, e("a", wm, fp, exact, seal, uuid));
            assertEquals(fp && seal && uuid && !conflict, c == Confidence.CONFIRMED, "case " + m);
        }
    }

    @Test
    void partialButCoherentEvidenceIsProbable() {
        assertEquals(Confidence.PROBABLE, level(true, false, e("a", true, false, false, true, true)));  // watermark only
        assertEquals(Confidence.PROBABLE, level(false, false, e("a", true, true, false, true, false))); // UUID destroyed
        assertEquals(Confidence.PROBABLE, level(true, true, e("a", true, true, false, true, true)));    // two UUIDs
    }

    @Test
    void missingOrIncoherentEvidenceIsInconclusive() {
        assertEquals(Confidence.INCONCLUSIVE, level(false, false));
        assertEquals(Confidence.INCONCLUSIVE, level(true, false));                                       // document only
        assertEquals(Confidence.INCONCLUSIVE, level(true, false, e("a", false, false, false, true, true)));
        assertEquals(Confidence.INCONCLUSIVE, level(true, false, e("a", true, true, false, false, true))); // forged HMAC
        // the UUID names document X, the marks belong to a copy of document Y
        assertEquals(Confidence.INCONCLUSIVE, level(true, false, e("a", true, true, false, true, false)));
    }

    @Test
    void twoDesignatedRecipientsAreNeverConfirmed() {
        Attribution.Result r = Attribution.classify(List.of(
                e("a", true, true, false, true, true), e("b", true, false, false, true, true)), true, false);
        assertEquals(Confidence.PROBABLE, r.confidence());
        assertEquals(List.of("a", "b"), r.suspects());
    }

    @Test
    void aForgedCompetingRowDowngradesAndIsDiscarded() {
        Attribution.Result r = Attribution.classify(List.of(
                e("a", true, true, false, true, true), e("forged", false, false, true, false, true)), true, false);
        assertEquals(Confidence.PROBABLE, r.confidence());
        assertEquals(List.of("a"), r.suspects());
        assertTrue(r.reasons().stream().anyMatch(x -> x.contains("HMAC")));
    }
}
