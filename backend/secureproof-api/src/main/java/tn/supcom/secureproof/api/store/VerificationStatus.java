package tn.supcom.secureproof.api.store;

/**
 * The only four results of a verification (SEC-INT-04). A document is never declared
 * INTACT unless its identifier was extracted AND the reference passed its HMAC check AND
 * the SHA-256 matches.
 */
public enum VerificationStatus {
    /** intègre: identifier found, reference authentic, file identical to the delivered one. */
    INTACT,
    /** modifié: identifier found and reference authentic, but the file was changed. */
    MODIFIED,
    /** identifiant inconnu: identifier found but no authentic reference matches it. */
    UNKNOWN_ID,
    /** non extractible: no identifier could be extracted. */
    NOT_EXTRACTABLE
}
