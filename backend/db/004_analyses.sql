-- SecureProof — migration 004 (phase 5, investigation). Run as DBA after 003, then re-run
-- mysql-security.sql. Same portability rule as schema.sql (also executed on H2 by the tests).

-- One row per investigation of a suspect PDF (EF-17, EF-18, EF-T4, SEC-NR-02). Append-only:
-- it is evidence. document_id / distribution_id are plain columns so that no deletion or
-- ON DELETE action can ever modify a stored result.
--
--  report_sha256      SHA-256 of the exported PDF report (also written in the audit log)
--  association_hmac   binds id / analyst / file / confidence / distribution / report / date:
--                     a "PROBABLE" turned into "CONFIRMED" in the database is detected (T-04)
CREATE TABLE analyses (
    id                 VARCHAR(36) NOT NULL,
    performed_by       VARCHAR(36) NOT NULL,
    analyzed_at        DATETIME(6) NOT NULL,
    submitted_sha256   VARCHAR(64) NOT NULL,
    verification_id    VARCHAR(36) NOT NULL,
    integrity_status   VARCHAR(16) NOT NULL,
    confidence         VARCHAR(16) NOT NULL,
    document_id        VARCHAR(36) NULL,
    distribution_id    VARCHAR(36) NULL,
    report_sha256      VARCHAR(64) NOT NULL,
    report_storage_key VARCHAR(36) NOT NULL,
    association_hmac   VARCHAR(64) NOT NULL,
    hmac_key_version   INT         NOT NULL,
    CONSTRAINT pk_analyses PRIMARY KEY (id),
    CONSTRAINT uk_analyses_report_storage_key UNIQUE (report_storage_key),
    CONSTRAINT fk_analyses_user FOREIGN KEY (performed_by) REFERENCES users (id),
    CONSTRAINT ck_analyses_confidence CHECK (confidence IN ('CONFIRMED', 'PROBABLE', 'INCONCLUSIVE'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_bin;

CREATE INDEX ix_analyses_date ON analyses (analyzed_at);
