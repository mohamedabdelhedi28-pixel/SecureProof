package tn.supcom.secureproof.api.audit;

import tn.supcom.secureproof.audit.AuditEventType;
import tn.supcom.secureproof.audit.AuditQuery;
import tn.supcom.secureproof.common.web.ProblemException;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.format.DateTimeParseException;
import java.util.regex.Pattern;

/** Validation of the audit filters received in the query string (SEC-WEB-05). */
final class AuditFilters {

    private static final int MAX_TEXT = 128;
    private static final Pattern OUTCOME = Pattern.compile("[A-Z_]{1,16}");

    private AuditFilters() {}

    static AuditQuery parse(String type, String actor, String outcome, String from, String to, String text) {
        AuditEventType eventType = null;
        if (present(type)) {
            try {
                eventType = AuditEventType.valueOf(type);
            } catch (IllegalArgumentException e) {
                throw ProblemException.badRequest("Unknown event type");
            }
        }
        if (present(outcome) && !OUTCOME.matcher(outcome).matches()) {
            throw ProblemException.badRequest("Invalid outcome");
        }
        Instant start = time(from, false);
        Instant end = time(to, true);
        if (start != null && end != null && !start.isBefore(end)) {
            throw ProblemException.badRequest("The period is empty: 'to' precedes 'from'");
        }
        return new AuditQuery(eventType, text(actor), present(outcome) ? outcome : null, start, end, text(text));
    }

    private static boolean present(String value) {
        return value != null && !value.isBlank();
    }

    private static String text(String value) {
        if (!present(value)) return null;
        if (value.length() > MAX_TEXT) throw ProblemException.badRequest("Filter value too long");
        return value.trim();
    }

    private static Instant time(String value, boolean end) {
        if (!present(value)) return null;
        try {
            if (value.length() == 10) {
                LocalDate day = LocalDate.parse(value);
                return (end ? day.plusDays(1) : day).atStartOfDay().toInstant(ZoneOffset.UTC);
            }
            return Instant.parse(value);
        } catch (DateTimeParseException e) {
            throw ProblemException.badRequest("Dates are written 2026-01-31 or 2026-01-31T10:00:00Z");
        }
    }
}
