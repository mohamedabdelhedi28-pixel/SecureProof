package tn.supcom.secureproof.iam.paseto;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tn.supcom.secureproof.iam.model.UserRole;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;

class PasetoV4PublicTest {

    private PasetoV4Public provider;

    @BeforeEach
    void setUp() {
        provider = new PasetoV4Public();
        provider.init();
    }

    @Test
    void issueAndVerify_roundTrip() {
        TokenClaims original = PasetoV4Public.newClaims("user-1", "test@test.com", UserRole.SUBMITTER);
        String token = provider.issue(original);

        assertTrue(token.startsWith("v4.public."), "Token must carry PASETO v4.public header");

        Optional<TokenClaims> verified = provider.verify(token);
        assertTrue(verified.isPresent());
        assertEquals("user-1", verified.get().sub());
        assertEquals("test@test.com", verified.get().email());
        assertEquals(UserRole.SUBMITTER, verified.get().role());
    }

    @Test
    void tampered_lastFourBytes_returnsEmpty() {
        String token = provider.issue(PasetoV4Public.newClaims("u2", "a@b.com", UserRole.ADMIN));
        String tampered = token.substring(0, token.length() - 4) + "ZZZZ";
        assertTrue(provider.verify(tampered).isEmpty(), "Tampered signature must be rejected");
    }

    @Test
    void tampered_payload_returnsEmpty() {
        String token = provider.issue(PasetoV4Public.newClaims("u3", "c@d.com", UserRole.VERIFIER));
        // Flip one base64 character after the header prefix
        String part = token.substring(PasetoV4Public.HEADER.length());
        String flipped = PasetoV4Public.HEADER + (char)(part.charAt(0) ^ 1) + part.substring(1);
        assertTrue(provider.verify(flipped).isEmpty());
    }

    @Test
    void invalid_inputs_returnEmpty() {
        assertAll(
            () -> assertTrue(provider.verify(null).isEmpty()),
            () -> assertTrue(provider.verify("").isEmpty()),
            () -> assertTrue(provider.verify("v3.public.invalid").isEmpty()),
            () -> assertTrue(provider.verify("garbage").isEmpty())
        );
    }

    @Test
    void differentKeyPair_cannotVerify() {
        PasetoV4Public other = new PasetoV4Public();
        other.init();
        String token = provider.issue(PasetoV4Public.newClaims("u1", "x@y.com", UserRole.VERIFIER));
        assertTrue(other.verify(token).isEmpty(), "Token from different key must not verify");
    }

    @Test
    void preAuthEncoding_bindHeader_preventsHeaderSwap() {
        // A v4.local token prefix cannot be validated by the v4.public verifier
        String fakeLocalToken = "v4.local." +
            provider.issue(PasetoV4Public.newClaims("u1", "a@b.com", UserRole.ADMIN))
                .substring(PasetoV4Public.HEADER.length());
        assertTrue(provider.verify(fakeLocalToken).isEmpty(),
            "PAE must bind header — header-swapped token must be rejected");
    }
}
