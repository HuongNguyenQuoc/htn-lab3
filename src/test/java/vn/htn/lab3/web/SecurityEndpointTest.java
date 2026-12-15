package vn.htn.lab3.web;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import vn.htn.lab3.config.AppProperties;
import vn.htn.lab3.config.SecurityConfig;
import vn.htn.lab3.mqtt.MqttGateway;
import vn.htn.lab3.service.ActivityLogService;
import vn.htn.lab3.service.ApiException;
import vn.htn.lab3.service.DeviceService;
import vn.htn.lab3.service.FarmService;
import vn.htn.lab3.service.LedService;
import vn.htn.lab3.service.UserService;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(controllers = {
        DeviceController.class, FarmController.class, LedController.class,
        AdminUserController.class, LogController.class, PublicConfigController.class
})
@Import({SecurityConfig.class, SecurityEndpointTest.Props.class})
@TestPropertySource(properties = {
        "app.supabase.url=https://example.supabase.co",
        "app.supabase.publishable-key=test-publishable",
        "app.supabase.secret-key=test-secret",
        "app.supabase.jwt-secret=",
        "app.mqtt.topic-prefix=test"
})
class SecurityEndpointTest {

    @TestConfiguration
    @EnableConfigurationProperties(AppProperties.class)
    static class Props {
    }

    @Autowired
    MockMvc mvc;

    @MockitoBean DeviceService deviceService;
    @MockitoBean FarmService farmService;
    @MockitoBean LedService ledService;
    @MockitoBean UserService userService;
    @MockitoBean ActivityLogService activityLogService;
    @MockitoBean MqttGateway mqttGateway;

    private static RequestPostProcessor user() {
        return jwt().jwt(j -> j.subject(UUID.randomUUID().toString()).claim("email", "u@test")
                        .claim("app_metadata", Map.of("role", "USER")))
                .authorities(new SimpleGrantedAuthority("ROLE_USER"));
    }

    private static RequestPostProcessor admin() {
        return jwt().jwt(j -> j.subject(UUID.randomUUID().toString()).claim("email", "a@test")
                        .claim("app_metadata", Map.of("role", "ADMIN")))
                .authorities(new SimpleGrantedAuthority("ROLE_ADMIN"), new SimpleGrantedAuthority("ROLE_USER"));
    }

    @Test
    void publicConfigIsOpen() throws Exception {
        mvc.perform(get("/api/public-config")).andExpect(status().isOk());
    }

    @Test
    void noTokenGives401() throws Exception {
        mvc.perform(get("/api/devices")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/farm/farm-01/latest")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/admin/users")).andExpect(status().isUnauthorized());
    }

    @Test
    void userCanListOwnDevices() throws Exception {
        when(deviceService.listForUser(any(), any())).thenReturn(List.of());
        mvc.perform(get("/api/devices").with(user())).andExpect(status().isOk());
    }

    @Test
    void userCannotUseAdminEndpoints() throws Exception {
        mvc.perform(get("/api/admin/users").with(user())).andExpect(status().isForbidden());
        mvc.perform(get("/api/logs").with(user())).andExpect(status().isForbidden());
        mvc.perform(post("/api/devices").with(user())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"uid\":\"x1\",\"type\":\"farm\"}"))
                .andExpect(status().isForbidden());
    }

    @Test
    void adminCanUseAdminEndpoints() throws Exception {
        when(userService.listUsers()).thenReturn(List.of());
        when(activityLogService.listRecent()).thenReturn(List.of());
        mvc.perform(get("/api/admin/users").with(admin())).andExpect(status().isOk());
        mvc.perform(get("/api/logs").with(admin())).andExpect(status().isOk());
    }

    @Test
    void someoneElsesDeviceGives403() throws Exception {
        when(farmService.getLatest(eq("farm-01"), any()))
                .thenThrow(ApiException.forbidden("Bạn không có quyền truy cập thiết bị: farm-01"));
        mvc.perform(get("/api/farm/farm-01/latest").with(user())).andExpect(status().isForbidden());
    }
}
