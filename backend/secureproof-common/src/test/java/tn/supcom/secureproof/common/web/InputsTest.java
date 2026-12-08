package tn.supcom.secureproof.common.web;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class InputsTest {

    @Test
    void validUuid_isAccepted() {
        String id = "3f1c2a8e-9b7d-4c6e-8f00-123456789abc";
        assertEquals(id, Inputs.requireUuid(id));
    }

    @Test
    void anythingElse_is404_notAnError() {
        for (String bad : new String[]{null, "", "1", "../etc/passwd", "' OR 1=1 --",
                "3f1c2a8e-9b7d-4c6e-8f00-123456789abcX"}) {
            ProblemException e = assertThrows(ProblemException.class, () -> Inputs.requireUuid(bad));
            assertEquals(404, e.getResponse().getStatus());
        }
    }
}
