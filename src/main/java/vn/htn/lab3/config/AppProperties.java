package vn.htn.lab3.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "app")
public record AppProperties(
        Supabase supabase,
        Mqtt mqtt,
        Bootstrap bootstrap
) {
    public record Supabase(
            String url,
            String publishableKey,
            String secretKey,
            String jwtSecret
    ) {
        public String normalizedUrl() {
            return url == null ? "" : url.replaceAll("/+$", "");
        }
    }

    public record Mqtt(
            String url,
            String topicPrefix
    ) {
        public String normalizedPrefix() {
            return topicPrefix == null ? "htnlab3" : topicPrefix.replaceAll("/+$", "");
        }
    }

    public record Bootstrap(
            String adminEmail,
            String adminPassword,
            boolean seedDemo
    ) {
    }
}
