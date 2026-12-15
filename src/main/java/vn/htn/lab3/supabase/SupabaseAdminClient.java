package vn.htn.lab3.supabase;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import vn.htn.lab3.config.AppProperties;
import vn.htn.lab3.service.ApiException;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

@Component
public class SupabaseAdminClient {

    private static final Logger log = LoggerFactory.getLogger(SupabaseAdminClient.class);

    private final RestClient restClient;
    private final ObjectMapper objectMapper;

    public SupabaseAdminClient(AppProperties props, ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
        String baseUrl = props.supabase().normalizedUrl() + "/auth/v1/admin";
        String secretKey = props.supabase().secretKey();

        this.restClient = RestClient.builder()
                .baseUrl(baseUrl)
                .defaultHeader("apikey", secretKey == null ? "" : secretKey)
                .defaultHeader(HttpHeaders.AUTHORIZATION, "Bearer " + (secretKey == null ? "" : secretKey))
                .defaultHeader(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_JSON_VALUE)
                .build();
    }

    public record SupabaseUser(
            UUID id,
            String email,
            String fullName,
            String role,
            boolean active
    ) {
    }

    public List<SupabaseUser> listUsers() {
        try {
            String body = restClient.get()
                    .uri("/users?page=1&per_page=200")
                    .retrieve()
                    .body(String.class);
            JsonNode root = objectMapper.readTree(body == null ? "{}" : body);
            JsonNode usersNode = root.has("users") ? root.get("users") : root;
            List<SupabaseUser> result = new ArrayList<>();
            if (usersNode != null && usersNode.isArray()) {
                for (JsonNode u : usersNode) {
                    result.add(parseUser(u));
                }
            }
            return result;
        } catch (RestClientResponseException ex) {
            throw translateError("Failed to list Supabase users", ex);
        }
    }

    public Optional<SupabaseUser> findUserByEmail(String email) {
        return listUsers().stream()
                .filter(u -> u.email().equalsIgnoreCase(email))
                .findFirst();
    }

    public SupabaseUser createUser(String email, String password, String fullName, String role) {
        String normalizedRole = "ADMIN".equalsIgnoreCase(role) ? "ADMIN" : "USER";
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("email", email.trim().toLowerCase());
        payload.put("password", password);
        payload.put("email_confirm", true);
        payload.put("app_metadata", Map.of("role", normalizedRole));
        payload.put("user_metadata", Map.of("full_name", fullName == null ? "" : fullName.trim()));

        try {
            String body = restClient.post()
                    .uri("/users")
                    .body(payload)
                    .retrieve()
                    .body(String.class);
            JsonNode node = objectMapper.readTree(body);
            return parseUser(node);
        } catch (RestClientResponseException ex) {
            throw translateError("Failed to create Supabase user", ex);
        }
    }

    public SupabaseUser updateUser(UUID userId, String fullName, String role) {
        Map<String, Object> payload = new LinkedHashMap<>();
        if (role != null && !role.isBlank()) {
            String normalizedRole = "ADMIN".equalsIgnoreCase(role) ? "ADMIN" : "USER";
            payload.put("app_metadata", Map.of("role", normalizedRole));
        }
        if (fullName != null) {
            payload.put("user_metadata", Map.of("full_name", fullName.trim()));
        }

        try {
            String body = restClient.put()
                    .uri("/users/{id}", userId)
                    .body(payload)
                    .retrieve()
                    .body(String.class);
            JsonNode node = objectMapper.readTree(body);
            return parseUser(node);
        } catch (RestClientResponseException ex) {
            throw translateError("Failed to update Supabase user", ex);
        }
    }

    public SupabaseUser setUserBanned(UUID userId, boolean banned) {
        Map<String, Object> payload = Map.of("ban_duration", banned ? "876000h" : "none");
        try {
            String body = restClient.put()
                    .uri("/users/{id}", userId)
                    .body(payload)
                    .retrieve()
                    .body(String.class);
            JsonNode node = objectMapper.readTree(body);
            return parseUser(node);
        } catch (RestClientResponseException ex) {
            throw translateError("Failed to update user ban status", ex);
        }
    }

    public void resetPassword(UUID userId, String newPassword) {
        Map<String, Object> payload = Map.of("password", newPassword);
        try {
            restClient.put()
                    .uri("/users/{id}", userId)
                    .body(payload)
                    .retrieve()
                    .toBodilessEntity();
        } catch (RestClientResponseException ex) {
            throw translateError("Failed to reset user password", ex);
        }
    }

    public void deleteUser(UUID userId) {
        try {
            restClient.delete()
                    .uri("/users/{id}", userId)
                    .retrieve()
                    .toBodilessEntity();
        } catch (RestClientResponseException ex) {
            throw translateError("Failed to delete Supabase user", ex);
        }
    }

    private SupabaseUser parseUser(JsonNode node) {
        UUID id = UUID.fromString(node.path("id").asText());
        String email = node.path("email").asText("");
        String fullName = node.path("user_metadata").path("full_name").asText("");
        String role = node.path("app_metadata").path("role").asText("USER").toUpperCase();
        if (!"ADMIN".equals(role)) {
            role = "USER";
        }
        JsonNode bannedUntil = node.path("banned_until");
        boolean active = bannedUntil.isMissingNode() || bannedUntil.isNull() || bannedUntil.asText("").isBlank();
        return new SupabaseUser(id, email, fullName, role, active);
    }

    private ApiException translateError(String prefix, RestClientResponseException ex) {
        log.warn("{}: HTTP {} - {}", prefix, ex.getStatusCode().value(), ex.getResponseBodyAsString());
        HttpStatus status = HttpStatus.resolve(ex.getStatusCode().value());
        if (status == null || status.is5xxServerError()) {
            status = HttpStatus.BAD_GATEWAY;
        }
        String detail = ex.getResponseBodyAsString();
        return new ApiException(status, prefix + (detail.isBlank() ? "" : ": " + detail));
    }
}
