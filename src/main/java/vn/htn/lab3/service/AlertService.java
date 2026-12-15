package vn.htn.lab3.service;

import org.springframework.stereotype.Service;
import vn.htn.lab3.domain.Alert;
import vn.htn.lab3.domain.Device;
import vn.htn.lab3.domain.FarmSettings;
import vn.htn.lab3.domain.Telemetry;
import vn.htn.lab3.repo.AlertRepository;

import java.time.Duration;
import java.time.Instant;

@Service
public class AlertService {

    private static final Duration COOLDOWN = Duration.ofMinutes(5);

    private final AlertRepository alertRepository;
    private final RealtimePublisher realtimePublisher;

    public AlertService(AlertRepository alertRepository, RealtimePublisher realtimePublisher) {
        this.alertRepository = alertRepository;
        this.realtimePublisher = realtimePublisher;
    }

    public void evaluateTelemetry(Device device, Telemetry t, FarmSettings settings) {
        if (settings == null) {
            return;
        }
        if (t.getWater() != null && t.getWater() < settings.getWaterMin()) {
            raiseIfNotRecent(
                    device,
                    "CRITICAL",
                    "LOW_WATER",
                    String.format("Mực nước bồn thấp (%.1f%% < %.1f%%). Bơm bị khóa để chống chạy khô!",
                            t.getWater(), settings.getWaterMin())
            );
        }
        if (t.getTemp() != null && t.getTemp() > settings.getTempMax()) {
            raiseIfNotRecent(
                    device,
                    "WARN",
                    "HIGH_TEMP",
                    String.format("Nhiệt độ cao (%.1f°C > %.1f°C).", t.getTemp(), settings.getTempMax())
            );
        }
        if (t.getSoil() != null && t.getSoil() < settings.getSoilMin()) {
            raiseIfNotRecent(
                    device,
                    "INFO",
                    "LOW_SOIL",
                    String.format("Độ ẩm đất thấp (%.1f%% < %.1f%%).", t.getSoil(), settings.getSoilMin())
            );
        }
    }

    public void raiseDeviceOffline(Device device) {
        raiseIfNotRecent(
                device,
                "WARN",
                "DEVICE_OFFLINE",
                "Thiết bị " + device.getName() + " (" + device.getUid() + ") đã mất kết nối quá 30 giây."
        );
    }

    public void raiseIfNotRecent(Device device, String level, String code, String message) {
        Instant since = Instant.now().minus(COOLDOWN);
        if (alertRepository.existsByDeviceIdAndCodeAndCreatedAtAfter(device.getId(), code, since)) {
            return;
        }
        Alert alert = new Alert();
        alert.setDeviceId(device.getId());
        alert.setLevel(level);
        alert.setCode(code);
        alert.setMessage(message);
        alert.setAcknowledged(false);
        alert.setCreatedAt(Instant.now());
        Alert saved = alertRepository.save(alert);
        realtimePublisher.publishDeviceEvent(device.getUid(), "alert", saved);
    }
}
