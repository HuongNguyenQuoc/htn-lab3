package vn.htn.lab3.service;

import org.springframework.stereotype.Service;
import vn.htn.lab3.config.CurrentUser;
import vn.htn.lab3.domain.ActivityLog;
import vn.htn.lab3.repo.ActivityLogRepository;

import java.time.Instant;
import java.util.List;

@Service
public class ActivityLogService {

    private final ActivityLogRepository repo;

    public ActivityLogService(ActivityLogRepository repo) {
        this.repo = repo;
    }

    public void record(CurrentUser actor, String deviceUid, String action, String detail) {
        ActivityLog logEntry = new ActivityLog();
        if (actor != null) {
            logEntry.setActorId(actor.id());
            logEntry.setActorEmail(actor.email());
        } else {
            logEntry.setActorEmail("system");
        }
        logEntry.setDeviceUid(deviceUid);
        logEntry.setAction(action);
        logEntry.setDetail(detail);
        logEntry.setCreatedAt(Instant.now());
        repo.save(logEntry);
    }

    public List<ActivityLog> listRecent() {
        return repo.findTop100ByOrderByCreatedAtDesc();
    }
}
