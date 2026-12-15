package vn.htn.lab3.web;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import vn.htn.lab3.config.AppProperties;
import vn.htn.lab3.mqtt.MqttGateway;

import java.util.Map;

@RestController
@RequestMapping("/api/public-config")
public class PublicConfigController {

    private final AppProperties props;
    private final MqttGateway mqttGateway;

    public PublicConfigController(AppProperties props, MqttGateway mqttGateway) {
        this.props = props;
        this.mqttGateway = mqttGateway;
    }

    @GetMapping
    public Map<String, Object> getPublicConfig() {
        return Map.of(
                "supabaseUrl", props.supabase().normalizedUrl(),
                "supabasePublishableKey", props.supabase().publishableKey() == null ? "" : props.supabase().publishableKey(),
                "topicPrefix", props.mqtt().normalizedPrefix(),
                "mqttConnected", mqttGateway.isConnected()
        );
    }
}
