package tn.supcom.secureproof.common.web;

import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validator;

import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * Explicit input validation (I-05, SEC-WEB-05).
 *
 * DTOs carry Jakarta Validation annotations; resources call {@link #requireValid}
 * themselves, so a bad request always becomes a clean 400 Problem Details response
 * listing the invalid field names — never the submitted values.
 */
public final class Inputs {

    private Inputs() {}

    public static <T> T requireValid(Validator validator, T body) {
        if (body == null) {
            throw ProblemException.badRequest("A JSON request body is required");
        }
        Set<ConstraintViolation<T>> violations = validator.validate(body);
        if (!violations.isEmpty()) {
            String fields = violations.stream()
                    .map(v -> v.getPropertyPath().toString())
                    .distinct()
                    .sorted()
                    .collect(Collectors.joining(", "));
            throw ProblemException.badRequest("Invalid or missing fields: " + fields);
        }
        return body;
    }

    /**
     * Ids are random UUIDs. Anything else cannot exist, so it is answered with 404
     * (same answer as an unknown or forbidden id).
     */
    public static String requireUuid(String id) {
        try {
            if (id != null && id.length() == 36) {
                return UUID.fromString(id).toString();
            }
        } catch (IllegalArgumentException ignored) {
            // fall through
        }
        throw ProblemException.notFound();
    }
}
