package tn.supcom.secureproof.api.filter;

import jakarta.inject.Inject;
import jakarta.ws.rs.container.ContainerRequestContext;
import jakarta.ws.rs.container.ContainerResponseContext;
import jakarta.ws.rs.container.ContainerResponseFilter;
import jakarta.ws.rs.ext.Provider;
import tn.supcom.secureproof.audit.AuditContext;
import tn.supcom.secureproof.audit.AuditEventType;
import tn.supcom.secureproof.audit.ChainedAuditService;
import tn.supcom.secureproof.common.web.RequestMetadata;

/** Feeds {@link RefusalMonitor} with every 401/403 answer and records its alerts. */
@Provider
public class RefusalAlertFilter implements ContainerResponseFilter {

    @Inject RefusalMonitor monitor;
    @Inject ChainedAuditService audit;
    @Inject RequestMetadata requestMetadata;

    @Override
    public void filter(ContainerRequestContext req, ContainerResponseContext res) {
        if (res.getStatus() != 401 && res.getStatus() != 403) return;
        AuditContext ctx = AuditContext.from(requestMetadata);
        boolean byAccount = ctx.actor() != null && !"anonymous".equals(ctx.actor()) && monitor.refused("account:" + ctx.actor());
        boolean byAddress = ctx.sourceIp() != null && monitor.refused("ip:" + ctx.sourceIp());
        if (byAccount || byAddress) {
            audit.record(AuditEventType.SECURITY_ALERT, ctx, "ALERT", RefusalMonitor.THRESHOLD
                    + "+ refused requests in 5 min from the same " + (byAccount ? "account" : "address"));
        }
    }
}
