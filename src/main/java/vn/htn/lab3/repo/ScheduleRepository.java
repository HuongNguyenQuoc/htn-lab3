package vn.htn.lab3.repo;

import org.springframework.data.jpa.repository.JpaRepository;
import vn.htn.lab3.domain.Schedule;

import java.util.List;

public interface ScheduleRepository extends JpaRepository<Schedule, Long> {
    List<Schedule> findByDeviceIdOrderByRunTimeAscIdAsc(Long deviceId);
    List<Schedule> findByEnabledTrue();
}
