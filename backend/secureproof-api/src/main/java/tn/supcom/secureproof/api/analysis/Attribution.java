package tn.supcom.secureproof.api.analysis;

import java.util.ArrayList;
import java.util.List;

/**
 * Classification of an attribution (EF-17, SEC-NR-03, T-04). Pure logic: no I/O.
 *
 * <ul>
 *   <li>CONFIRMED: exactly one distribution is designated, by its fingerprint, AND the hidden
 *       UUID names the same document, AND both HMAC references are valid;</li>
 *   <li>PROBABLE: coherent but incomplete evidence (watermark, fingerprint or exact copy hash
 *       of an authentic distribution), or several distributions designated (collusion);</li>
 *   <li>INCONCLUSIVE: nothing designates an authentic distribution, or the markers
 *       contradict each other. The absence of markers proves nothing.</li>
 * </ul>
 */
public final class Attribution {

    private Attribution() {}

    public enum Confidence { CONFIRMED, PROBABLE, INCONCLUSIVE }

    /**
     * Evidence about one candidate distribution.
     *
     * @param watermark   DCT watermark of this distribution detected
     * @param fingerprint QIM fingerprint of this distribution recovered
     * @param exactCopy   submitted SHA-256 equals the delivered copy's
     * @param sealValid   HMAC of the distribution association valid (EF-T3)
     * @param uuidMatches the extracted UUID is the one of this distribution's document, whose
     *                    reference passed its own HMAC check
     */
    public record Evidence(String distributionId, boolean watermark, boolean fingerprint, boolean exactCopy,
                           boolean sealValid, boolean uuidMatches) {

        public boolean designates() {
            return watermark || fingerprint || exactCopy;
        }
    }

    /**
     * @param suspects distribution ids designated by at least one marker, authentic references only
     * @param reasons  justification in French, printed in the report
     */
    public record Result(Confidence confidence, List<String> suspects, List<String> reasons) {}

    /**
     * @param uuidDocumentFound the extracted UUID matched an authentic document
     * @param conflictingUuids  the techniques returned different identifiers
     */
    public static Result classify(List<Evidence> evidence, boolean uuidDocumentFound, boolean conflictingUuids) {
        List<Evidence> designated = evidence.stream().filter(Evidence::designates).toList();
        List<Evidence> authentic = designated.stream().filter(Evidence::sealValid).toList();
        List<String> reasons = new ArrayList<>();
        if (authentic.size() < designated.size()) {
            reasons.add("Des marques désignent une distribution dont la référence HMAC est invalide : elle est écartée.");
        }
        List<String> ids = authentic.stream().map(Evidence::distributionId).toList();

        if (authentic.isEmpty()) {
            reasons.add(uuidDocumentFound
                    ? "Le document est identifié, mais aucune marque ne désigne un destinataire."
                    : "Aucune marque exploitable ne désigne une distribution.");
            return new Result(Confidence.INCONCLUSIVE, ids, reasons);
        }
        if (uuidDocumentFound && authentic.stream().noneMatch(Evidence::uuidMatches)) {
            reasons.add("L'identifiant caché désigne un autre document que les marques : indices incohérents.");
            return new Result(Confidence.INCONCLUSIVE, ids, reasons);
        }
        if (authentic.size() > 1) {
            reasons.add("Plusieurs distributions sont désignées (collusion ou assemblage possible).");
            return new Result(Confidence.PROBABLE, ids, reasons);
        }

        Evidence e = authentic.getFirst();
        boolean nothingDiscarded = authentic.size() == designated.size();
        if (e.fingerprint() && e.uuidMatches() && !conflictingUuids && nothingDiscarded) {
            reasons.add("Identifiant caché et fingerprint concordants ; références HMAC valides.");
            return new Result(Confidence.CONFIRMED, ids, reasons);
        }
        if (!e.uuidMatches()) reasons.add("L'identifiant caché du document n'a pas été retrouvé.");
        if (!e.fingerprint()) reasons.add("Le fingerprint n'a pas été retrouvé.");
        if (conflictingUuids) reasons.add("Les techniques de dissimulation donnent des identifiants différents.");
        reasons.add("Indices cohérents mais critères de confirmation incomplets.");
        return new Result(Confidence.PROBABLE, ids, reasons);
    }
}
