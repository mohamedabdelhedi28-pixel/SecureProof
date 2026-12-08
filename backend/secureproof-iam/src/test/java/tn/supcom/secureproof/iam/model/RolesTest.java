package tn.supcom.secureproof.iam.model;

import org.junit.jupiter.api.Test;

import java.lang.reflect.Field;
import java.util.Arrays;
import java.util.Set;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;

class RolesTest {

    @Test
    void roleConstants_matchTheEnum() throws Exception {
        Set<String> constants = Arrays.stream(Roles.class.getDeclaredFields())
                .filter(f -> f.getType() == String.class)
                .map(f -> { try { return (String) f.get(null); } catch (IllegalAccessException e) { throw new RuntimeException(e); } })
                .collect(Collectors.toSet());
        Set<String> enumNames = Arrays.stream(UserRole.values()).map(Enum::name).collect(Collectors.toSet());
        assertEquals(enumNames, constants);
    }
}
