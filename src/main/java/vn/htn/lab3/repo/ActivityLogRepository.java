package vn.htn.lab3.repo;

import org.springframework.data.jpa.repository.JpaRepository;
import vn.htn.lab3.domain.ActivityLog;

import java.util.List;

public interface ActivityLogRepository extends JpaRepository<ActivityLog, Long> {
    List<ActivityLog> findTop100ByOrderByCreatedAtDesc();
}
