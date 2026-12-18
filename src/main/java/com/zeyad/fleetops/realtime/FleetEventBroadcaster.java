package com.zeyad.fleetops.realtime;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

import com.zeyad.fleetops.alert.AlertDtos;
import com.zeyad.fleetops.telem.TelemetryDtos;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

/**
 * Fan-out for Server-Sent Events: telemetry samples and alert state changes are pushed to every
 * connected client. Dead emitters are dropped on the first failed send.
 */
@Component
public class FleetEventBroadcaster {

    private static final Logger log = LoggerFactory.getLogger(FleetEventBroadcaster.class);
    private static final long NO_TIMEOUT = 0L;

    private final List<SseEmitter> emitters = new CopyOnWriteArrayList<>();

    public SseEmitter subscribe() {
        SseEmitter emitter = new SseEmitter(NO_TIMEOUT);
        emitters.add(emitter);
        emitter.onCompletion(() -> emitters.remove(emitter));
        emitter.onTimeout(() -> emitters.remove(emitter));
        emitter.onError(error -> emitters.remove(emitter));
        return emitter;
    }

    public void publishTelemetry(TelemetryDtos.TelemetryResponse telemetry) {
        send("telemetry", telemetry);
    }

    public void publishAlert(AlertDtos.AlertResponse alert) {
        send("alert", alert);
    }

    public int subscriberCount() {
        return emitters.size();
    }

    private void send(String eventName, Object payload) {
        for (SseEmitter emitter : emitters) {
            try {
                emitter.send(SseEmitter.event()
                        .name(eventName)
                        .data(payload, MediaType.APPLICATION_JSON));
            } catch (Exception exception) {
                emitters.remove(emitter);
                log.debug("Dropping closed SSE emitter: {}", exception.getMessage());
            }
        }
    }
}
