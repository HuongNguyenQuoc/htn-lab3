package vn.htn.lab3.web;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;
import vn.htn.lab3.config.CurrentUser;
import vn.htn.lab3.domain.Profile;
import vn.htn.lab3.service.UserService;

import java.util.List;
import java.util.Map;
import java.util.UUID;

@RestController
@RequestMapping("/api/admin/users")
public class AdminUserController {

    private final UserService users;

    public AdminUserController(UserService users) {
        this.users = users;
    }

    public record CreateUserBody(@NotBlank String email, @NotBlank String password, String fullName, String role) {}
    public record UpdateUserBody(String fullName, String role) {}
    public record BanBody(boolean banned) {}
    public record ResetPasswordBody(@NotBlank String password) {}

    @GetMapping
    public List<Profile> list() {
        return users.listUsers();
    }

    @PostMapping
    public Profile create(@AuthenticationPrincipal Jwt jwt, @Valid @RequestBody CreateUserBody body) {
        return users.createUser(body.email(), body.password(), body.fullName(), body.role(), CurrentUser.from(jwt));
    }

    @PutMapping("/{id}")
    public Profile update(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable UUID id,
            @RequestBody UpdateUserBody body
    ) {
        return users.updateUser(id, body.fullName(), body.role(), CurrentUser.from(jwt));
    }

    @PutMapping("/{id}/ban")
    public Profile setBanned(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable UUID id,
            @RequestBody BanBody body
    ) {
        return users.setBanned(id, body.banned(), CurrentUser.from(jwt));
    }

    @PutMapping("/{id}/reset-password")
    public Map<String, Object> resetPassword(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable UUID id,
            @Valid @RequestBody ResetPasswordBody body
    ) {
        users.resetPassword(id, body.password(), CurrentUser.from(jwt));
        return Map.of("ok", true);
    }

    @DeleteMapping("/{id}")
    public void remove(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id) {
        users.deleteUser(id, CurrentUser.from(jwt));
    }
}
