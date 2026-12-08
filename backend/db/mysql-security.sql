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
GRANT SELECT, INSERT, UPDATE, DELETE ON secureproof.documents        TO 'secureproof_app'@'%';
GRANT SELECT, INSERT                 ON secureproof.audit_log        TO 'secureproof_app'@'%';
--    ^ append-only: even a compromised application cannot rewrite or erase its traces.
GRANT SELECT, INSERT                 ON secureproof.document_verifications TO 'secureproof_app'@'%';
--    ^ append-only too: the verification history is evidence (EF-10).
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
