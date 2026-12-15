package vn.htn.lab3.service;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.ObjectMapper;
import vn.htn.lab3.config.CurrentUser;
import vn.htn.lab3.domain.Alert;
import vn.htn.lab3.domain.Device;
import vn.htn.lab3.domain.FarmSettings;
import vn.htn.lab3.domain.Schedule;
import vn.htn.lab3.domain.Telemetry;
import vn.htn.lab3.mqtt.MqttGateway;
import vn.htn.lab3.repo.AlertRepository;
import vn.htn.lab3.repo.FarmSettingsRepository;
import vn.htn.lab3.repo.ScheduleRepository;
import vn.htn.lab3.repo.TelemetryRepository;

import java.time.Duration;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

@Service
public class FarmService {

    private static final Set<String> VALID_TARGETS = Set.of("pump", "fan", "lamp");

    private final DeviceService deviceService;
    private final TelemetryRepository telemetryRepository;
    private final FarmSettingsRepository farmSettingsRepository;
    private final ScheduleRepository scheduleRepository;
    private final AlertRepository alertRepository;
    private final MqttGateway mqttGateway;
    private final ActivityLogService activityLogService;
    private final ObjectMapper objectMapper;

    public FarmService(
            DeviceService deviceService,
            TelemetryRepository telemetryRepository,
            FarmSettingsRepository farmSettingsRepository,
            ScheduleRepository scheduleRepository,
            AlertRepository alertRepository,
            MqttGateway mqttGateway,
            ActivityLogService activityLogService,
            ObjectMapper objectMapper
    ) {
        this.deviceService = deviceService;
        this.telemetryRepository = telemetryRepository;
        this.farmSettingsRepository = farmSettingsRepository;
        this.scheduleRepository = scheduleRepository;
        this.alertRepository = alertRepository;
        this.mqttGateway = mqttGateway;
        this.activityLogService = activityLogService;
        this.objectMapper = objectMapper;
    }

    public record FarmLatestView(
            String uid,
            String name,
            String location,
            boolean online,
            Instant lastSeen,
            Telemetry telemetry,
            FarmSettings settings
    ) {
    }

    public FarmLatestView getLatest(String uid, CurrentUser user) {
        Device device = deviceService.requireDevice(uid, "farm", user);
        Telemetry latest = telemetryRepository.findTopByDeviceIdOrderByTsDesc(device.getId()).orElse(null);
        FarmSettings settings = getOrCreateSettings(device);
        return new FarmLatestView(
                device.getUid(),
                device.getName(),
                device.getLocation(),
                device.isOnline(),
                device.getLastSeen(),
                latest,
                settings
        );
    }

    public List<Telemetry> getHistory(String uid, String range, CurrentUser user) {
        Device device = deviceService.requireDevice(uid, "farm", user);
        Duration duration = switch (range == null ? "24h" : range.toLowerCase()) {
            case "1h" -> Duration.ofHours(1);
            case "7d" -> Duration.ofDays(7);
            default -> Duration.ofHours(24);
        };
        Instant since = Instant.now().minus(duration);
        return telemetryRepository.findByDeviceIdAndTsAfterOrderByTsAsc(device.getId(), since);
    }

    @Transactional
    public Map<String, Object> sendControl(String uid, String target, boolean state, Integer durationSec, CurrentUser user) {
        Device device = deviceService.requireDevice(uid, "farm", user);
        String cleanTarget = target == null ? "" : target.trim().toLowerCase();
        if (!VALID_TARGETS.contains(cleanTarget)) {
            throw ApiException.badRequest("Thiết bị điều khiển phải là pump, fan hoặc lamp");
        }
        int dur = durationSec == null ? 0 : Math.max(0, Math.min(durationSec, 3600));

        // Manual relay click automatically switches farm mode to MANUAL
        FarmSettings settings = getOrCreateSettings(device);
        if (!"MANUAL".equals(settings.getMode())) {
            settings.setMode("MANUAL");
            settings.setUpdatedAt(Instant.now());
            farmSettingsRepository.save(settings);
            publishFarmConfig(device, settings);
        }

        Map<String, Object> cmd = new LinkedHashMap<>();
        cmd.put("mode", "MANUAL");
        cmd.put("target", cleanTarget);
        cmd.put("state", state);
        if (dur > 0) {
            cmd.put("duration", dur);
        }
        mqttGateway.publish("farm/" + device.getUid() + "/cmd", objectMapper.writeValueAsString(cmd), false);

        activityLogService.record(user, device.getUid(), "FARM_CONTROL",
                String.format("Điều khiển %s -> %s%s (chuyển MANUAL)",
                        cleanTarget, state ? "BẬT" : "TẮT", dur > 0 ? " trong " + dur + "s" : ""));
        return cmd;
    }

