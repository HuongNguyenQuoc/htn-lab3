package vn.htn.lab3.repo;

import org.springframework.data.jpa.repository.JpaRepository;
import vn.htn.lab3.domain.Profile;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface ProfileRepository extends JpaRepository<Profile, UUID> {
    Optional<Profile> findByEmailIgnoreCase(String email);
    List<Profile> findAllByOrderByCreatedAtDesc();
}
