package tn.supcom.secureproof.iam.validation;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CommonPasswordsTest {

    @Test
    void wellKnownPasswordsOfSufficientLength_areRefused() {
        for (String weak : new String[]{"123456789012", "Password1234!", "!!Azerty2026!!", "aaaaaaaaaaaa",
                "motdepasse2026", "SecureProof@2026"}) {
            assertTrue(CommonPasswords.contains(weak), weak);
        }
    }

    @Test
    void ordinaryPassphrases_areAccepted() {
        for (String ok : new String[]{"long enough password", "cheval-agrafe-batterie", "T7#mq!vR2zLp"}) {
            assertFalse(CommonPasswords.contains(ok), ok);
        }
    }
}
