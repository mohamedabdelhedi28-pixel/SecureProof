package tn.supcom.secureproof.api.store;

import java.util.List;

/** Verification history (EF-10). Insert and read only: there is no update or delete. */
public interface VerificationRepository {

    void save(VerificationRecord verification);

    /** Newest first. */
    List<VerificationRecord> findByDocument(String documentId);
}
