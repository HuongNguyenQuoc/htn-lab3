package vn.htn.lab3.service;

import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import vn.htn.lab3.domain.Device;
import vn.htn.lab3.repo.DeviceRepository;

import java.time.Duration;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Service
public class PresenceService {

    private static final Duration OFFLINE_TIMEOUT = Duration.ofSeconds(30);

    private final DeviceRepository deviceRepository;
    private final AlertService alertService;
    private final RealtimePublisher realtimePublisher;

    public PresenceService(
            DeviceRepository deviceRepository,
            AlertService alertService,
            RealtimePublisher realtimePublisher
    ) {
        this.deviceRepository = deviceRepository;
        this.alertService = alertService;
        this.realtimePublisher = realtimePublisher;
    }

    @Scheduled(fixedRate = 10_000)
    @Transactional
    public void checkOfflineDevices() {
        Instant cutoff = Instant.now().minus(OFFLINE_TIMEOUT);
        List<Device> stale = deviceRepository.findByOnlineTrueAndLastSeenBefore(cutoff);
        for (Device device : stale) {
            device.setOnline(false);
            device.setUpdatedAt(Instant.now());
            deviceRepository.save(device);

            alertService.raiseDeviceOffline(device);
            Map<String, Object> data = new LinkedHashMap<>();
            data.put("online", false);
            data.put("lastSeen", device.getLastSeen());
            String eventType = "led".equals(device.getType()) ? "led-status" : "status";
            realtimePublisher.publishDeviceEvent(device.getUid(), eventType, data);
        }
    }
}
