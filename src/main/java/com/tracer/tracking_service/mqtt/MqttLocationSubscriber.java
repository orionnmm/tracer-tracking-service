package com.tracer.tracking_service.mqtt;

import com.tracer.tracking_service.dto.LocationUpdatePayload;
import com.tracer.tracking_service.service.TripTrackingService;
import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.eclipse.paho.client.mqttv3.IMqttDeliveryToken;
import org.eclipse.paho.client.mqttv3.MqttCallbackExtended;
import org.eclipse.paho.client.mqttv3.MqttClient;
import org.eclipse.paho.client.mqttv3.MqttConnectOptions;
import org.eclipse.paho.client.mqttv3.MqttException;
import org.eclipse.paho.client.mqttv3.MqttMessage;
import org.eclipse.paho.client.mqttv3.persist.MemoryPersistence;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

import java.nio.charset.StandardCharsets;
import java.util.UUID;

/**
 * Subscribes to MQTT topic {@code tracer/trips/+/location} from Eclipse Mosquitto
 * so mobile driver apps can stream low-overhead GPS telemetry into {@link TripTrackingService}.
 */
@Slf4j
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(prefix = "tracer.tracking.mqtt", name = "enabled", havingValue = "true", matchIfMissing = true)
public class MqttLocationSubscriber implements MqttCallbackExtended {

    private final TripTrackingService tripTrackingService;
    private final JsonMapper jsonMapper;

    @Value("${tracer.tracking.mqtt.broker-url:tcp://localhost:1883}")
    private String brokerUrl;

    @Value("${tracer.tracking.mqtt.client-id:tracer-tracking-service}")
    private String clientId;

    @Value("${tracer.tracking.mqtt.topic-filter:tracer/trips/+/location}")
    private String topicFilter;

    private MqttClient mqttClient;

    @PostConstruct
    void start() {
        try {
            mqttClient = new MqttClient(brokerUrl, clientId + "-" + UUID.randomUUID().toString().substring(0, 8),
                    new MemoryPersistence());
            mqttClient.setCallback(this);

            MqttConnectOptions options = new MqttConnectOptions();
            options.setAutomaticReconnect(true);
            options.setCleanSession(true);
            options.setConnectionTimeout(5);
            options.setKeepAliveInterval(30);

            mqttClient.connect(options);
            mqttClient.subscribe(topicFilter, 1);
            log.info("Connected to MQTT broker {} and subscribed to {}", brokerUrl, topicFilter);
        } catch (MqttException ex) {
            log.warn("MQTT broker {} unavailable at startup (HTTP fallback /api still works): {}",
                    brokerUrl, ex.getMessage());
        }
    }

    @PreDestroy
    void stop() {
        if (mqttClient != null && mqttClient.isConnected()) {
            try {
                mqttClient.disconnect();
                mqttClient.close();
            } catch (MqttException ex) {
                log.debug("Error closing MQTT client: {}", ex.getMessage());
            }
        }
    }

    @Override
    public void connectComplete(boolean reconnect, String serverURI) {
        if (reconnect && mqttClient != null) {
            try {
                mqttClient.subscribe(topicFilter, 1);
                log.info("Re-subscribed to MQTT topic {}", topicFilter);
            } catch (MqttException ex) {
                log.warn("Failed to re-subscribe to MQTT topic {}: {}", topicFilter, ex.getMessage());
            }
        }
    }

    @Override
    public void connectionLost(Throwable cause) {
        log.warn("MQTT connection lost: {}", cause != null ? cause.getMessage() : "unknown");
    }

    @Override
    public void messageArrived(String topic, MqttMessage message) {
        try {
            UUID tripId = extractTripIdFromTopic(topic);
            if (tripId == null) {
                return;
            }
            String json = new String(message.getPayload(), StandardCharsets.UTF_8);
            LocationUpdatePayload payload = jsonMapper.readValue(json, LocationUpdatePayload.class);
            tripTrackingService.ingestLocation(tripId, payload, null);
        } catch (Exception ex) {
            log.warn("Failed to process MQTT message on topic={}: {}", topic, ex.getMessage());
        }
    }

    @Override
    public void deliveryComplete(IMqttDeliveryToken token) {
        // subscriber only
    }

    static UUID extractTripIdFromTopic(String topic) {
        if (topic == null) {
            return null;
        }
        // expected: tracer/trips/{tripId}/location
        String[] parts = topic.split("/");
        if (parts.length == 4 && "tracer".equals(parts[0]) && "trips".equals(parts[1]) && "location".equals(parts[3])) {
            try {
                return UUID.fromString(parts[2]);
            } catch (IllegalArgumentException ignored) {
                return null;
            }
        }
        return null;
    }
}
