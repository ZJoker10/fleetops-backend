package com.zeyad.fleetops.device;

import java.time.Duration;
import java.time.Instant;
import java.util.List;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Marks ONLINE devices as OFFLINE when no telemetry has arrived within the configured window.
 */
@Component
public class DeviceHeartbeatMonitor {

    private static final Logger log = LoggerFactory.getLogger(DeviceHeartbeatMonitor.class);

    private final DeviceRepository deviceRepository;
    private final Duration offlineAfter;

    public DeviceHeartbeatMonitor(
            DeviceRepository deviceRepository,
            @Value("${app.devices.offline-after:PT10M}") Duration offlineAfter) {
        this.deviceRepository = deviceRepository;
        this.offlineAfter = offlineAfter;
    }

    @Scheduled(fixedDelayString = "${app.devices.heartbeat-check-interval:PT1M}")
    @Transactional
    public void markStaleDevicesOffline() {
        Instant cutoff = Instant.now().minus(offlineAfter);
        List<Device> stale = deviceRepository.findByStatusAndLastSeenAtBefore(DeviceStatus.ONLINE, cutoff);
        if (stale.isEmpty()) {
            return;
        }
        stale.forEach(device -> device.setStatus(DeviceStatus.OFFLINE));
        log.info("Marked {} stale device(s) OFFLINE", stale.size());
    }
}
