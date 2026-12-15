package vn.htn.lab3.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import vn.htn.lab3.repo.TelemetryRepository;

import java.time.Duration;
import java.time.Instant;

@Service
public class RetentionService {

    private static final Logger log = LoggerFactory.getLogger(RetentionService.class);

    private final TelemetryRepository telemetryRepository;

    public RetentionService(TelemetryRepository telemetryRepository) {
        this.telemetryRepository = telemetryRepository;
    }

    @Scheduled(cron = "0 0 * * * *")
    @Transactional
    public void pruneOldTelemetry() {
        Instant cutoff = Instant.now().minus(Duration.ofDays(7));
        int deleted = telemetryRepository.deleteOlderThan(cutoff);
        if (deleted > 0) {
            log.info("Retention cleanup removed {} telemetry rows older than 7 days", deleted);
        }
    }
}
