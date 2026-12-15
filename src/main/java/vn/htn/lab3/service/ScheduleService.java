package vn.htn.lab3.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.ObjectMapper;
import vn.htn.lab3.domain.Device;
import vn.htn.lab3.domain.LedContent;
import vn.htn.lab3.domain.Schedule;
import vn.htn.lab3.mqtt.MqttGateway;
import vn.htn.lab3.repo.DeviceRepository;
import vn.htn.lab3.repo.LedContentRepository;
import vn.htn.lab3.repo.ScheduleRepository;

import java.time.Instant;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Service
public class ScheduleService {

    private static final Logger log = LoggerFactory.getLogger(ScheduleService.class);
    private static final ZoneId VN_ZONE = ZoneId.of("Asia/Ho_Chi_Minh");
    private static final DateTimeFormatter HH_MM = DateTimeFormatter.ofPattern("HH:mm");

    private final ScheduleRepository scheduleRepository;
    private final DeviceRepository deviceRepository;
    private final LedContentRepository ledContentRepository;
    private final LedService ledService;
    private final MqttGateway mqttGateway;
    private final ActivityLogService activityLogService;
    private final ObjectMapper objectMapper;

    public ScheduleService(
            ScheduleRepository scheduleRepository,
            DeviceRepository deviceRepository,
            LedContentRepository ledContentRepository,
            LedService ledService,
            MqttGateway mqttGateway,
            ActivityLogService activityLogService,
            ObjectMapper objectMapper
    ) {
        this.scheduleRepository = scheduleRepository;
        this.deviceRepository = deviceRepository;
        this.ledContentRepository = ledContentRepository;
        this.ledService = ledService;
        this.mqttGateway = mqttGateway;
        this.activityLogService = activityLogService;
        this.objectMapper = objectMapper;
    }

    @Scheduled(fixedRate = 30_000)
    @Transactional
    public void tick() {
        ZonedDateTime nowVn = ZonedDateTime.now(VN_ZONE);
        String currentHHmm = nowVn.format(HH_MM);
        String currentDow = String.valueOf(nowVn.getDayOfWeek().getValue());

        runFarmSchedules(nowVn, currentHHmm, currentDow);
        runLedOperatingHours(nowVn.toLocalTime());
    }

    private void runFarmSchedules(ZonedDateTime nowVn, String currentHHmm, String currentDow) {
        List<Schedule> enabled = scheduleRepository.findByEnabledTrue();
        for (Schedule s : enabled) {
            if (!currentHHmm.equals(s.getRunTime())) {
                continue;
            }
            boolean dayMatches = Arrays.stream(s.getDaysOfWeek().split(","))
                    .map(String::trim)
                    .anyMatch(currentDow::equals);
            if (!dayMatches) {
                continue;
            }
            if (s.getLastRunAt() != null) {
                String lastMinute = s.getLastRunAt().atZone(VN_ZONE).format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm"));
                String thisMinute = nowVn.format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm"));
                if (thisMinute.equals(lastMinute)) {
                    continue;
                }
            }

            deviceRepository.findById(s.getDeviceId()).ifPresent(device -> {
                Map<String, Object> cmd = new LinkedHashMap<>();
                cmd.put("target", s.getTarget());
                cmd.put("state", "ON".equalsIgnoreCase(s.getAction()));
                if (s.getDurationSec() > 0) {
                    cmd.put("duration", s.getDurationSec());
                }
                cmd.put("scheduled", true);

                mqttGateway.publish("farm/" + device.getUid() + "/cmd",
                        objectMapper.writeValueAsString(cmd), false);
                s.setLastRunAt(Instant.now());
                scheduleRepository.save(s);

                activityLogService.record(null, device.getUid(), "SCHEDULE_RUN",
                        "Chạy lịch '" + s.getName() + "' (" + s.getTarget() + " " + s.getAction() + ")");
                log.info("Executed farm schedule '{}' on {}", s.getName(), device.getUid());
            });
        }
    }

    private void runLedOperatingHours(LocalTime now) {
        List<LedContent> scheduled = ledContentRepository.findByScheduleEnabledTrue();
        for (LedContent content : scheduled) {
            if (content.getOnTime() == null || content.getOffTime() == null) {
                continue;
            }
            try {
                LocalTime on = LocalTime.parse(content.getOnTime());
                LocalTime off = LocalTime.parse(content.getOffTime());
                boolean shouldBeOn = isInsideWindow(now, on, off);
                if (shouldBeOn != content.isPower()) {
                    Device device = deviceRepository.findById(content.getDeviceId()).orElse(null);
                    if (device == null) {
                        continue;
                    }
                    content.setPower(shouldBeOn);
                    content.setVersion(content.getVersion() + 1);
                    content.setUpdatedAt(Instant.now());
                    ledContentRepository.save(content);
                    ledService.publishContent(device, content);

                    activityLogService.record(null, device.getUid(), "LED_SCHEDULE_POWER",
                            "Lịch tự động " + (shouldBeOn ? "BẬT" : "TẮT") + " bảng LED");
                }
            } catch (Exception ex) {
                log.debug("Skipping invalid LED schedule times for deviceId={}: {}", content.getDeviceId(), ex.getMessage());
            }
        }
    }

    private boolean isInsideWindow(LocalTime now, LocalTime on, LocalTime off) {
        if (on.equals(off)) {
            return true;
        }
        if (on.isBefore(off)) {
            return !now.isBefore(on) && now.isBefore(off);
        }
        // Overnight window (e.g., 20:00 -> 06:00)
        return !now.isBefore(on) || now.isBefore(off);
    }
}
