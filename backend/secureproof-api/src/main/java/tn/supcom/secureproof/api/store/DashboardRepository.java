package tn.supcom.secureproof.api.store;

import java.util.Map;

/** Traceability counters per role (EF-20). Read only; each map keeps the display order. */
public interface DashboardRepository {

    /** The documents of this issuer and what happened to them. */
    Map<String, Long> issuer(String userId);

    /** The copies assigned to this recipient. */
    Map<String, Long> recipient(String userId);

    /** All investigations, by confidence level. */
    Map<String, Long> analyst();

    /** Platform-wide totals (no content, counts only). */
    Map<String, Long> platform();
}
