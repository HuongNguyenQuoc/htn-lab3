package vn.htn.lab3.service;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;
import vn.htn.lab3.config.CurrentUser;
import vn.htn.lab3.domain.Device;
import vn.htn.lab3.domain.LedContent;
import vn.htn.lab3.mqtt.MqttGateway;
import vn.htn.lab3.repo.LedContentRepository;
import vn.htn.lab3.util.VietnameseTextUtil;

import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

@Service
public class LedService {

    private static final Set<String> VALID_EFFECTS = Set.of("SCROLL_LEFT", "SCROLL_RIGHT", "PRINT", "BLINK");

    private final DeviceService deviceService;
    private final LedContentRepository ledContentRepository;
    private final MqttGateway mqttGateway;
    private final ActivityLogService activityLogService;
    private final ObjectMapper objectMapper;

    public LedService(
            DeviceService deviceService,
            LedContentRepository ledContentRepository,
            MqttGateway mqttGateway,
            ActivityLogService activityLogService,
            ObjectMapper objectMapper
    ) {
        this.deviceService = deviceService;
        this.ledContentRepository = ledContentRepository;
        this.mqttGateway = mqttGateway;
        this.activityLogService = activityLogService;
        this.objectMapper = objectMapper;
    }

    public record PlaylistItem(
            String text,
            String effect,
            int speed,
            int pause
    ) {
    }

    public record LedContentView(
            String uid,
            String name,
            String location,
            boolean online,
            Instant lastSeen,
            List<PlaylistItem> playlist,
            List<PlaylistItem> asciiPlaylist,
            int brightness,
            boolean autoBrightness,
            boolean power,
            boolean scheduleEnabled,
            String onTime,
            String offTime,
            int version,
            Instant updatedAt
    ) {
    }

    public LedContentView getContent(String uid, CurrentUser user) {
        Device device = deviceService.requireDevice(uid, "led", user);
        LedContent content = getOrCreateContent(device);
        return toView(device, content);
    }

    @Transactional
    public LedContentView updateContent(
            String uid,
            List<PlaylistItem> playlist,
            Integer brightness,
            Boolean autoBrightness,
            Boolean power,
            CurrentUser user
    ) {
        Device device = deviceService.requireDevice(uid, "led", user);
        LedContent content = getOrCreateContent(device);

        if (playlist == null || playlist.isEmpty()) {
            throw ApiException.badRequest("Playlist phải có ít nhất 1 dòng nội dung");
        }
        if (playlist.size() > 10) {
            throw ApiException.badRequest("Playlist tối đa 10 dòng nội dung");
        }

        List<PlaylistItem> cleaned = new ArrayList<>();
        for (PlaylistItem item : playlist) {
            String text = item.text() == null ? "" : item.text().trim();
            if (text.isEmpty()) {
                throw ApiException.badRequest("Nội dung hiển thị không được để trống");
            }
            if (text.length() > 120) {
                text = text.substring(0, 120);
            }
            String effect = item.effect() == null ? "SCROLL_LEFT" : item.effect().trim().toUpperCase();
            if (!VALID_EFFECTS.contains(effect)) {
                effect = "SCROLL_LEFT";
            }
            int speed = Math.max(15, Math.min(item.speed() <= 0 ? 55 : item.speed(), 200));
            int pause = Math.max(0, Math.min(item.pause() < 0 ? 1500 : item.pause(), 10000));
            cleaned.add(new PlaylistItem(text, effect, speed, pause));
        }

        content.setPlaylistJson(objectMapper.writeValueAsString(cleaned));
        if (brightness != null) {
            content.setBrightness(Math.max(0, Math.min(brightness, 15)));
        }
        if (autoBrightness != null) {
            content.setAutoBrightness(autoBrightness);
        }
        if (power != null) {
            content.setPower(power);
        }
        content.setVersion(content.getVersion() + 1);
        content.setUpdatedAt(Instant.now());
        LedContent saved = ledContentRepository.save(content);

        publishContent(device, saved);
        activityLogService.record(user, device.getUid(), "LED_UPDATE",
                "Cập nhật playlist (" + cleaned.size() + " mục), độ sáng " + saved.getBrightness()
                        + ", v" + saved.getVersion());
        return toView(device, saved);
    }

