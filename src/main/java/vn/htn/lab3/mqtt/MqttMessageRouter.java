package vn.htn.lab3.mqtt;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import vn.htn.lab3.config.AppProperties;
import vn.htn.lab3.domain.Device;
import vn.htn.lab3.domain.FarmSettings;
import vn.htn.lab3.domain.Telemetry;
import vn.htn.lab3.repo.DeviceRepository;
import vn.htn.lab3.repo.FarmSettingsRepository;
import vn.htn.lab3.repo.TelemetryRepository;
import vn.htn.lab3.service.AlertService;
import vn.htn.lab3.service.RealtimePublisher;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;

@Component
public class MqttMessageRouter {

    private static final Logger log = LoggerFactory.getLogger(MqttMessageRouter.class);

    private final AppProperties props;
    private final ObjectMapper objectMapper;
    private final DeviceRepository deviceRepository;
    private final TelemetryRepository telemetryRepository;
    private final FarmSettingsRepository farmSettingsRepository;
    private final AlertService alertService;
    private final RealtimePublisher realtimePublisher;

    public MqttMessageRouter(
            AppProperties props,
            ObjectMapper objectMapper,
            DeviceRepository deviceRepository,
            TelemetryRepository telemetryRepository,
            FarmSettingsRepository farmSettingsRepository,
            AlertService alertService,
            RealtimePublisher realtimePublisher
    ) {
        this.props = props;
        this.objectMapper = objectMapper;
        this.deviceRepository = deviceRepository;
        this.telemetryRepository = telemetryRepository;
        this.farmSettingsRepository = farmSettingsRepository;
        this.alertService = alertService;
        this.realtimePublisher = realtimePublisher;
    }

    public void handleIncoming(String topic, String payload) {
        try {
            String prefix = props.mqtt().normalizedPrefix() + "/";
            if (!topic.startsWith(prefix)) {
                return;
            }
            String relative = topic.substring(prefix.length());
            String[] parts = relative.split("/");
            if (parts.length != 3) {
                return;
            }
            String category = parts[0]; // farm | led
            String uid = parts[1];
            String kind = parts[2];     // telemetry | status

            Optional<Device> deviceOpt = deviceRepository.findByUid(uid);
            if (deviceOpt.isEmpty()) {
                log.debug("Ignoring MQTT message for unknown device uid={}", uid);
                return;
            }
            Device device = deviceOpt.get();

            if ("farm".equals(category) && "telemetry".equals(kind)) {
                handleFarmTelemetry(device, payload);
            } else if ("status".equals(kind)) {
                handleDeviceStatus(device, category, payload);
            }
        } catch (Exception ex) {
            log.warn("Failed to process MQTT message on {}: {}", topic, ex.getMessage());
        }
    }

    private void handleFarmTelemetry(Device device, String payload) {
        JsonNode json = objectMapper.readTree(payload);
        Instant now = Instant.now();

        Telemetry t = new Telemetry();
        t.setDeviceId(device.getId());
        t.setTs(now);
        t.setTemp(readDouble(json, "temp"));
        t.setHum(readDouble(json, "hum"));
        t.setLux(readDouble(json, "lux"));
        t.setSoil(readDouble(json, "soil"));
        t.setWater(readDouble(json, "water"));
        t.setPump(json.path("pump").asBoolean(false));
        t.setFan(json.path("fan").asBoolean(false));
        t.setLamp(json.path("lamp").asBoolean(false));
        String mode = json.path("mode").asText("AUTO").toUpperCase();
        t.setMode("MANUAL".equals(mode) ? "MANUAL" : "AUTO");

        Telemetry saved = telemetryRepository.save(t);

        boolean wasOffline = !device.isOnline();
        device.setOnline(true);
        device.setLastSeen(now);
        device.setUpdatedAt(now);
        deviceRepository.save(device);

        FarmSettings settings = farmSettingsRepository.findById(device.getId()).orElse(null);
        if (settings != null && !settings.getMode().equals(t.getMode())) {
            settings.setMode(t.getMode());
            settings.setUpdatedAt(now);
            farmSettingsRepository.save(settings);
        }

        alertService.evaluateTelemetry(device, saved, settings);
        realtimePublisher.publishDeviceEvent(device.getUid(), "telemetry", saved);

        if (wasOffline) {
            publishStatusEvent(device, "status", null);
        }
    }

    private void handleDeviceStatus(Device device, String category, String payload) {
        Instant now = Instant.now();
        boolean online = true;
        JsonNode parsed = null;
        try {
            parsed = objectMapper.readTree(payload);
            if (parsed.has("online")) {
                online = parsed.path("online").asBoolean(true);
            } else if (parsed.has("status")) {
                online = !"offline".equalsIgnoreCase(parsed.path("status").asText());
            }
        } catch (Exception ex) {
            online = !"offline".equalsIgnoreCase(payload.trim());
        }

        device.setOnline(online);
        if (online) {
            device.setLastSeen(now);
        }
        device.setStatusJson(payload);
        device.setUpdatedAt(now);
        deviceRepository.save(device);

        String eventType = "led".equals(category) ? "led-status" : "status";
        publishStatusEvent(device, eventType, parsed);
    }

    private void publishStatusEvent(Device device, String eventType, JsonNode extra) {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("online", device.isOnline());
        data.put("lastSeen", device.getLastSeen());
        if (extra != null) {
            data.put("info", extra);
        }
        realtimePublisher.publishDeviceEvent(device.getUid(), eventType, data);
    }

    private Double readDouble(JsonNode json, String field) {
        JsonNode node = json.get(field);
        return (node != null && node.isNumber()) ? node.asDouble() : null;
    }
}
