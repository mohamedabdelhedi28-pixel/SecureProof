-- SecureProof — migration 002 (phase 3, PDF engine). Run as DBA after schema.sql (= 001),
-- then re-run mysql-security.sql (rights and triggers of the new table).
--
-- Same portability rule as schema.sql: also executed by the unit tests on H2 (MySQL mode).

-- 1. Protection data of each document (cahier des charges §3.4, EF-05..07, SEC-INT-01..03).
--    NULL only for documents imported before this migration: they carry no hidden
--    identifier and cannot be verified. Every new document fills all six columns.
--
--  embedded_id            UUID v4 (SecureRandom) hidden in the protected PDF
--  protected_sha256       SHA-256 of the protected file exactly as delivered
--  protected_storage_key  random key of the protected file in PdfStorage
--  techniques             techniques that carry the identifier, e.g. 'PDFSTEG,OPAC'
--  association_hmac       HMAC-SHA-256 binding id / embedded_id / both hashes (SEC-INT-02):
--                         a DBA who edits a hash or an identifier is detected at verification
--  hmac_key_version       version of the integrity key used (rotation, SEC-INT-02)
ALTER TABLE documents ADD COLUMN embedded_id VARCHAR(36) NULL;
ALTER TABLE documents ADD COLUMN protected_sha256 VARCHAR(64) NULL;
ALTER TABLE documents ADD COLUMN protected_storage_key VARCHAR(36) NULL;
ALTER TABLE documents ADD COLUMN techniques VARCHAR(32) NULL;
ALTER TABLE documents ADD COLUMN association_hmac VARCHAR(64) NULL;
ALTER TABLE documents ADD COLUMN hmac_key_version INT NULL;
ALTER TABLE documents ADD CONSTRAINT uk_documents_embedded_id UNIQUE (embedded_id);
ALTER TABLE documents ADD CONSTRAINT uk_documents_protected_storage_key UNIQUE (protected_storage_key);

-- 2. History of verifications (EF-08..10). Append-only like audit_log (grants + triggers in
--    mysql-security.sql). document_id is a plain column, NOT a foreign key: the history of a
--    deleted document must survive, and no ON DELETE action may modify these rows.
--
--  status: INTACT (intègre), MODIFIED (modifié), UNKNOWN_ID (identifiant inconnu),
--          NOT_EXTRACTABLE (non extractible) — SEC-INT-04
CREATE TABLE document_verifications (
    id               VARCHAR(36) NOT NULL,
    document_id      VARCHAR(36) NULL,
    submitted_sha256 VARCHAR(64) NOT NULL,
    extracted_id     VARCHAR(36) NULL,
    status           VARCHAR(16) NOT NULL,
    performed_by     VARCHAR(36) NOT NULL,
    verified_at      DATETIME(6) NOT NULL,
    CONSTRAINT pk_document_verifications PRIMARY KEY (id),
    CONSTRAINT fk_document_verifications_user FOREIGN KEY (performed_by) REFERENCES users (id),
    CONSTRAINT ck_document_verifications_status
        CHECK (status IN ('INTACT', 'MODIFIED', 'UNKNOWN_ID', 'NOT_EXTRACTABLE'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_bin;

CREATE INDEX ix_document_verifications_document ON document_verifications (document_id, verified_at);
