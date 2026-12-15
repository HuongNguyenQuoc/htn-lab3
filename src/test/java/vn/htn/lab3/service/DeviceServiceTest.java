package vn.htn.lab3.service;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import tools.jackson.databind.json.JsonMapper;
import vn.htn.lab3.config.CurrentUser;
import vn.htn.lab3.domain.Device;
import vn.htn.lab3.repo.DeviceRepository;
import vn.htn.lab3.repo.FarmSettingsRepository;
import vn.htn.lab3.repo.LedContentRepository;
import vn.htn.lab3.repo.ProfileRepository;

import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class DeviceServiceTest {

    private final UUID ownerId = UUID.randomUUID();
    private final CurrentUser owner = new CurrentUser(ownerId, "user1@test", "USER");
    private final CurrentUser stranger = new CurrentUser(UUID.randomUUID(), "user2@test", "USER");
    private final CurrentUser admin = new CurrentUser(UUID.randomUUID(), "admin@test", "ADMIN");

    private DeviceRepository deviceRepository;
    private DeviceService service;
    private Device farm;

    @BeforeEach
    void setUp() {
        deviceRepository = mock(DeviceRepository.class);
        service = new DeviceService(
                deviceRepository,
                mock(ProfileRepository.class),
                mock(FarmSettingsRepository.class),
                mock(LedContentRepository.class),
                mock(ActivityLogService.class),
                JsonMapper.builder().build()
        );
        farm = new Device();
        farm.setId(1L);
        farm.setUid("farm-01");
        farm.setType("farm");
        farm.setOwnerId(ownerId);
        when(deviceRepository.findByUid("farm-01")).thenReturn(Optional.of(farm));
        when(deviceRepository.findByUid("nope")).thenReturn(Optional.empty());
    }

    @Test
    void ownerAndAdminCanAccess() {
        assertTrue(service.canAccess("farm-01", owner));
        assertTrue(service.canAccess("farm-01", admin));
        assertSame(farm, service.requireDevice("farm-01", owner));
        assertSame(farm, service.requireDevice("farm-01", "farm", admin));
    }

    @Test
    void otherUserIsForbidden() {
        assertFalse(service.canAccess("farm-01", stranger));
        ApiException ex = assertThrows(ApiException.class, () -> service.requireDevice("farm-01", stranger));
        assertEquals(HttpStatus.FORBIDDEN, ex.getStatus());
    }

    @Test
    void unassignedDeviceOnlyForAdmin() {
        farm.setOwnerId(null);
        assertFalse(service.canAccess("farm-01", owner));
        assertTrue(service.canAccess("farm-01", admin));
    }

    @Test
    void unknownDeviceIsNotFound() {
        assertFalse(service.canAccess("nope", owner));
        ApiException ex = assertThrows(ApiException.class, () -> service.requireDevice("nope", admin));
        assertEquals(HttpStatus.NOT_FOUND, ex.getStatus());
    }

    @Test
    void wrongTypeIsBadRequest() {
        ApiException ex = assertThrows(ApiException.class, () -> service.requireDevice("farm-01", "led", owner));
        assertEquals(HttpStatus.BAD_REQUEST, ex.getStatus());
    }

    @Test
    void nullUserCannotAccess() {
        assertFalse(service.canAccess("farm-01", null));
    }
}
