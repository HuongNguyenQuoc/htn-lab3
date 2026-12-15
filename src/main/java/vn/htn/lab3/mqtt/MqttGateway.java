package vn.htn.lab3.mqtt;

import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;
import org.eclipse.paho.client.mqttv3.IMqttDeliveryToken;
import org.eclipse.paho.client.mqttv3.MqttCallbackExtended;
import org.eclipse.paho.client.mqttv3.MqttClient;
import org.eclipse.paho.client.mqttv3.MqttConnectOptions;
import org.eclipse.paho.client.mqttv3.MqttException;
import org.eclipse.paho.client.mqttv3.MqttMessage;
import org.eclipse.paho.client.mqttv3.persist.MemoryPersistence;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import vn.htn.lab3.config.AppProperties;

import java.nio.charset.StandardCharsets;
import java.util.UUID;

@Component
public class MqttGateway {

    private static final Logger log = LoggerFactory.getLogger(MqttGateway.class);

    private final AppProperties props;
    private final MqttMessageRouter router;
    private MqttClient client;

    public MqttGateway(AppProperties props, MqttMessageRouter router) {
        this.props = props;
        this.router = router;
    }

    @PostConstruct
    public void start() {
        String brokerUrl = props.mqtt().url();
        String clientId = "htn-lab3-srv-" + UUID.randomUUID().toString().substring(0, 8);
        try {
            client = new MqttClient(brokerUrl, clientId, new MemoryPersistence());
            client.setCallback(new MqttCallbackExtended() {
                @Override
                public void connectComplete(boolean reconnect, String serverURI) {
                    log.info("MQTT {} to {}", reconnect ? "reconnected" : "connected", serverURI);
                    subscribeAll();
                }

                @Override
                public void connectionLost(Throwable cause) {
                    log.warn("MQTT connection lost: {}", cause != null ? cause.getMessage() : "unknown");
                }

                @Override
                public void messageArrived(String topic, MqttMessage message) {
                    String payload = new String(message.getPayload(), StandardCharsets.UTF_8);
                    router.handleIncoming(topic, payload);
                }

                @Override
                public void deliveryComplete(IMqttDeliveryToken token) {
                    // no-op
                }
            });

            MqttConnectOptions options = new MqttConnectOptions();
            options.setAutomaticReconnect(true);
            options.setCleanSession(true);
            options.setConnectionTimeout(10);
            options.setKeepAliveInterval(30);

            client.connect(options);
            subscribeAll();
        } catch (Exception ex) {
            log.warn("Initial MQTT connection to {} failed ({}). Will retry when publishing/reconnecting.",
                    brokerUrl, ex.getMessage());
        }
    }

    private void subscribeAll() {
        if (client == null || !client.isConnected()) {
            return;
        }
        String prefix = props.mqtt().normalizedPrefix();
        String[] topics = {
                prefix + "/farm/+/telemetry",
                prefix + "/farm/+/status",
                prefix + "/led/+/status"
        };
        try {
            for (String topic : topics) {
                client.subscribe(topic, 1);
                log.info("MQTT subscribed: {}", topic);
            }
        } catch (MqttException ex) {
            log.error("Failed to subscribe MQTT topics: {}", ex.getMessage());
        }
    }

    public boolean isConnected() {
        return client != null && client.isConnected();
    }

    public void publish(String subTopic, String payload, boolean retained) {
        String fullTopic = props.mqtt().normalizedPrefix() + "/" + subTopic;
        if (client == null || !client.isConnected()) {
            log.warn("MQTT not connected; cannot publish to {}", fullTopic);
            return;
        }
        try {
            MqttMessage msg = new MqttMessage(payload.getBytes(StandardCharsets.UTF_8));
            msg.setQos(1);
            msg.setRetained(retained);
            client.publish(fullTopic, msg);
            log.debug("MQTT published [{}] retained={}: {}", fullTopic, retained, payload);
        } catch (MqttException ex) {
            log.error("MQTT publish error on {}: {}", fullTopic, ex.getMessage());
        }
    }

    @PreDestroy
    public void stop() {
        if (client != null) {
            try {
                if (client.isConnected()) {
                    client.disconnect();
                }
                client.close();
            } catch (Exception ex) {
                log.debug("MQTT shutdown warning: {}", ex.getMessage());
            }
        }
    }
}
