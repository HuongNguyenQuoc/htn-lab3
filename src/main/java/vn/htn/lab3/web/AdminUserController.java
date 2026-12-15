package vn.htn.lab3.web;

import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import vn.htn.lab3.config.CurrentUser;
import vn.htn.lab3.domain.Profile;
import vn.htn.lab3.service.UserService;

import java.util.List;
import java.util.Map;
import java.util.UUID;

@RestController
@RequestMapping("/api/admin/users")
public class AdminUserController {

    private final UserService userService;

    public AdminUserController(UserService userService) {
        this.userService = userService;
    }

    public record CreateUserRequest(String email, String password, String fullName, String role) {
    }

    public record UpdateUserRequest(String fullName, String role) {
    }

    public record LockRequest(Boolean locked) {
    }

    public record PasswordRequest(String password) {
    }

    @GetMapping
    public List<Profile> list() {
        return userService.listUsers();
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public Profile create(@RequestBody CreateUserRequest req, Authentication auth) {
        return userService.createUser(req.email(), req.password(), req.fullName(), req.role(), CurrentUser.from(auth));
    }

    @PutMapping("/{id}")
    public Profile update(@PathVariable UUID id, @RequestBody UpdateUserRequest req, Authentication auth) {
        return userService.updateUser(id, req.fullName(), req.role(), CurrentUser.from(auth));
    }

    @PutMapping("/{id}/lock")
    public Profile lock(@PathVariable UUID id, @RequestBody LockRequest req, Authentication auth) {
        return userService.setBanned(id, Boolean.TRUE.equals(req.locked()), CurrentUser.from(auth));
    }

    @PutMapping("/{id}/password")
    public Map<String, Object> password(@PathVariable UUID id, @RequestBody PasswordRequest req, Authentication auth) {
        userService.resetPassword(id, req.password(), CurrentUser.from(auth));
        return Map.of("ok", true);
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable UUID id, Authentication auth) {
        userService.deleteUser(id, CurrentUser.from(auth));
    }
}
