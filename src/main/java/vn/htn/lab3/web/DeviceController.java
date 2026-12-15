package vn.htn.lab3.web;

import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import vn.htn.lab3.config.CurrentUser;
import vn.htn.lab3.service.DeviceService;
import vn.htn.lab3.service.DeviceService.DeviceView;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/devices")
public class DeviceController {

    private final DeviceService deviceService;

    public DeviceController(DeviceService deviceService) {
        this.deviceService = deviceService;
    }

    public record CreateDeviceRequest(String uid, String type, String name, String location, UUID ownerId) {
    }

    public record UpdateDeviceRequest(String name, String location) {
    }

    public record AssignRequest(UUID ownerId) {
    }

    @GetMapping
    public List<DeviceView> list(@RequestParam(required = false) String type, Authentication auth) {
        return deviceService.listForUser(CurrentUser.from(auth), type);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public DeviceView create(@RequestBody CreateDeviceRequest req, Authentication auth) {
        return deviceService.createDevice(req.uid(), req.type(), req.name(), req.location(), req.ownerId(),
                CurrentUser.from(auth));
    }

    @PutMapping("/{uid}")
    public DeviceView update(@PathVariable String uid, @RequestBody UpdateDeviceRequest req, Authentication auth) {
        return deviceService.updateDevice(uid, req.name(), req.location(), CurrentUser.from(auth));
    }

    @PutMapping("/{uid}/assign")
    public DeviceView assign(@PathVariable String uid, @RequestBody AssignRequest req, Authentication auth) {
        return deviceService.assignOwner(uid, req.ownerId(), CurrentUser.from(auth));
    }

    @DeleteMapping("/{uid}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable String uid, Authentication auth) {
        deviceService.deleteDevice(uid, CurrentUser.from(auth));
    }
}
