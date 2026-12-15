package vn.htn.lab3.service;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import vn.htn.lab3.config.CurrentUser;
import vn.htn.lab3.domain.Profile;
import vn.htn.lab3.repo.ProfileRepository;
import vn.htn.lab3.supabase.SupabaseAdminClient;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

@Service
public class UserService {

    private final SupabaseAdminClient supabaseAdminClient;
    private final ProfileRepository profileRepository;
    private final ActivityLogService activityLogService;

    public UserService(
            SupabaseAdminClient supabaseAdminClient,
            ProfileRepository profileRepository,
            ActivityLogService activityLogService
    ) {
        this.supabaseAdminClient = supabaseAdminClient;
        this.profileRepository = profileRepository;
        this.activityLogService = activityLogService;
    }

    public List<Profile> listUsers() {
        return profileRepository.findAllByOrderByCreatedAtDesc();
    }

    @Transactional
    public Profile createUser(String email, String password, String fullName, String role, CurrentUser actor) {
        if (email == null || !email.contains("@")) {
            throw ApiException.badRequest("Email không hợp lệ");
        }
        if (password == null || password.length() < 6) {
            throw ApiException.badRequest("Mật khẩu phải có ít nhất 6 ký tự");
        }
        SupabaseAdminClient.SupabaseUser created = supabaseAdminClient.createUser(email, password, fullName, role);
        Profile profile = syncLocalProfile(created);
        activityLogService.record(actor, null, "USER_CREATE",
                "Tạo tài khoản " + profile.getEmail() + " (" + profile.getRole() + ")");
        return profile;
    }

    @Transactional
    public Profile updateUser(UUID userId, String fullName, String role, CurrentUser actor) {
        SupabaseAdminClient.SupabaseUser updated = supabaseAdminClient.updateUser(userId, fullName, role);
        Profile profile = syncLocalProfile(updated);
        activityLogService.record(actor, null, "USER_UPDATE",
                "Cập nhật tài khoản " + profile.getEmail() + " -> " + profile.getRole());
        return profile;
    }

    @Transactional
    public Profile setBanned(UUID userId, boolean banned, CurrentUser actor) {
        if (actor != null && actor.id().equals(userId) && banned) {
            throw ApiException.badRequest("Không thể tự khóa tài khoản của chính mình");
        }
        SupabaseAdminClient.SupabaseUser updated = supabaseAdminClient.setUserBanned(userId, banned);
        Profile profile = syncLocalProfile(updated);
        activityLogService.record(actor, null, banned ? "USER_LOCK" : "USER_UNLOCK",
                (banned ? "Khóa" : "Mở khóa") + " tài khoản " + profile.getEmail());
        return profile;
    }

    public void resetPassword(UUID userId, String newPassword, CurrentUser actor) {
        if (newPassword == null || newPassword.length() < 6) {
            throw ApiException.badRequest("Mật khẩu mới phải có ít nhất 6 ký tự");
        }
        supabaseAdminClient.resetPassword(userId, newPassword);
        String email = profileRepository.findById(userId).map(Profile::getEmail).orElse(userId.toString());
        activityLogService.record(actor, null, "USER_RESET_PASSWORD", "Đặt lại mật khẩu cho " + email);
    }

    @Transactional
    public void deleteUser(UUID userId, CurrentUser actor) {
        if (actor != null && actor.id().equals(userId)) {
            throw ApiException.badRequest("Không thể tự xóa tài khoản của chính mình");
        }
        String email = profileRepository.findById(userId).map(Profile::getEmail).orElse(userId.toString());
        supabaseAdminClient.deleteUser(userId);
        profileRepository.findById(userId).ifPresent(profileRepository::delete);
        activityLogService.record(actor, null, "USER_DELETE", "Xóa tài khoản " + email);
    }

    public Profile syncLocalProfile(SupabaseAdminClient.SupabaseUser u) {
        Instant now = Instant.now();
        Profile profile = profileRepository.findById(u.id()).orElseGet(() -> {
            Profile p = new Profile();
            p.setId(u.id());
            p.setCreatedAt(now);
            return p;
        });
        profile.setEmail(u.email());
        profile.setFullName(u.fullName());
        profile.setRole(u.role());
        profile.setActive(u.active());
        profile.setUpdatedAt(now);
        return profileRepository.save(profile);
    }
}
