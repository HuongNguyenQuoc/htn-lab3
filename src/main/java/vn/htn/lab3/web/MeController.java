package vn.htn.lab3.web;

import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import vn.htn.lab3.config.CurrentUser;
import vn.htn.lab3.domain.Profile;
import vn.htn.lab3.repo.ProfileRepository;
import vn.htn.lab3.service.DeviceService;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/me")
public class MeController {

    private final ProfileRepository profileRepository;
    private final DeviceService deviceService;

    public MeController(ProfileRepository profileRepository, DeviceService deviceService) {
        this.profileRepository = profileRepository;
        this.deviceService = deviceService;
    }

    @GetMapping
    public Map<String, Object> me(@AuthenticationPrincipal Jwt jwt) {
        CurrentUser user = CurrentUser.from(jwt);
        Profile profile = profileRepository.findById(user.id()).orElse(null);
        List<DeviceService.DeviceView> devices = deviceService.listForUser(user, null);

        long farmCount = devices.stream().filter(d -> "farm".equals(d.type())).count();
        long ledCount = devices.stream().filter(d -> "led".equals(d.type())).count();

        Map<String, Object> out = new LinkedHashMap<>();
        out.put("id", user.id());
        out.put("email", user.email());
        out.put("fullName", profile != null ? profile.getFullName() : "");
        out.put("role", user.role());
        out.put("farmCount", farmCount);
        out.put("ledCount", ledCount);
        return out;
    }
}
