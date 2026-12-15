package vn.htn.lab3.web;

import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import vn.htn.lab3.config.CurrentUser;
import vn.htn.lab3.service.ApiException;
import vn.htn.lab3.service.LedService;
import vn.htn.lab3.service.LedService.LedContentView;
import vn.htn.lab3.service.LedService.PlaylistItem;

import java.util.List;

@RestController
@RequestMapping("/api/led/{uid}")
public class LedController {

    private final LedService ledService;

    public LedController(LedService ledService) {
        this.ledService = ledService;
    }

    public record ContentRequest(List<PlaylistItem> playlist, Integer brightness,
                                 Boolean autoBrightness, Boolean power) {
    }

    public record PowerRequest(Boolean power) {
    }

    public record ScheduleRequest(Boolean enabled, String onTime, String offTime) {
    }

    @GetMapping("/content")
    public LedContentView content(@PathVariable String uid, Authentication auth) {
        return ledService.getContent(uid, CurrentUser.from(auth));
    }

    @PutMapping("/content")
    public LedContentView updateContent(@PathVariable String uid, @RequestBody ContentRequest req, Authentication auth) {
        return ledService.updateContent(uid, req.playlist(), req.brightness(), req.autoBrightness(), req.power(),
                CurrentUser.from(auth));
    }

    @PutMapping("/power")
    public LedContentView power(@PathVariable String uid, @RequestBody PowerRequest req, Authentication auth) {
        if (req.power() == null) {
            throw ApiException.badRequest("Thiếu trường 'power' (true/false)");
        }
        return ledService.setPower(uid, req.power(), CurrentUser.from(auth));
    }

    @PutMapping("/schedule")
    public LedContentView schedule(@PathVariable String uid, @RequestBody ScheduleRequest req, Authentication auth) {
        return ledService.updateSchedule(uid, Boolean.TRUE.equals(req.enabled()), req.onTime(), req.offTime(),
                CurrentUser.from(auth));
    }
}
