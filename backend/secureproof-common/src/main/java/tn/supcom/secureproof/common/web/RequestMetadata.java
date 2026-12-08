package tn.supcom.secureproof.common.web;

import jakarta.enterprise.context.RequestScoped;

/**
 * Per-request facts needed for audit and rate limiting (SEC-NR-01, R-02):
 * request identifier, client IP and authenticated account id.
 *
 * Populated by the request filters of the API module, read by resources and services.
 */
@RequestScoped
public class RequestMetadata {

    public static final String UNKNOWN = "-";

    private String requestId = UNKNOWN;
    private String clientIp = UNKNOWN;
    private String actorId = "anonymous";

    public String requestId() {
        return requestId;
    }

    public void setRequestId(String requestId) {
        this.requestId = requestId;
    }

    public String clientIp() {
        return clientIp;
    }

    public void setClientIp(String clientIp) {
        this.clientIp = clientIp;
    }

    public String actorId() {
        return actorId;
    }

    public void setActorId(String actorId) {
        this.actorId = actorId;
    }
}
