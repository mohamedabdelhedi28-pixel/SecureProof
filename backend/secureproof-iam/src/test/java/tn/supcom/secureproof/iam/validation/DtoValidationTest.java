package tn.supcom.secureproof.iam.validation;

import jakarta.validation.Validation;
import jakarta.validation.Validator;
import org.junit.jupiter.api.Test;
import tn.supcom.secureproof.common.web.Inputs;
import tn.supcom.secureproof.common.web.ProblemException;
import tn.supcom.secureproof.iam.model.UserRole;
import tn.supcom.secureproof.iam.resource.dto.CreateUserRequest;
import tn.supcom.secureproof.iam.resource.dto.LoginRequest;

import static org.junit.jupiter.api.Assertions.*;

class DtoValidationTest {

    private final Validator validator = Validation.buildDefaultValidatorFactory().getValidator();

    @Test
    void validLogin_passes() {
        assertDoesNotThrow(() -> Inputs.requireValid(validator, new LoginRequest("a@b.tn", "pw")));
    }

    @Test
    void missingBody_is400() {
        ProblemException e = assertThrows(ProblemException.class, () -> Inputs.requireValid(validator, null));
        assertEquals(400, e.getResponse().getStatus());
    }

    @Test
    void invalidFields_are400_andListFieldNamesOnly() {
        String hugePassword = "p".repeat(10_000);
        ProblemException e = assertThrows(ProblemException.class,
                () -> Inputs.requireValid(validator, new LoginRequest("not-an-email", hugePassword)));
        assertEquals(400, e.getResponse().getStatus());
        assertTrue(e.detail().contains("email") && e.detail().contains("password"));
        assertFalse(e.detail().contains("not-an-email"), "submitted values are never echoed");
    }

    @Test
    void passwordPolicy_requires12Characters() {
        assertThrows(ProblemException.class, () -> Inputs.requireValid(validator,
                new CreateUserRequest("a@b.tn", "short", UserRole.EMETTEUR)));
        assertThrows(ProblemException.class, () -> Inputs.requireValid(validator,
                new CreateUserRequest("a@b.tn", "long enough pw", null)));
        assertDoesNotThrow(() -> Inputs.requireValid(validator,
                new CreateUserRequest("a@b.tn", "long enough pw", UserRole.EMETTEUR)));
    }

    @Test
    void dtoToString_hidesPassword() {
        assertFalse(new LoginRequest("a@b.tn", "s3cret-value").toString().contains("s3cret-value"));
    }
}
