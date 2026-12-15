package vn.htn.lab3.repo;

import org.springframework.data.jpa.repository.JpaRepository;
import vn.htn.lab3.domain.Alert;

import java.time.Instant;
import java.util.List;

public interface AlertRepository extends JpaRepository<Alert, Long> {
    List<Alert> findTop50ByDeviceIdOrderByCreatedAtDesc(Long deviceId);
    boolean existsByDeviceIdAndCodeAndCreatedAtAfter(Long deviceId, String code, Instant since);
}
