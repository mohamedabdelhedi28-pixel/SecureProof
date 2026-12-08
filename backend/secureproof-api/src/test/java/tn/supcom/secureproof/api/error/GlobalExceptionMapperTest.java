package tn.supcom.secureproof.api.error;

import jakarta.json.Json;
import jakarta.json.JsonObject;
import jakarta.ws.rs.NotFoundException;
import jakarta.ws.rs.ProcessingException;
import jakarta.ws.rs.core.Response;
import org.junit.jupiter.api.Test;
import tn.supcom.secureproof.common.web.ProblemException;

import java.io.StringReader;

import static org.junit.jupiter.api.Assertions.*;

class GlobalExceptionMapperTest {

    private final GlobalExceptionMapper mapper = new GlobalExceptionMapper();

    private static JsonObject body(Response r) {
        return Json.createReader(new StringReader((String) r.getEntity())).readObject();
    }

    @Test
    void problemException_detailIsShown() {
        Response r = mapper.toResponse(ProblemException.badRequest("Invalid or missing fields: email"));
        assertEquals(400, r.getStatus());
        assertEquals("application/problem+json", r.getMediaType().toString());
        JsonObject b = body(r);
        assertEquals("Invalid or missing fields: email", b.getString("detail"));
        assertEquals(GlobalExceptionMapper.BASE_URI + "invalid-request", b.getString("type"));
        assertTrue(b.containsKey("requestId"));
    }

    @Test
    void frameworkMessages_areNeverEchoed() {
        // RESTEasy puts the full URL and an internal code in its own messages.
        Response r = mapper.toResponse(new NotFoundException(
                "RESTEASY003210: Could not find resource for full path: http://internal-host:8080/api/x"));
        assertEquals(404, r.getStatus());
        assertEquals("Not Found", body(r).getString("detail"));
    }

    @Test
    void unexpectedException_isGeneric500() {
        Response r = mapper.toResponse(new IllegalStateException("SELECT * FROM users WHERE secret=..."));
        assertEquals(500, r.getStatus());
        assertFalse(r.getEntity().toString().contains("SELECT"), "no SQL / internal message leaks");
        assertFalse(r.getEntity().toString().contains("IllegalStateException"));
    }

    @Test
    void malformedJson_is400() {
        assertEquals(400, mapper.toResponse(new ProcessingException("Unexpected char")).getStatus());
    }

    @Test
    void tooManyRequests_carriesRetryAfter() {
        Response r = mapper.toResponse(ProblemException.tooManyRequests(42));
        assertEquals(429, r.getStatus());
        assertEquals("42", r.getHeaderString("Retry-After"));
        assertEquals("Too Many Requests", body(r).getString("title"));
    }
}
