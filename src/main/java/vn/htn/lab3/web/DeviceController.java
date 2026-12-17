package vn.htn.lab3.web;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;
import vn.htn.lab3.config.CurrentUser;
import vn.htn.lab3.service.DeviceService;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/devices")
public class DeviceController {

    private final DeviceService devices;

    public DeviceController(DeviceService devices) {
        this.devices = devices;
    }

    public record CreateDeviceBody(@NotBlank String uid, @NotBlank String type, String name, String location, UUID ownerId) {}
    public record UpdateDeviceBody(String name, String location) {}
    public record AssignBody(UUID ownerId) {}

    @GetMapping
    public List<DeviceService.DeviceView> list(
            @AuthenticationPrincipal Jwt jwt,
            @RequestParam(required = false) String type
    ) {
        return devices.listForUser(CurrentUser.from(jwt), type);
    }

    @PostMapping
    public DeviceService.DeviceView create(@AuthenticationPrincipal Jwt jwt, @Valid @RequestBody CreateDeviceBody body) {
        return devices.createDevice(body.uid(), body.type(), body.name(), body.location(), body.ownerId(), CurrentUser.from(jwt));
    }

    @PutMapping("/{uid}")
    public DeviceService.DeviceView update(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable String uid,
            @RequestBody UpdateDeviceBody body
    ) {
        return devices.updateDevice(uid, body.name(), body.location(), CurrentUser.from(jwt));
    }

    @PutMapping("/{uid}/assign")
    public DeviceService.DeviceView assign(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable String uid,
            @RequestBody AssignBody body
    ) {
        return devices.assignOwner(uid, body.ownerId(), CurrentUser.from(jwt));
    }

    @DeleteMapping("/{uid}")
    public void remove(@AuthenticationPrincipal Jwt jwt, @PathVariable String uid) {
        devices.deleteDevice(uid, CurrentUser.from(jwt));
    }
}
