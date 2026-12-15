package vn.htn.lab3.service;

import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;

@Service
public class RealtimePublisher {

    private final SimpMessagingTemplate messagingTemplate;

    public RealtimePublisher(SimpMessagingTemplate messagingTemplate) {
        this.messagingTemplate = messagingTemplate;
    }

    public void publishDeviceEvent(String uid, String eventType, Object data) {
        Map<String, Object> envelope = new LinkedHashMap<>();
        envelope.put("type", eventType);
        envelope.put("uid", uid);
        envelope.put("data", data);
        envelope.put("ts", Instant.now().toString());
        messagingTemplate.convertAndSend("/topic/device/" + uid, (Object) envelope);
    }
}
