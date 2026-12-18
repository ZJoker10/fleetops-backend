package com.zeyad.fleetops.telem;

import java.nio.charset.StandardCharsets;
import java.util.UUID;

import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.annotation.PreDestroy;
import org.eclipse.paho.client.mqttv3.MqttClient;
import org.eclipse.paho.client.mqttv3.MqttConnectOptions;
import org.eclipse.paho.client.mqttv3.MqttException;
import org.eclipse.paho.client.mqttv3.persist.MemoryPersistence;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

/**
 * Optional MQTT ingestion adapter. Enabled with {@code app.mqtt.enabled=true}. Payloads are the
 * same JSON shape as {@code POST /api/v1/telemetry}. Ingest failures are logged, never propagated
 * back into the broker client thread.
 */
@Component
@ConditionalOnProperty(prefix = "app.mqtt", name = "enabled", havingValue = "true")
public class MqttIngestionListener {

    private static final Logger log = LoggerFactory.getLogger(MqttIngestionListener.class);

    private final MqttProperties properties;
    private final TelemetryService telemetryService;
    private final ObjectMapper objectMapper;
    private MqttClient client;

    public MqttIngestionListener(
            MqttProperties properties,
            TelemetryService telemetryService,
            ObjectMapper objectMapper) {
        this.properties = properties;
        this.telemetryService = telemetryService;
        this.objectMapper = objectMapper;
    }

    @EventListener(ApplicationReadyEvent.class)
    public void start() {
        try {
            String clientId = properties.clientIdPrefix() + "-" + UUID.randomUUID().toString().substring(0, 8);
            client = new MqttClient(properties.brokerUrl(), clientId, new MemoryPersistence());
            MqttConnectOptions options = new MqttConnectOptions();
            options.setAutomaticReconnect(true);
            options.setCleanSession(true);
            options.setConnectionTimeout(10);
            if (properties.username() != null && !properties.username().isBlank()) {
                options.setUserName(properties.username());
                options.setPassword(properties.password() == null
                        ? new char[0]
                        : properties.password().toCharArray());
            }
            client.connect(options);
            client.subscribe(properties.topic(), properties.qos(), (topic, message) ->
                    handle(topic, new String(message.getPayload(), StandardCharsets.UTF_8)));
            log.info("MQTT ingestion connected to {} on topic {}", properties.brokerUrl(), properties.topic());
        } catch (MqttException exception) {
            log.error("Could not connect MQTT ingestion to {}: {}", properties.brokerUrl(), exception.getMessage());
        }
    }

    private void handle(String topic, String payload) {
        try {
            TelemetryDtos.IngestTelemetryRequest request =
                    objectMapper.readValue(payload, TelemetryDtos.IngestTelemetryRequest.class);
            TelemetryDtos.IngestResponse response = telemetryService.ingest(request);
            log.debug("MQTT telemetry from topic {} stored as id {}", topic, response.telemetry().id());
        } catch (Exception exception) {
            log.warn("Rejected MQTT telemetry on topic {}: {}", topic, exception.getMessage());
        }
    }

    @PreDestroy
    public void stop() {
        if (client != null && client.isConnected()) {
            try {
                client.disconnect();
                client.close();
            } catch (MqttException exception) {
                log.debug("Error closing MQTT client: {}", exception.getMessage());
            }
        }
    }

    @ConfigurationProperties(prefix = "app.mqtt")
    public record MqttProperties(
            boolean enabled,
            String brokerUrl,
            String topic,
            String clientIdPrefix,
            String username,
            String password,
            int qos) {
    }
}
