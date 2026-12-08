package tn.supcom.secureproof.api.analysis;

import java.util.Locale;

/** The investigation report exported as PDF (EF-T4, SEC-NR-02/03). */
final class InvestigationReport {

    private InvestigationReport() {}

    static byte[] render(AnalysisService.Findings f) {
        SimplePdf pdf = new SimplePdf()
                .heading("SecureProof - Rapport d'investigation")
                .line("Analyse : " + f.analysisId())
                .line("Date (UTC) : " + f.analyzedAt())
                .line("Analyste : " + f.analystId())
                .line("SHA-256 du fichier soumis : " + f.submittedSha256())
                .line("Taille : " + f.sizeBytes() + " octets")
                .blank()
                .heading("1. Résultat d'intégrité : " + integrityLabel(f))
                .line("Document identifié : " + (f.documentId() == null ? "aucun"
                        : f.documentId() + " (" + f.filename() + ")"))
                .line("Techniques ayant retrouvé l'identifiant caché : "
                        + (f.techniques().isEmpty() ? "aucune" : String.join(", ", f.techniques())))
                .blank()
                .heading("2. Niveau d'attribution : " + confidenceLabel(f.attribution().confidence()));
        f.attribution().reasons().forEach(r -> pdf.line("- " + r));
        if (f.referenceTampered()) {
            pdf.line("ALERTE : une référence en base a échoué au contrôle HMAC (falsification possible).");
        }

        pdf.blank().heading("3. Corrélation des marqueurs avec les distributions")
                .line("Distributions comparées : " + f.candidatesExamined()
                        + (f.truncated() ? " (limite atteinte : toutes n'ont pas été examinées)" : "")
                        + " ; images analysées : " + f.images());
        if (f.suspects().isEmpty()) pdf.line("Aucune distribution n'est désignée.");
        for (AnalysisService.Suspect s : f.suspects()) {
            pdf.blank()
                    .line("Distribution " + s.distribution().id()
                            + (s.evidence().sealValid() ? "" : " (ÉCARTÉE : HMAC invalide)"))
                    .line("  Destinataire : " + s.recipientEmail() + " (" + s.distribution().recipientId() + ")")
                    .line("  Document : " + s.distribution().documentId())
                    .line("  Distribuée le : " + s.distribution().distributedAt()
                            + (s.distribution().active() ? " ; active" : " ; révoquée le " + s.distribution().revokedAt()))
                    .line("  Fingerprint : " + s.distribution().fingerprintId() + " ; bits concordants : "
                            + s.agreement() + "/64 ; retrouvé : " + yes(s.evidence().fingerprint()))
                    .line(String.format(Locale.ROOT, "  Watermark : score z = %.1f ; détecté : %s",
                            s.z(), yes(s.evidence().watermark())))
                    .line("  Copie exacte (SHA-256) : " + yes(s.evidence().exactCopy())
                            + " ; HMAC de la distribution valide : " + yes(s.evidence().sealValid()))
                    .line("  Identifiant caché concordant : " + yes(s.evidence().uuidMatches())
                            + " ; téléchargements enregistrés : " + s.downloads());
        }

        pdf.blank().heading("4. Historique des distributions du document");
        if (f.history().isEmpty()) pdf.line("Aucun document identifié, ou aucune distribution.");
        f.history().forEach(h -> pdf.line("- " + h.distributedAt() + " : " + h.recipientEmail()
                + (h.revoked() ? " (révoquée)" : "") + " ; " + h.downloads() + " téléchargement(s)"));

        pdf.blank().heading("5. Portée et limites")
                .line("L'attribution est un résultat technique avec un niveau de confiance, et non une preuve juridique.")
                .line("Une absence de marqueur ne prouve pas l'absence de fuite : la suppression des images du PDF "
                        + "ou une impression suivie d'une numérisation effacent les marques.")
                .line("La désignation d'une copie n'établit pas qui l'a diffusée (compte ou poste compromis possible).")
                .line("L'intégrité de ce rapport se contrôle par son SHA-256, enregistré dans le journal d'audit.");
        return pdf.toBytes();
    }

    private static String yes(boolean b) {
        return b ? "oui" : "non";
    }

    private static String integrityLabel(AnalysisService.Findings f) {
        return switch (f.integrity()) {
            case INTACT -> "INTÈGRE";
            case MODIFIED -> "MODIFIÉ";
            case UNKNOWN_ID -> "IDENTIFIANT INCONNU";
            case NOT_EXTRACTABLE -> "NON EXTRACTIBLE";
        };
    }

    private static String confidenceLabel(Attribution.Confidence c) {
        return switch (c) {
            case CONFIRMED -> "CONFIRMÉ";
            case PROBABLE -> "PROBABLE";
            case INCONCLUSIVE -> "NON CONCLUANT";
        };
    }
}
