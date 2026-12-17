package vn.htn.lab3;

import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.jwt.Jwt;
import vn.htn.lab3.config.CurrentUser;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class Lab3ApplicationTests {

    @Test
    void extractsAdminAndUserRolesFromSupabaseJwt() {
        UUID uid = UUID.randomUUID();
        Jwt adminJwt = new Jwt(
                "tok-admin",
                Instant.now(),
                Instant.now().plusSeconds(300),
                Map.of("alg", "ES256"),
                Map.of(
                        "sub", uid.toString(),
                        "email", "admin@htnlab3.local",
                        "app_metadata", Map.of("role", "ADMIN")
                )
        );
        CurrentUser admin = CurrentUser.from(adminJwt);
        assertThat(admin.id()).isEqualTo(uid);
        assertThat(admin.isAdmin()).isTrue();

        Jwt userJwt = new Jwt(
                "tok-user",
                Instant.now(),
                Instant.now().plusSeconds(300),
                Map.of("alg", "ES256"),
                Map.of(
                        "sub", uid.toString(),
                        "email", "user1@htnlab3.local",
                        "app_metadata", Map.of("role", "user")
                )
        );
        CurrentUser normalUser = CurrentUser.from(userJwt);
        assertThat(normalUser.isAdmin()).isFalse();
        assertThat(normalUser.role()).isEqualTo("USER");
    }
}
