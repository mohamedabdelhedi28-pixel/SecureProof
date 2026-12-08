package tn.supcom.secureproof.api.store;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;

/** Table {@code distribution_downloads}: insert-only (grants + triggers in mysql-security.sql). */
@Entity
@Table(name = "distribution_downloads")
public class DownloadEntity {

    @Id
    @Column(name = "id", length = 36, nullable = false, updatable = false)
    private String id;

    @Column(name = "distribution_id", length = 36, nullable = false, updatable = false)
    private String distributionId;

    @Column(name = "downloaded_by", length = 36, nullable = false, updatable = false)
    private String downloadedBy;

    @Column(name = "downloaded_at", nullable = false, updatable = false)
    private Instant downloadedAt;

    protected DownloadEntity() {
        // for JPA
    }

    DownloadEntity(String id, String distributionId, String downloadedBy, Instant downloadedAt) {
        this.id = id;
        this.distributionId = distributionId;
        this.downloadedBy = downloadedBy;
        this.downloadedAt = downloadedAt;
    }
}
