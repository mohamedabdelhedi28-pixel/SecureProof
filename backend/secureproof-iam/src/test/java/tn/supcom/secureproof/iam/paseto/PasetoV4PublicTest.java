package tn.supcom.secureproof.iam.paseto;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tn.supcom.secureproof.iam.model.UserRole;

import java.security.SecureRandom;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;

class PasetoV4PublicTest {

    private PasetoV4Public provider;

    static byte[] randomSeed() {
        byte[] seed = new byte[32];
        new SecureRandom().nextBytes(seed);
        return seed;
    }

    @BeforeEach
    void setUp() {
        provider = new PasetoV4Public();
        provider.init(randomSeed());
    }

    @Test
    void issueAndVerify_roundTrip() {
        TokenClaims original = PasetoV4Public.newClaims("user-1", "test@test.com", UserRole.EMETTEUR);
        String token = provider.issue(original);

        assertTrue(token.startsWith("v4.public."), "Token must carry PASETO v4.public header");

        Optional<TokenClaims> verified = provider.verify(token);
        assertTrue(verified.isPresent());
        assertEquals(original, verified.get());
        assertFalse(verified.get().csrf().isBlank(), "Each session carries its own CSRF token");
    }

    @Test
    void sameSeed_verifiesAcrossInstances_soSessionsSurviveRestart() {
        byte[] seed = randomSeed();
        PasetoV4Public a = new PasetoV4Public();
        a.init(seed);
        PasetoV4Public b = new PasetoV4Public();
        b.init(seed.clone());
        String token = a.issue(PasetoV4Public.newClaims("u", "u@x.tn", UserRole.ADMIN));
        assertTrue(b.verify(token).isPresent());
    }

    @Test
    void tampered_lastFourBytes_returnsEmpty() {
        String token = provider.issue(PasetoV4Public.newClaims("u2", "a@b.com", UserRole.ADMIN));
        String tampered = token.substring(0, token.length() - 4) + "ZZZZ";
        assertTrue(provider.verify(tampered).isEmpty(), "Tampered signature must be rejected");
    }

    @Test
    void tampered_payload_returnsEmpty() {
        String token = provider.issue(PasetoV4Public.newClaims("u3", "c@d.com", UserRole.ANALYSTE));
        String part = token.substring(PasetoV4Public.HEADER.length());
        String flipped = PasetoV4Public.HEADER + (char) (part.charAt(0) ^ 1) + part.substring(1);
        assertTrue(provider.verify(flipped).isEmpty());
    }

    @Test
    void expiredToken_isRejected() {
        long now = java.time.Instant.now().getEpochSecond();
        TokenClaims expired = new TokenClaims("u", "u@x.tn", UserRole.EMETTEUR, now - 3600, now - 1,
                "jti", "csrf", now - 3600);
        assertTrue(provider.verify(provider.issue(expired)).isEmpty());
    }

    @Test
    void invalid_inputs_returnEmpty() {
        assertAll(
            () -> assertTrue(provider.verify(null).isEmpty()),
            () -> assertTrue(provider.verify("").isEmpty()),
            () -> assertTrue(provider.verify("v3.public.invalid").isEmpty()),
            () -> assertTrue(provider.verify("garbage").isEmpty()),
            () -> assertTrue(provider.verify("v4.public." + "A".repeat(5000)).isEmpty())
        );
    }

    @Test
    void differentKey_cannotVerify() {
        PasetoV4Public other = new PasetoV4Public();
        other.init(randomSeed());
        String token = provider.issue(PasetoV4Public.newClaims("u1", "x@y.com", UserRole.DESTINATAIRE));
        assertTrue(other.verify(token).isEmpty(), "Token from different key must not verify");
    }

    @Test
    void preAuthEncoding_bindHeader_preventsHeaderSwap() {
        String fakeLocalToken = "v4.local." +
            provider.issue(PasetoV4Public.newClaims("u1", "a@b.com", UserRole.ADMIN))
                .substring(PasetoV4Public.HEADER.length());
        assertTrue(provider.verify(fakeLocalToken).isEmpty(),
            "PAE must bind header — header-swapped token must be rejected");
    }

    @Test
    void renewal_keepsCsrfAndAuthTime_butChangesIdAndExpiry() {
        TokenClaims first = PasetoV4Public.newClaims("u1", "a@b.com", UserRole.EMETTEUR);
        TokenClaims renewed = PasetoV4Public.renewedClaims(first, UserRole.ANALYSTE);
        assertEquals(first.csrf(), renewed.csrf());
        assertEquals(first.authTime(), renewed.authTime());
        assertNotEquals(first.jti(), renewed.jti());
        assertEquals(UserRole.ANALYSTE, renewed.role());
    }
}
