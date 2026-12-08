-- SecureProof — MySQL rights and audit-log protection. Run as DBA, after schema.sql and the
-- numbered migrations (002_...), and again after every new migration.
--
-- Accounts are created beforehand, with passwords taken from the secret store / environment
-- (never written in this repository), e.g.:
--   CREATE USER 'secureproof_app'@'%' IDENTIFIED BY '<SECUREPROOF_DB_PASSWORD>' REQUIRE SSL;
--   CREATE USER 'secureproof_auditor'@'%' IDENTIFIED BY '<...>' REQUIRE SSL;   -- optional
-- In production replace '%' with the WildFly host address.
-- Safe to run again (GRANT is idempotent; the triggers are dropped and recreated).

USE secureproof;

-- 1. Least privilege for the application account (E-02, T-03) -----------------------------
--    DML only, table by table. No DDL (CREATE/ALTER/DROP), no GRANT, no FILE, no SUPER.
GRANT SELECT, INSERT, UPDATE         ON secureproof.users            TO 'secureproof_app'@'%';
--    ^ no DELETE: accounts are disabled, never deleted (their audit trail stays meaningful).
GRANT SELECT, INSERT, DELETE         ON secureproof.documents        TO 'secureproof_app'@'%';
--    ^ no UPDATE: the reference hashes are written once (SEC-INT-01). Removes the right
--      granted by earlier versions of this script:
REVOKE IF EXISTS UPDATE ON secureproof.documents FROM 'secureproof_app'@'%';
GRANT SELECT, INSERT                 ON secureproof.audit_log        TO 'secureproof_app'@'%';
--    ^ append-only: even a compromised application cannot rewrite or erase its traces.
GRANT SELECT, INSERT                 ON secureproof.document_verifications TO 'secureproof_app'@'%';
--    ^ append-only too: the verification history is evidence (EF-10).
GRANT SELECT, INSERT                 ON secureproof.distributions    TO 'secureproof_app'@'%';
GRANT UPDATE (revoked_at, revoked_by) ON secureproof.distributions   TO 'secureproof_app'@'%';
--    ^ a distribution is never deleted; only its revocation may be written (column grant),
--      and only once (trigger below).
GRANT SELECT, INSERT                 ON secureproof.distribution_downloads TO 'secureproof_app'@'%';
GRANT SELECT, INSERT                 ON secureproof.analyses         TO 'secureproof_app'@'%';
GRANT SELECT, INSERT, DELETE         ON secureproof.revoked_sessions TO 'secureproof_app'@'%';
GRANT SELECT, INSERT, UPDATE, DELETE ON secureproof.login_locks      TO 'secureproof_app'@'%';

-- Optional read-only account for an external auditor / the daily anchor comparison.
-- GRANT SELECT ON secureproof.audit_log TO 'secureproof_auditor'@'%';

-- 2. Audit log immutability, also against accounts that do have UPDATE/DELETE (R-01) -----
--    Defence in depth: the HMAC chain detects any change, the triggers prevent it.
--    Dropping a trigger needs the TRIGGER privilege, which the application does not have.
DROP TRIGGER IF EXISTS audit_log_no_update;
DROP TRIGGER IF EXISTS audit_log_no_delete;
DROP TRIGGER IF EXISTS document_verifications_no_update;
DROP TRIGGER IF EXISTS document_verifications_no_delete;

CREATE TRIGGER audit_log_no_update BEFORE UPDATE ON secureproof.audit_log
    FOR EACH ROW SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'audit_log is append-only';

CREATE TRIGGER audit_log_no_delete BEFORE DELETE ON secureproof.audit_log
    FOR EACH ROW SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'audit_log is append-only';

CREATE TRIGGER document_verifications_no_update BEFORE UPDATE ON secureproof.document_verifications
    FOR EACH ROW SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'document_verifications is append-only';

CREATE TRIGGER document_verifications_no_delete BEFORE DELETE ON secureproof.document_verifications
    FOR EACH ROW SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'document_verifications is append-only';

-- 3. Distributions (phase 4): revocation only, once; downloads append-only ------------------
DROP TRIGGER IF EXISTS distributions_revocation_only;
DROP TRIGGER IF EXISTS distributions_no_delete;
DROP TRIGGER IF EXISTS distribution_downloads_no_update;
DROP TRIGGER IF EXISTS distribution_downloads_no_delete;

DROP TRIGGER IF EXISTS analyses_no_update;
DROP TRIGGER IF EXISTS analyses_no_delete;
CREATE TRIGGER analyses_no_update BEFORE UPDATE ON secureproof.analyses
    FOR EACH ROW SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'analyses is append-only';
CREATE TRIGGER analyses_no_delete BEFORE DELETE ON secureproof.analyses
    FOR EACH ROW SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'analyses is append-only';

DELIMITER //
CREATE TRIGGER distributions_revocation_only BEFORE UPDATE ON secureproof.distributions
    FOR EACH ROW BEGIN
        IF OLD.revoked_at IS NOT NULL OR NEW.revoked_at IS NULL OR NEW.revoked_by IS NULL
           OR NOT (NEW.id <=> OLD.id) OR NOT (NEW.document_id <=> OLD.document_id)
           OR NOT (NEW.recipient_id <=> OLD.recipient_id) OR NOT (NEW.distributed_by <=> OLD.distributed_by)
           OR NOT (NEW.fingerprint_id <=> OLD.fingerprint_id) OR NOT (NEW.copy_sha256 <=> OLD.copy_sha256)
           OR NOT (NEW.copy_storage_key <=> OLD.copy_storage_key) OR NOT (NEW.distributed_at <=> OLD.distributed_at)
           OR NOT (NEW.association_hmac <=> OLD.association_hmac) OR NOT (NEW.hmac_key_version <=> OLD.hmac_key_version) THEN
            SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'distributions: only a single revocation is allowed';
        END IF;
    END//
DELIMITER ;

CREATE TRIGGER distributions_no_delete BEFORE DELETE ON secureproof.distributions
    FOR EACH ROW SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'distributions are kept as evidence';

CREATE TRIGGER distribution_downloads_no_update BEFORE UPDATE ON secureproof.distribution_downloads
    FOR EACH ROW SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'distribution_downloads is append-only';

CREATE TRIGGER distribution_downloads_no_delete BEFORE DELETE ON secureproof.distribution_downloads
    FOR EACH ROW SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'distribution_downloads is append-only';
