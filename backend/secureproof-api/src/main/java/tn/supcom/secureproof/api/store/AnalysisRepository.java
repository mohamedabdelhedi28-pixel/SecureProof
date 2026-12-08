package tn.supcom.secureproof.api.store;

import java.util.List;
import java.util.Optional;

/** Investigation history (EF-18). Insert and read only. */
public interface AnalysisRepository {

    void save(AnalysisRecord analysis);

    Optional<AnalysisRecord> findById(String id);

    /** Newest first, bounded. */
    List<AnalysisRecord> findRecent();
}
