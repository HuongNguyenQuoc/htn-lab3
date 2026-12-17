package vn.htn.lab3.web;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import vn.htn.lab3.config.AppProperties;
import vn.htn.lab3.config.CurrentUser;
import vn.htn.lab3.config.SecurityConfig;
import vn.htn.lab3.domain.ActivityLog;
import vn.htn.lab3.domain.Profile;
import vn.htn.lab3.mqtt.MqttGateway;
import vn.htn.lab3.service.ActivityLogService;
import vn.htn.lab3.service.ApiException;
import vn.htn.lab3.service.DeviceService;
import vn.htn.lab3.service.FarmService;
import vn.htn.lab3.service.UserService;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(controllers = {
        PublicConfigController.class,
        DeviceController.class,
        FarmController.class,
        AdminUserController.class,
        LogController.class,
        GlobalExceptionHandler.class
})
@Import({SecurityConfig.class, SecurityWebMvcTest.StubConfig.class})
@TestPropertySource(properties = {
        "app.supabase.url=https://example.supabase.co",
        "app.supabase.publishable-key=sb_publishable_test",
        "app.supabase.secret-key=sb_secret_test",
        "app.supabase.jwt-secret=",
        "app.mqtt.url=tcp://broker.hivemq.com:1883",
        "app.mqtt.topic-prefix=htnlab3-test",
        "app.bootstrap.admin-email=admin@test.local",
        "app.bootstrap.admin-password=Password123!",
        "app.bootstrap.seed-demo=false"
})
class SecurityWebMvcTest {

    @TestConfiguration
    @EnableConfigurationProperties(AppProperties.class)
    static class StubConfig {

        @Bean
        MqttGateway stubMqttGateway(AppProperties props) {
            return new MqttGateway(props, null) {
                @Override
                public void start() {
                }

                @Override
                public boolean isConnected() {
                    return true;
                }
            };
        }

        @Bean
        DeviceService stubDeviceService() {
            return new DeviceService(null, null, null, null, null, null) {
                @Override
                public List<DeviceView> listForUser(CurrentUser user, String typeFilter) {
                    return List.of();
                }
            };
        }

        @Bean
        FarmService stubFarmService() {
            return new FarmService(null, null, null, null, null, null, null, null) {
                @Override
                public FarmLatestView getLatest(String uid, CurrentUser user) {
                    throw ApiException.forbidden("Bạn không có quyền truy cập thiết bị: " + uid);
                }
            };
        }

        @Bean
        UserService stubUserService() {
            return new UserService(null, null, null) {
                @Override
                public List<Profile> listUsers() {
                    return List.of();
                }
            };
        }

        @Bean
        ActivityLogService stubActivityLogService() {
            return new ActivityLogService(null) {
                @Override
                public List<ActivityLog> listRecent() {
                    return List.of();
                }
            };
        }
    }

    @Autowired
    private MockMvc mockMvc;

    private static RequestPostProcessor userJwt() {
        return jwt()
                .jwt(j -> j.subject(UUID.randomUUID().toString())
                        .claim("email", "user1@htnlab3.local")
                        .claim("app_metadata", Map.of("role", "USER")))
                .authorities(new SimpleGrantedAuthority("ROLE_USER"));
    }

    private static RequestPostProcessor adminJwt() {
        return jwt()
                .jwt(j -> j.subject(UUID.randomUUID().toString())
                        .claim("email", "admin@htnlab3.local")
                        .claim("app_metadata", Map.of("role", "ADMIN")))
                .authorities(
                        new SimpleGrantedAuthority("ROLE_ADMIN"),
                        new SimpleGrantedAuthority("ROLE_USER")
                );
    }

    @Test
    void publicConfigIsAccessibleWithoutToken() throws Exception {
        mockMvc.perform(get("/api/public-config"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.topicPrefix").value("htnlab3-test"))
                .andExpect(jsonPath("$.mqttConnected").value(true));
    }

    @Test
    void missingTokenReturns401() throws Exception {
        mockMvc.perform(get("/api/devices")).andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/farm/farm-01/latest")).andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/admin/users")).andExpect(status().isUnauthorized());
    }

    @Test
    void roleAndOwnershipRulesAreEnforced() throws Exception {
        mockMvc.perform(get("/api/devices").with(userJwt()))
                .andExpect(status().isOk());

        mockMvc.perform(get("/api/admin/users").with(userJwt()))
                .andExpect(status().isForbidden());

        mockMvc.perform(get("/api/logs").with(userJwt()))
                .andExpect(status().isForbidden());

        mockMvc.perform(post("/api/devices").with(userJwt())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"uid\":\"farm-02\",\"type\":\"farm\"}"))
                .andExpect(status().isForbidden());

        mockMvc.perform(get("/api/farm/farm-01/latest").with(userJwt()))
                .andExpect(status().isForbidden());

        mockMvc.perform(get("/api/admin/users").with(adminJwt()))
                .andExpect(status().isOk());

        mockMvc.perform(get("/api/logs").with(adminJwt()))
                .andExpect(status().isOk());
    }
}
