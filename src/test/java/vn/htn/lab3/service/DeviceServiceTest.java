package vn.htn.lab3.service;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import tools.jackson.databind.ObjectMapper;
import vn.htn.lab3.config.CurrentUser;
import vn.htn.lab3.domain.Device;
import vn.htn.lab3.repo.DeviceRepository;

import java.lang.reflect.Proxy;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class DeviceServiceTest {

    @Test
    void ownerAndAdminCanAccessDeviceWhileOtherUserGets403() {
        UUID ownerId = UUID.randomUUID();
        UUID otherId = UUID.randomUUID();
        UUID adminId = UUID.randomUUID();

        Device farm = new Device();
        farm.setId(1L);
        farm.setUid("farm-01");
        farm.setType("farm");
        farm.setOwnerId(ownerId);

        DeviceRepository stubRepo = (DeviceRepository) Proxy.newProxyInstance(
                DeviceRepository.class.getClassLoader(),
                new Class<?>[]{DeviceRepository.class},
                (proxy, method, args) -> {
                    if ("findByUid".equals(method.getName()) && args != null && "farm-01".equals(args[0])) {
                        return Optional.of(farm);
                    }
                    return Optional.empty();
                }
        );

        DeviceService deviceService = new DeviceService(
                stubRepo, null, null, null, null, new ObjectMapper()
        );

        CurrentUser owner = new CurrentUser(ownerId, "user1@htnlab3.local", "USER");
        CurrentUser other = new CurrentUser(otherId, "user2@htnlab3.local", "USER");
        CurrentUser admin = new CurrentUser(adminId, "admin@htnlab3.local", "ADMIN");

        assertThat(deviceService.canAccess("farm-01", owner)).isTrue();
        assertThat(deviceService.canAccess("farm-01", admin)).isTrue();
        assertThat(deviceService.canAccess("farm-01", other)).isFalse();

        assertThat(deviceService.requireDevice("farm-01", "farm", owner).getUid()).isEqualTo("farm-01");
        assertThat(deviceService.requireDevice("farm-01", "farm", admin).getUid()).isEqualTo("farm-01");

        assertThatThrownBy(() -> deviceService.requireDevice("farm-01", "farm", other))
                .isInstanceOf(ApiException.class)
                .satisfies(ex -> assertThat(((ApiException) ex).getStatus()).isEqualTo(HttpStatus.FORBIDDEN));

        assertThatThrownBy(() -> deviceService.requireDevice("farm-01", "led", owner))
                .isInstanceOf(ApiException.class)
                .satisfies(ex -> assertThat(((ApiException) ex).getStatus()).isEqualTo(HttpStatus.BAD_REQUEST));
    }
}