    @Transactional
    public FarmSettings setMode(String uid, String mode, CurrentUser user) {
        Device device = deviceService.requireDevice(uid, "farm", user);
        String normalized = mode == null ? "" : mode.trim().toUpperCase();
        if (!"AUTO".equals(normalized) && !"MANUAL".equals(normalized)) {
            throw ApiException.badRequest("Chế độ phải là AUTO hoặc MANUAL");
        }
        FarmSettings settings = getOrCreateSettings(device);
        settings.setMode(normalized);
        settings.setUpdatedAt(Instant.now());
        FarmSettings saved = farmSettingsRepository.save(settings);

        mqttGateway.publish("farm/" + device.getUid() + "/cmd",
                objectMapper.writeValueAsString(Map.of("mode", normalized)), false);
        publishFarmConfig(device, saved);

        activityLogService.record(user, device.getUid(), "FARM_MODE", "Đổi chế độ sang " + normalized);
        return saved;
    }

    @Transactional
    public FarmSettings updateSettings(
            String uid,
            double soilMin,
            double soilMax,
            double tempMax,
            double lightMin,
            double waterMin,
            CurrentUser user
    ) {
        Device device = deviceService.requireDevice(uid, "farm", user);
        if (soilMin < 0 || soilMax > 100 || soilMin >= soilMax) {
            throw ApiException.badRequest("Ngưỡng độ ẩm đất không hợp lệ (cần 0 <= soilMin < soilMax <= 100)");
        }
        if (waterMin < 0 || waterMin > 100) {
            throw ApiException.badRequest("Ngưỡng mực nước tối thiểu phải trong khoảng 0-100%");
        }
        FarmSettings settings = getOrCreateSettings(device);
        settings.setSoilMin(soilMin);
        settings.setSoilMax(soilMax);
        settings.setTempMax(tempMax);
        settings.setLightMin(lightMin);
        settings.setWaterMin(waterMin);
        settings.setUpdatedAt(Instant.now());
        FarmSettings saved = farmSettingsRepository.save(settings);

        publishFarmConfig(device, saved);
        activityLogService.record(user, device.getUid(), "FARM_SETTINGS",
                String.format("Cập nhật ngưỡng: đất %.0f-%.0f%%, nhiệt %.1f°C, sáng %.0f lux, nước %.0f%%",
                        soilMin, soilMax, tempMax, lightMin, waterMin));
        return saved;
    }

    public void publishFarmConfig(Device device, FarmSettings s) {
        Map<String, Object> cfg = new LinkedHashMap<>();
        cfg.put("mode", s.getMode());
        cfg.put("soilMin", s.getSoilMin());
        cfg.put("soilMax", s.getSoilMax());
        cfg.put("tempMax", s.getTempMax());
        cfg.put("lightMin", s.getLightMin());
        cfg.put("waterMin", s.getWaterMin());
        mqttGateway.publish("farm/" + device.getUid() + "/config", objectMapper.writeValueAsString(cfg), true);
    }

    public List<Schedule> listSchedules(String uid, CurrentUser user) {
        Device device = deviceService.requireDevice(uid, "farm", user);
        return scheduleRepository.findByDeviceIdOrderByRunTimeAscIdAsc(device.getId());
    }

