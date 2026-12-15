package vn.htn.lab3.repo;

import org.springframework.data.jpa.repository.JpaRepository;
import vn.htn.lab3.domain.FarmSettings;

public interface FarmSettingsRepository extends JpaRepository<FarmSettings, Long> {
}