    @Transactional
    public LedContentView setPower(String uid, boolean power, CurrentUser user) {
        Device device = deviceService.requireDevice(uid, "led", user);
        LedContent content = getOrCreateContent(device);
        content.setPower(power);
        content.setVersion(content.getVersion() + 1);
        content.setUpdatedAt(Instant.now());
        LedContent saved = ledContentRepository.save(content);

        publishContent(device, saved);
        activityLogService.record(user, device.getUid(), "LED_POWER",
                (power ? "Bật" : "Tắt") + " bảng LED (v" + saved.getVersion() + ")");
        return toView(device, saved);
    }

    @Transactional
    public LedContentView updateSchedule(String uid, boolean enabled, String onTime, String offTime, CurrentUser user) {
        Device device = deviceService.requireDevice(uid, "led", user);
        if (enabled) {
            validateTime(onTime, "Giờ bật");
            validateTime(offTime, "Giờ tắt");
        }
        LedContent content = getOrCreateContent(device);
        content.setScheduleEnabled(enabled);
        if (onTime != null && !onTime.isBlank()) {
            validateTime(onTime, "Giờ bật");
            content.setOnTime(onTime.trim());
        }
        if (offTime != null && !offTime.isBlank()) {
            validateTime(offTime, "Giờ tắt");
            content.setOffTime(offTime.trim());
        }
        content.setUpdatedAt(Instant.now());
        LedContent saved = ledContentRepository.save(content);

        activityLogService.record(user, device.getUid(), "LED_SCHEDULE",
                enabled ? ("Bật lịch hoạt động " + saved.getOnTime() + " - " + saved.getOffTime())
                        : "Tắt lịch hoạt động LED");
        return toView(device, saved);
    }

    public void publishContent(Device device, LedContent content) {
        List<PlaylistItem> original = parsePlaylist(content.getPlaylistJson());
        List<PlaylistItem> ascii = toAsciiPlaylist(original);

        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("playlist", ascii);
        payload.put("brightness", content.getBrightness());
        payload.put("autoBrightness", content.isAutoBrightness());
        payload.put("power", content.isPower());
        payload.put("version", content.getVersion());

        mqttGateway.publish("led/" + device.getUid() + "/content", objectMapper.writeValueAsString(payload), true);
    }

    private LedContent getOrCreateContent(Device device) {
        return ledContentRepository.findById(device.getId()).orElseGet(() -> {
            deviceService.ensureDeviceDefaults(device);
            return ledContentRepository.findById(device.getId()).orElseThrow();
        });
    }

    private List<PlaylistItem> parsePlaylist(String json) {
        try {
            if (json == null || json.isBlank()) {
                return List.of();
            }
            return objectMapper.readValue(json, new TypeReference<List<PlaylistItem>>() {});
        } catch (Exception ex) {
            return List.of();
        }
    }

    private List<PlaylistItem> toAsciiPlaylist(List<PlaylistItem> items) {
        return items.stream()
                .map(i -> new PlaylistItem(
                        VietnameseTextUtil.toAscii(i.text()),
                        i.effect(),
                        i.speed(),
                        i.pause()
                ))
                .toList();
    }

    private void validateTime(String t, String label) {
        if (t == null || !t.trim().matches("^([01]\\d|2[0-3]):[0-5]\\d$")) {
            throw ApiException.badRequest(label + " phải theo định dạng HH:mm (ví dụ 07:00)");
        }
    }

    private LedContentView toView(Device d, LedContent c) {
        List<PlaylistItem> playlist = parsePlaylist(c.getPlaylistJson());
        return new LedContentView(
                d.getUid(),
                d.getName(),
                d.getLocation(),
                d.isOnline(),
                d.getLastSeen(),
                playlist,
                toAsciiPlaylist(playlist),
                c.getBrightness(),
                c.isAutoBrightness(),
                c.isPower(),
                c.isScheduleEnabled(),
                c.getOnTime(),
                c.getOffTime(),
                c.getVersion(),
                c.getUpdatedAt()
        );
    }
}
