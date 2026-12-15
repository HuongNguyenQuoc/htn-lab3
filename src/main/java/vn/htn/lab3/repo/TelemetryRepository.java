package vn.htn.lab3.repo;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import vn.htn.lab3.domain.Telemetry;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

public interface TelemetryRepository extends JpaRepository<Telemetry, Long> {
    Optional<Telemetry> findTopByDeviceIdOrderByTsDesc(Long deviceId);
    List<Telemetry> findByDeviceIdAndTsAfterOrderByTsAsc(Long deviceId, Instant since);

    @Modifying
    @Query("DELETE FROM Telemetry t WHERE t.ts < :cutoff")
    int deleteOlderThan(Instant cutoff);
}
