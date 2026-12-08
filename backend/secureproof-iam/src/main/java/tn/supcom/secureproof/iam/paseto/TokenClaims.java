package tn.supcom.secureproof.iam.paseto;

import jakarta.json.Json;
import jakarta.json.JsonObject;
import tn.supcom.secureproof.iam.model.UserRole;

import java.io.StringReader;

/**
 * Claims carried by the session token.
 *
 * @param sub      account id (UUID)
 * @param role     role at issue time — informative only: the auth filter re-reads the
 *                 current role from the identity store on every request
 * @param iat      issued-at (epoch seconds)
 * @param exp      expiry (epoch seconds)
 * @param jti      token id, used for logout revocation
 * @param csrf     anti-CSRF token bound to this session (synchronizer token, T-05)
 * @param authTime when the user last typed their password (epoch seconds); kept across
 *                 renewals and used for "recent re-authentication" checks
 */
public record TokenClaims(
        String sub,
        String email,
        UserRole role,
        long iat,
        long exp,
        String jti,
        String csrf,
        long authTime
) {

    public String toJson() {
        return Json.createObjectBuilder()
                .add("sub", sub)
                .add("email", email)
                .add("role", role.name())
                .add("iat", iat)
                .add("exp", exp)
                .add("jti", jti)
                .add("csrf", csrf)
                .add("auth_time", authTime)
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
                obj.getString("jti"),
                obj.getString("csrf"),
                obj.getJsonNumber("auth_time").longValue()
        );
    }
}
