package vn.htn.lab3.web;

import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;
import vn.htn.lab3.config.CurrentUser;
import vn.htn.lab3.service.LedService;

import java.util.List;

@RestController
@RequestMapping("/api/led/{uid}")
public class LedController {

    private final LedService led;

    public LedController(LedService led) {
        this.led = led;
    }

    public record UpdateContentBody(
            List<LedService.PlaylistItem> playlist,
            Integer brightness,
            Boolean autoBrightness,
            Boolean power
    ) {}

    public record PowerBody(boolean power) {}
    public record LedScheduleBody(boolean enabled, String onTime, String offTime) {}

    @GetMapping("/content")
    public LedService.LedContentView getContent(@AuthenticationPrincipal Jwt jwt, @PathVariable String uid) {
        return led.getContent(uid, CurrentUser.from(jwt));
    }

    @PutMapping("/content")
    public LedService.LedContentView updateContent(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable String uid,
            @RequestBody UpdateContentBody body
    ) {
        return led.updateContent(uid, body.playlist(), body.brightness(), body.autoBrightness(), body.power(), CurrentUser.from(jwt));
    }

    @PutMapping("/power")
    public LedService.LedContentView setPower(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable String uid,
            @RequestBody PowerBody body
    ) {
        return led.setPower(uid, body.power(), CurrentUser.from(jwt));
    }

    @PutMapping("/schedule")
    public LedService.LedContentView updateSchedule(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable String uid,
            @RequestBody LedScheduleBody body
    ) {
        return led.updateSchedule(uid, body.enabled(), body.onTime(), body.offTime(), CurrentUser.from(jwt));
    }
}
