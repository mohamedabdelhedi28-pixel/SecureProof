package tn.supcom.secureproof.api.store;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;

import java.util.LinkedHashMap;
import java.util.Map;

@ApplicationScoped
public class JpaDashboardRepository implements DashboardRepository {

    private static final String OWN_DOCUMENTS =
            "d.documentId IN (SELECT doc.id FROM DocumentEntity doc WHERE doc.ownerId = :user)";

    @PersistenceContext
    EntityManager em;

    public JpaDashboardRepository() {
        // for CDI
    }

    /** For tests outside the container. */
    public JpaDashboardRepository(EntityManager em) {
        this.em = em;
    }

    @Override
    public Map<String, Long> issuer(String userId) {
        Map<String, Long> m = new LinkedHashMap<>();
        m.put("documents", count("SELECT COUNT(d) FROM DocumentEntity d WHERE d.ownerId = :user", userId));
        m.put("protectedDocuments", count("SELECT COUNT(d) FROM DocumentEntity d WHERE d.ownerId = :user "
                + "AND d.protectedSha256 IS NOT NULL", userId));
        m.put("activeDistributions", count("SELECT COUNT(d) FROM DistributionEntity d WHERE " + OWN_DOCUMENTS
                + " AND d.revokedAt IS NULL", userId));
        m.put("revokedDistributions", count("SELECT COUNT(d) FROM DistributionEntity d WHERE " + OWN_DOCUMENTS
                + " AND d.revokedAt IS NOT NULL", userId));
        m.put("downloads", count("SELECT COUNT(l) FROM DownloadEntity l WHERE l.distributionId IN "
                + "(SELECT d.id FROM DistributionEntity d WHERE " + OWN_DOCUMENTS + ")", userId));
        return m;
    }

    @Override
    public Map<String, Long> recipient(String userId) {
        Map<String, Long> m = new LinkedHashMap<>();
        m.put("copies", count("SELECT COUNT(d) FROM DistributionEntity d WHERE d.recipientId = :user", userId));
        m.put("activeCopies", count("SELECT COUNT(d) FROM DistributionEntity d WHERE d.recipientId = :user "
                + "AND d.revokedAt IS NULL", userId));
        m.put("revokedCopies", count("SELECT COUNT(d) FROM DistributionEntity d WHERE d.recipientId = :user "
                + "AND d.revokedAt IS NOT NULL", userId));
        m.put("downloads", count("SELECT COUNT(l) FROM DownloadEntity l WHERE l.downloadedBy = :user", userId));
        return m;
    }

    @Override
    public Map<String, Long> analyst() {
        Map<String, Long> m = new LinkedHashMap<>();
        m.put("analyses", total("SELECT COUNT(a) FROM AnalysisEntity a"));
        for (String level : new String[]{"CONFIRMED", "PROBABLE", "INCONCLUSIVE"}) {
            m.put(level.toLowerCase(java.util.Locale.ROOT) + "Attributions",
                    em.createQuery("SELECT COUNT(a) FROM AnalysisEntity a WHERE a.confidence = :level", Long.class)
                            .setParameter("level", level)
                            .getSingleResult());
        }
        return m;
    }

    @Override
    public Map<String, Long> platform() {
        Map<String, Long> m = new LinkedHashMap<>();
        m.put("documents", total("SELECT COUNT(d) FROM DocumentEntity d"));
        m.put("activeDistributions", total("SELECT COUNT(d) FROM DistributionEntity d WHERE d.revokedAt IS NULL"));
        m.put("revokedDistributions", total("SELECT COUNT(d) FROM DistributionEntity d WHERE d.revokedAt IS NOT NULL"));
        m.put("analyses", total("SELECT COUNT(a) FROM AnalysisEntity a"));
        return m;
    }

    private long count(String jpql, String userId) {
        return em.createQuery(jpql, Long.class).setParameter("user", userId).getSingleResult();
    }

    private long total(String jpql) {
        return em.createQuery(jpql, Long.class).getSingleResult();
    }
}
