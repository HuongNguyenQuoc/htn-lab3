package vn.htn.lab3.config;

import org.springframework.security.core.Authentication;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;

import java.util.Map;
import java.util.UUID;

public record CurrentUser(
        UUID id,
        String email,
        String role
) {
    public boolean isAdmin() {
        return "ADMIN".equalsIgnoreCase(role);
    }

    public static CurrentUser from(Jwt jwt) {
        UUID userId = UUID.fromString(jwt.getSubject());
        String email = jwt.getClaimAsString("email");
        if (email == null) {
            email = "";
        }
        String role = extractRole(jwt);
        return new CurrentUser(userId, email, role);
    }

    public static CurrentUser from(Authentication authentication) {
        if (authentication instanceof JwtAuthenticationToken jwtAuth) {
            return from(jwtAuth.getToken());
        }
        if (authentication != null && authentication.getPrincipal() instanceof Jwt jwt) {
            return from(jwt);
        }
        throw new IllegalStateException("No authenticated JWT user found");
    }

    public static String extractRole(Jwt jwt) {
        Object appMetaObj = jwt.getClaim("app_metadata");
        if (appMetaObj instanceof Map<?, ?> appMeta) {
            Object roleObj = appMeta.get("role");
            if (roleObj != null) {
                String r = roleObj.toString().trim().toUpperCase();
                if ("ADMIN".equals(r)) {
                    return "ADMIN";
                }
            }
        }
        return "USER";
    }
}
