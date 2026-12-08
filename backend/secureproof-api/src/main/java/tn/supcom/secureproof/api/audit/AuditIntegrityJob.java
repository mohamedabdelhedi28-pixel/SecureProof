package tn.supcom.secureproof.api.audit;

import jakarta.ejb.Schedule;
import jakarta.ejb.Singleton;
import jakarta.inject.Inject;
import tn.supcom.secureproof.audit.AuditContext;
import tn.supcom.secureproof.audit.AuditEventType;
import tn.supcom.secureproof.audit.ChainedAuditService;
import tn.supcom.secureproof.common.config.Settings;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.Instant;
import java.util.Optional;

/**
 * Daily audit-log integrity control (R-01, SEC-AUD-03 / SEC-AUD-06).
 *
 * 1. Re-verifies the whole HMAC chain and records the result in the log itself.
 * 2. Appends the chain head (sequence + HMAC) to an anchor file that should live on an
 *    independent location (another disk / host, write-only for the app account):
 *    {@code secureproof.audit.anchor-file}. Comparing the log with past anchors detects
 *    a complete rewrite of the log, which chaining alone cannot detect.
 */
@Singleton
public class AuditIntegrityJob {

    public static final String ANCHOR_FILE_SETTING = "secureproof.audit.anchor-file";
    private static final System.Logger LOG = System.getLogger(AuditIntegrityJob.class.getName());

    @Inject ChainedAuditService audit;

    @Schedule(hour = "2", minute = "0", persistent = false)
    public void dailyCheck() {
        boolean valid = audit.verifyChain();
        ChainedAuditService.ChainHead head = audit.head();
        audit.record(AuditEventType.AUDIT_CHAIN_VERIFIED, AuditContext.system(),
                valid ? "SUCCESS" : "FAILURE", "Daily verification up to #" + head.sequenceNumber());
        if (!valid) {
            LOG.log(System.Logger.Level.ERROR, "AUDIT CHAIN BROKEN: the audit log has been altered");
        }
        anchor(audit.head());
    }

    private void anchor(ChainedAuditService.ChainHead head) {
        Optional<String> file = Settings.get(ANCHOR_FILE_SETTING);
        if (file.isEmpty()) {
            LOG.log(System.Logger.Level.WARNING, "No {0} configured: audit head not anchored", ANCHOR_FILE_SETTING);
            return;
        }
        String line = Instant.now() + " " + head.sequenceNumber() + " " + head.hmac() + System.lineSeparator();
        try {
            Files.writeString(Path.of(file.get()), line, StandardCharsets.UTF_8,
                    StandardOpenOption.CREATE, StandardOpenOption.APPEND);
        } catch (IOException e) {
            LOG.log(System.Logger.Level.ERROR, "Cannot write audit anchor", e);
        }
    }
}
