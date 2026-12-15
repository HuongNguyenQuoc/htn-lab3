package vn.htn.lab3.web;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import vn.htn.lab3.domain.ActivityLog;
import vn.htn.lab3.service.ActivityLogService;

import java.util.List;

@RestController
@RequestMapping("/api/logs")
public class LogController {

    private final ActivityLogService activityLogService;

    public LogController(ActivityLogService activityLogService) {
        this.activityLogService = activityLogService;
    }

    @GetMapping
    public List<ActivityLog> listRecentLogs() {
        return activityLogService.listRecent();
    }
}
