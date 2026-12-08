-- SecureProof — database schema (MySQL 8.4, InnoDB, utf8mb4).
--
-- Applied by the DBA / deployment, NEVER by the application: the application account has
-- no DDL rights (least privilege) and Hibernate only *validates* the schema at startup
-- (hibernate.hbm2ddl.auto=validate). Rights and audit-log protection: mysql-security.sql.
--
-- Version 1 (= migration 001) — phase 2 (persistence). Any later change = a new numbered
-- script, applied in order: 002_document_protection.sql (phase 3), ...
--
-- Portability note: this file is also executed by the unit tests on H2 (MySQL mode), so
-- keep to plain CREATE TABLE / CREATE INDEX syntax here (no triggers, no procedures).

CREATE TABLE users (
    id            VARCHAR(36)  NOT NULL,
    email         VARCHAR(254) NOT NULL,
    password_hash VARCHAR(255) NOT NULL,
    role          VARCHAR(16)  NOT NULL,
    enabled       BOOLEAN      NOT NULL,
    created_at    DATETIME(6)  NOT NULL,
    version       BIGINT       NOT NULL,
    CONSTRAINT pk_users PRIMARY KEY (id),
    CONSTRAINT uk_users_email UNIQUE (email),
    CONSTRAINT ck_users_role CHECK (role IN ('ADMIN', 'EMETTEUR', 'DESTINATAIRE', 'ANALYSTE'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_bin;

CREATE TABLE documents (
    id              VARCHAR(36)  NOT NULL,
    owner_id        VARCHAR(36)  NOT NULL,
    filename        VARCHAR(255) NOT NULL,
    original_sha256 VARCHAR(64)  NOT NULL,
    size_bytes      BIGINT       NOT NULL,
    storage_key     VARCHAR(36)  NOT NULL,
    uploaded_at     DATETIME(6)  NOT NULL,
    CONSTRAINT pk_documents PRIMARY KEY (id),
    CONSTRAINT uk_documents_storage_key UNIQUE (storage_key),
    CONSTRAINT fk_documents_owner FOREIGN KEY (owner_id) REFERENCES users (id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_bin;

CREATE INDEX ix_documents_owner_uploaded ON documents (owner_id, uploaded_at);

-- Append-only, HMAC-chained (R-01). sequence_number is assigned by the application so the
-- chain has no gaps; UPDATE/DELETE are refused by grants and triggers (mysql-security.sql).
CREATE TABLE audit_log (
    sequence_number BIGINT        NOT NULL,
    event_type      VARCHAR(40)   NOT NULL,
    actor           VARCHAR(128)  NOT NULL,
    correlation_id  VARCHAR(64)   NOT NULL,
    source_ip       VARCHAR(64)   NOT NULL,
    created_at      DATETIME(6)   NOT NULL,
    outcome         VARCHAR(16)   NOT NULL,
    detail          VARCHAR(1024) NOT NULL,
    prev_hmac       VARCHAR(64)   NOT NULL,
    hmac            VARCHAR(64)   NOT NULL,
    CONSTRAINT pk_audit_log PRIMARY KEY (sequence_number)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_bin;

-- Session tokens invalidated before expiry (logout, renewal). Rows are useless once
-- expires_at (epoch seconds) is past and are purged by the application.
CREATE TABLE revoked_sessions (
    jti        VARCHAR(64) NOT NULL,
    expires_at BIGINT      NOT NULL,
    CONSTRAINT pk_revoked_sessions PRIMARY KEY (jti)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_bin;

CREATE INDEX ix_revoked_sessions_expires ON revoked_sessions (expires_at);

-- Login locks after repeated failures (S-01). key_hash = SHA-256 of the submitted email,
-- so emails of non-existing accounts are never stored in clear. locked_until: epoch ms.
CREATE TABLE login_locks (
    key_hash     VARCHAR(64) NOT NULL,
    locked_until BIGINT      NOT NULL,
    CONSTRAINT pk_login_locks PRIMARY KEY (key_hash)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_bin;
