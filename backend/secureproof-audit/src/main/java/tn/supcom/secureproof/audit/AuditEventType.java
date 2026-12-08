package tn.supcom.secureproof.audit;

public enum AuditEventType {
    // Authentication / sessions
    LOGIN_SUCCESS,
    LOGIN_FAILURE,
    ACCOUNT_LOCKED,
    LOGOUT,
    SECURITY_ALERT,

    // Account administration
    REGISTER_SUCCESS,
    USER_CREATED,
    USER_ROLE_CHANGED,
    USER_STATUS_CHANGED,

    // Documents
    DOCUMENT_UPLOAD,
    DOCUMENT_DOWNLOAD,
    DOCUMENT_VERIFY_SUCCESS,
    DOCUMENT_VERIFY_FAILURE,
    DOCUMENT_DELETE,

    // Distributions (phase 4)
    DISTRIBUTION_CREATED,
    DISTRIBUTION_REVOKED,
    DISTRIBUTION_DOWNLOAD,

    // Investigations (phase 5)
    ANALYSIS_PERFORMED,
    ANALYSIS_REPORT_DOWNLOAD,

    // Request-level protections
    ACCESS_DENIED,
    CSRF_REJECTED,
    RATE_LIMITED,
    PRIVILEGE_ESCALATION_ATTEMPT,

    // Audit log itself
    AUDIT_CHAIN_VERIFIED
}
