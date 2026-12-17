package vn.htn.lab3.web;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;
import vn.htn.lab3.config.CurrentUser;
import vn.htn.lab3.domain.Alert;
import vn.htn.lab3.domain.FarmSettings;
import vn.htn.lab3.domain.Schedule;
import vn.htn.lab3.domain.Telemetry;
import vn.htn.lab3.service.FarmService;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/farm/{uid}")
public class FarmController {

    private final FarmService farm;

    public FarmController(FarmService farm) {
        this.farm = farm;
    }

    public record ControlBody(@NotBlank String target, boolean state, Integer duration) {}
    public record ModeBody(@NotBlank String mode) {}
    public record SettingsBody(double soilMin, double soilMax, double tempMax, double lightMin, double waterMin) {}
    public record ScheduleBody(
            String name,
            @NotBlank String target,
            String action,
            @NotBlank String runTime,
            String daysOfWeek,
            int durationSec,
            Boolean enabled
    ) {}
    public record ToggleBody(boolean enabled) {}

    @GetMapping("/latest")
    public FarmService.FarmLatestView latest(@AuthenticationPrincipal Jwt jwt, @PathVariable String uid) {
        return farm.getLatest(uid, CurrentUser.from(jwt));
    }

    @GetMapping("/history")
    public List<Telemetry> history(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable String uid,
            @RequestParam(defaultValue = "24h") String range
    ) {
        return farm.getHistory(uid, range, CurrentUser.from(jwt));
    }

    @PostMapping("/control")
    public Map<String, Object> control(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable String uid,
            @Valid @RequestBody ControlBody body
    ) {
        return farm.sendControl(uid, body.target(), body.state(), body.duration(), CurrentUser.from(jwt));
    }

    @PutMapping("/mode")
    public FarmSettings mode(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable String uid,
            @Valid @RequestBody ModeBody body
    ) {
        return farm.setMode(uid, body.mode(), CurrentUser.from(jwt));
    }

    @PutMapping("/settings")
    public FarmSettings settings(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable String uid,
            @RequestBody SettingsBody body
    ) {
        return farm.updateSettings(uid, body.soilMin(), body.soilMax(), body.tempMax(), body.lightMin(), body.waterMin(), CurrentUser.from(jwt));
    }

    @GetMapping("/schedules")
    public List<Schedule> listSchedules(@AuthenticationPrincipal Jwt jwt, @PathVariable String uid) {
        return farm.listSchedules(uid, CurrentUser.from(jwt));
    }

    @PostMapping("/schedules")
    public Schedule createSchedule(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable String uid,
            @Valid @RequestBody ScheduleBody body
    ) {
        boolean isEnabled = body.enabled() == null || body.enabled();
        return farm.createSchedule(uid, body.name(), body.target(), body.action(), body.runTime(), body.daysOfWeek(), body.durationSec(), isEnabled, CurrentUser.from(jwt));
    }

    @PutMapping("/schedules/{scheduleId}")
    public Schedule toggleSchedule(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable String uid,
            @PathVariable Long scheduleId,
            @RequestBody ToggleBody body
    ) {
        return farm.toggleSchedule(uid, scheduleId, body.enabled(), CurrentUser.from(jwt));
    }

    @DeleteMapping("/schedules/{scheduleId}")
    public void deleteSchedule(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable String uid,
            @PathVariable Long scheduleId
    ) {
        farm.deleteSchedule(uid, scheduleId, CurrentUser.from(jwt));
    }

    @GetMapping("/alerts")
    public List<Alert> listAlerts(@AuthenticationPrincipal Jwt jwt, @PathVariable String uid) {
        return farm.listAlerts(uid, CurrentUser.from(jwt));
    }

    @PutMapping("/alerts/{alertId}/ack")
    public Alert acknowledgeAlert(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable String uid,
            @PathVariable Long alertId
    ) {
        return farm.acknowledgeAlert(uid, alertId, CurrentUser.from(jwt));
    }
}
