package tn.supcom.secureproof.api.filter;

import jakarta.annotation.PostConstruct;
import jakarta.enterprise.context.ApplicationScoped;
import tn.supcom.secureproof.common.config.Settings;
import tn.supcom.secureproof.common.ratelimit.FixedWindowRateLimiter;

/**
 * Rate limits of D-02 / SEC-RES-01 (cahier conceptuel §4.4.2), configurable:
 *  - {@code secureproof.ratelimit.requests-per-minute} (default 100, per client IP)
 *  - {@code secureproof.ratelimit.imports-per-minute}  (default 5, per user)
 *  - {@code secureproof.ratelimit.verifications-per-minute} (default 10, per user)
 *  - {@code secureproof.ratelimit.distributions-per-minute} (default 5, per user)
 *  - {@code secureproof.ratelimit.analyses-per-minute} (default 5, per user)
 * Imports, verifications and distributions start PDF worker processes (a distribution, one
 * per recipient): they are the expensive operations.
 */
@ApplicationScoped
public class RateLimits {

    private FixedWindowRateLimiter perIp;
    private FixedWindowRateLimiter importsPerUser;
    private FixedWindowRateLimiter verificationsPerUser;
    private FixedWindowRateLimiter distributionsPerUser;
    private FixedWindowRateLimiter analysesPerUser;

    @PostConstruct
    void init() {
        perIp = new FixedWindowRateLimiter(
                Settings.getInt("secureproof.ratelimit.requests-per-minute", 100), 60_000);
        importsPerUser = new FixedWindowRateLimiter(
                Settings.getInt("secureproof.ratelimit.imports-per-minute", 5), 60_000);
        verificationsPerUser = new FixedWindowRateLimiter(
                Settings.getInt("secureproof.ratelimit.verifications-per-minute", 10), 60_000);
        distributionsPerUser = new FixedWindowRateLimiter(
                Settings.getInt("secureproof.ratelimit.distributions-per-minute", 5), 60_000);
        analysesPerUser = new FixedWindowRateLimiter(
                Settings.getInt("secureproof.ratelimit.analyses-per-minute", 5), 60_000);
    }

    /** @return 0 if allowed, otherwise seconds to wait. */
    public long acquireRequest(String clientIp) {
        return perIp.tryAcquire(clientIp);
    }

    /** @return 0 if allowed, otherwise seconds to wait. */
    public long acquireImport(String userId) {
        return importsPerUser.tryAcquire(userId);
    }

    /** @return 0 if allowed, otherwise seconds to wait. */
    public long acquireVerification(String userId) {
        return verificationsPerUser.tryAcquire(userId);
    }

    /** @return 0 if allowed, otherwise seconds to wait. */
    public long acquireDistribution(String userId) {
        return distributionsPerUser.tryAcquire(userId);
    }

    /** @return 0 if allowed, otherwise seconds to wait. */
    public long acquireAnalysis(String userId) {
        return analysesPerUser.tryAcquire(userId);
    }
}
