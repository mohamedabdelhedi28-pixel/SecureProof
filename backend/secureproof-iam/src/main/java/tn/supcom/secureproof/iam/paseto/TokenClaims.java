package tn.supcom.secureproof.iam.paseto;

import jakarta.json.Json;
import jakarta.json.JsonObject;
import tn.supcom.secureproof.iam.model.UserRole;

import java.io.StringReader;

public record TokenClaims(
        String sub,
        String email,
        UserRole role,
        long issuedAt,
        long expiresAt,
        String tokenId
) {

    public String toJson() {
        return Json.createObjectBuilder()
                .add("sub", sub)
                .add("email", email)
                .add("role", role.name())
                .add("iat", issuedAt)
                .add("exp", expiresAt)
                .add("jti", tokenId)
                .build()
                .toString();
    }

    public static TokenClaims fromJson(String json) {
        JsonObject obj = Json.createReader(new StringReader(json)).readObject();
        return new TokenClaims(
                obj.getString("sub"),
                obj.getString("email"),
                UserRole.valueOf(obj.getString("role")),
                obj.getJsonNumber("iat").longValue(),
                obj.getJsonNumber("exp").longValue(),
                obj.getString("jti")
        );
    }
}
