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
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import vn.htn.lab3.config.CurrentUser;
import vn.htn.lab3.domain.Alert;
import vn.htn.lab3.domain.FarmSettings;
import vn.htn.lab3.domain.Schedule;
import vn.htn.lab3.domain.Telemetry;
import vn.htn.lab3.service.ApiException;
import vn.htn.lab3.service.FarmService;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/farm/{uid}")
public class FarmController {

    private final FarmService farmService;

    public FarmController(FarmService farmService) {
        this.farmService = farmService;
    }

    public record ControlRequest(String target, Boolean state, Integer duration) {
    }

    public record ModeRequest(String mode) {
    }

    public record SettingsRequest(Double soilMin, Double soilMax, Double tempMax, Double lightMin, Double waterMin) {
    }

    public record ScheduleRequest(String name, String target, String action, String runTime,
                                  String daysOfWeek, Integer durationSec, Boolean enabled) {
    }

    public record ToggleRequest(Boolean enabled) {
    }

    @GetMapping("/latest")
    public FarmService.FarmLatestView latest(@PathVariable String uid, Authentication auth) {
        return farmService.getLatest(uid, CurrentUser.from(auth));
    }

    @GetMapping("/history")
    public List<Telemetry> history(@PathVariable String uid,
                                   @RequestParam(defaultValue = "24h") String range,
                                   Authentication auth) {
        return farmService.getHistory(uid, range, CurrentUser.from(auth));
    }

    @PostMapping("/control")
    public Map<String, Object> control(@PathVariable String uid, @RequestBody ControlRequest req, Authentication auth) {
        if (req.state() == null) {
            throw ApiException.badRequest("Thiếu trường 'state' (true/false)");
        }
        return farmService.sendControl(uid, req.target(), req.state(), req.duration(), CurrentUser.from(auth));
    }

    @PutMapping("/mode")
    public FarmSettings mode(@PathVariable String uid, @RequestBody ModeRequest req, Authentication auth) {
        return farmService.setMode(uid, req.mode(), CurrentUser.from(auth));
    }

    @PutMapping("/settings")
    public FarmSettings settings(@PathVariable String uid, @RequestBody SettingsRequest req, Authentication auth) {
        if (req.soilMin() == null || req.soilMax() == null || req.tempMax() == null
                || req.lightMin() == null || req.waterMin() == null) {
            throw ApiException.badRequest("Cần đủ 5 ngưỡng: soilMin, soilMax, tempMax, lightMin, waterMin");
        }
        return farmService.updateSettings(uid, req.soilMin(), req.soilMax(), req.tempMax(),
                req.lightMin(), req.waterMin(), CurrentUser.from(auth));
    }

    @GetMapping("/schedules")
    public List<Schedule> schedules(@PathVariable String uid, Authentication auth) {
        return farmService.listSchedules(uid, CurrentUser.from(auth));
    }

    @PostMapping("/schedules")
    @ResponseStatus(HttpStatus.CREATED)
    public Schedule createSchedule(@PathVariable String uid, @RequestBody ScheduleRequest req, Authentication auth) {
        return farmService.createSchedule(uid, req.name(), req.target(), req.action(), req.runTime(),
                req.daysOfWeek(), req.durationSec() == null ? 30 : req.durationSec(),
                req.enabled() == null || req.enabled(), CurrentUser.from(auth));
    }

    @PutMapping("/schedules/{id}")
    public Schedule toggleSchedule(@PathVariable String uid, @PathVariable Long id,
                                   @RequestBody ToggleRequest req, Authentication auth) {
        return farmService.toggleSchedule(uid, id, req.enabled() == null || req.enabled(), CurrentUser.from(auth));
    }

    @DeleteMapping("/schedules/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteSchedule(@PathVariable String uid, @PathVariable Long id, Authentication auth) {
        farmService.deleteSchedule(uid, id, CurrentUser.from(auth));
    }

    @GetMapping("/alerts")
    public List<Alert> alerts(@PathVariable String uid, Authentication auth) {
        return farmService.listAlerts(uid, CurrentUser.from(auth));
    }

    @PutMapping("/alerts/{id}/ack")
    public Alert ack(@PathVariable String uid, @PathVariable Long id, Authentication auth) {
        return farmService.acknowledgeAlert(uid, id, CurrentUser.from(auth));
    }
}
