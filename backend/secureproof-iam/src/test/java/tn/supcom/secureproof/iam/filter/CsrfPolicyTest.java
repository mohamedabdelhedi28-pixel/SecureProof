package tn.supcom.secureproof.iam.filter;

import org.junit.jupiter.api.Test;
import tn.supcom.secureproof.iam.model.UserRole;
import tn.supcom.secureproof.iam.paseto.TokenClaims;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static tn.supcom.secureproof.iam.filter.CsrfPolicy.Verdict.*;

class CsrfPolicyTest {

    private static final List<String> ORIGINS = List.of("https://secureproof.local");
    private static final TokenClaims SESSION =
            new TokenClaims("u", "u@x.tn", UserRole.EMETTEUR, 0, 0, "jti", "expected-token", 0);

    @Test
    void safeMethods_areNotChecked() {
        assertEquals(OK, CsrfPolicy.check("GET", "https://evil.example", null, SESSION, false, ORIGINS));
    }

    @Test
    void stateChange_withSession_requiresMatchingHeader() {
        assertEquals(BAD_TOKEN, CsrfPolicy.check("POST", null, null, SESSION, false, ORIGINS));
        assertEquals(BAD_TOKEN, CsrfPolicy.check("DELETE", null, "wrong", SESSION, false, ORIGINS));
        assertEquals(OK, CsrfPolicy.check("PATCH", "https://secureproof.local", "expected-token", SESSION, false, ORIGINS));
    }

    @Test
    void foreignOrigin_isRejected_evenOnPublicEndpoints() {
        // login-CSRF: a hostile page posting to /auth/login
        assertEquals(BAD_ORIGIN, CsrfPolicy.check("POST", "https://evil.example", null, null, true, ORIGINS));
        assertEquals(BAD_ORIGIN, CsrfPolicy.check("POST", "null", null, null, true, ORIGINS));
    }

    @Test
    void publicEndpoint_withStaleSession_doesNotNeedToken() {
        // A user with an old cookie must still be able to log in again.
        assertEquals(OK, CsrfPolicy.check("POST", "https://secureproof.local", null, SESSION, true, ORIGINS));
    }

    @Test
    void nonBrowserClient_withoutSession_isAllowed() {
        assertEquals(OK, CsrfPolicy.check("POST", null, null, null, false, ORIGINS));
    }
}