    @Transactional
    public Schedule createSchedule(
            String uid,
            String name,
            String target,
            String action,
            String runTime,
            String daysOfWeek,
            int durationSec,
            boolean enabled,
            CurrentUser user
    ) {
        Device device = deviceService.requireDevice(uid, "farm", user);
        String cleanTarget = target == null ? "" : target.trim().toLowerCase();
        if (!VALID_TARGETS.contains(cleanTarget)) {
            throw ApiException.badRequest("Target phải là pump, fan hoặc lamp");
        }
        String cleanAction = action == null ? "ON" : action.trim().toUpperCase();
        if (!"ON".equals(cleanAction) && !"OFF".equals(cleanAction)) {
            throw ApiException.badRequest("Action phải là ON hoặc OFF");
        }
        if (runTime == null || !runTime.matches("^([01]\\d|2[0-3]):[0-5]\\d$")) {
            throw ApiException.badRequest("Giờ chạy phải theo định dạng HH:mm (ví dụ 06:30)");
        }
        Schedule schedule = new Schedule();
        schedule.setDeviceId(device.getId());
        schedule.setName(name == null || name.isBlank() ? "Lịch " + cleanTarget + " " + runTime : name.trim());
        schedule.setTarget(cleanTarget);
        schedule.setAction(cleanAction);
        schedule.setRunTime(runTime);
        schedule.setDaysOfWeek(daysOfWeek == null || daysOfWeek.isBlank() ? "1,2,3,4,5,6,7" : daysOfWeek.trim());
        schedule.setDurationSec(Math.max(0, Math.min(durationSec, 3600)));
        schedule.setEnabled(enabled);
        schedule.setCreatedAt(Instant.now());
        Schedule saved = scheduleRepository.save(schedule);

        activityLogService.record(user, device.getUid(), "SCHEDULE_CREATE",
                saved.getName() + " (" + saved.getRunTime() + ")");
        return saved;
    }

    @Transactional
    public Schedule toggleSchedule(String uid, Long scheduleId, boolean enabled, CurrentUser user) {
        Device device = deviceService.requireDevice(uid, "farm", user);
        Schedule schedule = scheduleRepository.findById(scheduleId)
                .filter(s -> s.getDeviceId().equals(device.getId()))
                .orElseThrow(() -> ApiException.notFound("Không tìm thấy lịch hẹn"));
        schedule.setEnabled(enabled);
        return scheduleRepository.save(schedule);
    }

    @Transactional
    public void deleteSchedule(String uid, Long scheduleId, CurrentUser user) {
        Device device = deviceService.requireDevice(uid, "farm", user);
        Schedule schedule = scheduleRepository.findById(scheduleId)
                .filter(s -> s.getDeviceId().equals(device.getId()))
                .orElseThrow(() -> ApiException.notFound("Không tìm thấy lịch hẹn"));
        scheduleRepository.delete(schedule);
        activityLogService.record(user, device.getUid(), "SCHEDULE_DELETE", "Xóa lịch " + schedule.getName());
    }

    public List<Alert> listAlerts(String uid, CurrentUser user) {
        Device device = deviceService.requireDevice(uid, "farm", user);
        return alertRepository.findTop50ByDeviceIdOrderByCreatedAtDesc(device.getId());
    }

    @Transactional
    public Alert acknowledgeAlert(String uid, Long alertId, CurrentUser user) {
        Device device = deviceService.requireDevice(uid, "farm", user);
        Alert alert = alertRepository.findById(alertId)
                .filter(a -> a.getDeviceId().equals(device.getId()))
                .orElseThrow(() -> ApiException.notFound("Không tìm thấy cảnh báo"));
        alert.setAcknowledged(true);
        alert.setAcknowledgedAt(Instant.now());
        return alertRepository.save(alert);
    }

    private FarmSettings getOrCreateSettings(Device device) {
        return farmSettingsRepository.findById(device.getId()).orElseGet(() -> {
            deviceService.ensureDeviceDefaults(device);
            return farmSettingsRepository.findById(device.getId()).orElseThrow();
        });
    }
}
