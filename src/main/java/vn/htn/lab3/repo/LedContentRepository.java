package vn.htn.lab3.repo;

import org.springframework.data.jpa.repository.JpaRepository;
import vn.htn.lab3.domain.LedContent;

import java.util.List;

public interface LedContentRepository extends JpaRepository<LedContent, Long> {
    List<LedContent> findByScheduleEnabledTrue();
}
