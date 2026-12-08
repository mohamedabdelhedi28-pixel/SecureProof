-- SecureProof — migration 003 (phase 4, distribution). Run as DBA after 002, then re-run
-- mysql-security.sql (rights and triggers of the new tables).
--
-- Same portability rule as schema.sql: also executed by the unit tests on H2 (MySQL mode).

-- 1. One row per marked copy delivered to one recipient (EF-11 .. EF-16, EF-T3).
--    Never deleted: a distribution is evidence for a later leak investigation (EF-17), even
--    after the document is deleted — so document_id is a plain column, not a foreign key.
--    The only change allowed is the revocation (column grant + trigger, mysql-security.sql).
--
--  fingerprint_id     64 random bits (16 hex) written in the copy by QIM (EF-13); contains no
--                     personal data: the link to the recipient exists only in this table
--  copy_sha256        SHA-256 of the marked copy exactly as delivered
--  copy_storage_key   random key of the copy in PdfStorage (deleted with the document)
--  association_hmac   HMAC-SHA-256 binding id / document / recipient / fingerprint / hash /
--                     date (EF-T3): a DBA who reassigns a copy to someone else is detected
--  hmac_key_version   integrity key version; it also derives the marking seeds
CREATE TABLE distributions (
    id               VARCHAR(36) NOT NULL,
    document_id      VARCHAR(36) NOT NULL,
    recipient_id     VARCHAR(36) NOT NULL,
    distributed_by   VARCHAR(36) NOT NULL,
    fingerprint_id   VARCHAR(16) NOT NULL,
    copy_sha256      VARCHAR(64) NOT NULL,
    copy_storage_key VARCHAR(36) NOT NULL,
    distributed_at   DATETIME(6) NOT NULL,
    revoked_at       DATETIME(6) NULL,
    revoked_by       VARCHAR(36) NULL,
    association_hmac VARCHAR(64) NOT NULL,
    hmac_key_version INT         NOT NULL,
    CONSTRAINT pk_distributions PRIMARY KEY (id),
    CONSTRAINT uk_distributions_fingerprint UNIQUE (fingerprint_id),
    CONSTRAINT uk_distributions_copy_storage_key UNIQUE (copy_storage_key),
    CONSTRAINT fk_distributions_recipient FOREIGN KEY (recipient_id) REFERENCES users (id),
    CONSTRAINT fk_distributions_distributed_by FOREIGN KEY (distributed_by) REFERENCES users (id),
    CONSTRAINT fk_distributions_revoked_by FOREIGN KEY (revoked_by) REFERENCES users (id),
    CONSTRAINT ck_distributions_revocation CHECK ((revoked_at IS NULL) = (revoked_by IS NULL))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_bin;

CREATE INDEX ix_distributions_document ON distributions (document_id, distributed_at);
CREATE INDEX ix_distributions_recipient ON distributions (recipient_id, distributed_at);
CREATE INDEX ix_distributions_copy_sha ON distributions (copy_sha256);

-- 2. Downloads of a copy by its recipient (EF-15). Append-only like audit_log.
CREATE TABLE distribution_downloads (
    id              VARCHAR(36) NOT NULL,
    distribution_id VARCHAR(36) NOT NULL,
    downloaded_by   VARCHAR(36) NOT NULL,
    downloaded_at   DATETIME(6) NOT NULL,
    CONSTRAINT pk_distribution_downloads PRIMARY KEY (id),
    CONSTRAINT fk_distribution_downloads_distribution FOREIGN KEY (distribution_id) REFERENCES distributions (id),
    CONSTRAINT fk_distribution_downloads_user FOREIGN KEY (downloaded_by) REFERENCES users (id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_bin;

CREATE INDEX ix_distribution_downloads_distribution ON distribution_downloads (distribution_id, downloaded_at);

-- 3. A verification can now match a distributed copy (its exact hash).
ALTER TABLE document_verifications ADD COLUMN distribution_id VARCHAR(36) NULL;
