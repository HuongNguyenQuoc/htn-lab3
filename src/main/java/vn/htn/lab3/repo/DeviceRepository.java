package vn.htn.lab3.repo;

import org.springframework.data.jpa.repository.JpaRepository;
import vn.htn.lab3.domain.Device;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface DeviceRepository extends JpaRepository<Device, Long> {
    Optional<Device> findByUid(String uid);
    boolean existsByUid(String uid);
    List<Device> findAllByOrderByTypeAscUidAsc();
    List<Device> findByOwnerIdOrderByTypeAscUidAsc(UUID ownerId);
    List<Device> findByTypeOrderByUidAsc(String type);
    List<Device> findByOwnerIdAndTypeOrderByUidAsc(UUID ownerId, String type);
    List<Device> findByOnlineTrueAndLastSeenBefore(Instant threshold);
}
