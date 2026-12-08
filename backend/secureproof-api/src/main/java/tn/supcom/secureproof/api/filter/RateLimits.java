package tn.supcom.secureproof.api.filter;

import jakarta.annotation.PostConstruct;
import jakarta.enterprise.context.ApplicationScoped;
import tn.supcom.secureproof.common.config.Settings;
import tn.supcom.secureproof.common.ratelimit.FixedWindowRateLimiter;

/**
 * Rate limits of D-02 / SEC-RES-01 (cahier conceptuel §4.4.2), configurable:
 *  - {@code secureproof.ratelimit.requests-per-minute} (default 100, per client IP)
 *  - {@code secureproof.ratelimit.imports-per-minute}  (default 5, per user)
 */
@ApplicationScoped
public class RateLimits {

    private FixedWindowRateLimiter perIp;
    private FixedWindowRateLimiter importsPerUser;

    @PostConstruct
    void init() {
        perIp = new FixedWindowRateLimiter(
                Settings.getInt("secureproof.ratelimit.requests-per-minute", 100), 60_000);
        importsPerUser = new FixedWindowRateLimiter(
                Settings.getInt("secureproof.ratelimit.imports-per-minute", 5), 60_000);
    }

    /** @return 0 if allowed, otherwise seconds to wait. */
    public long acquireRequest(String clientIp) {
        return perIp.tryAcquire(clientIp);
    }

    /** @return 0 if allowed, otherwise seconds to wait. */
    public long acquireImport(String userId) {
        return importsPerUser.tryAcquire(userId);
    }
}
