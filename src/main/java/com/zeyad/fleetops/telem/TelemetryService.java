package com.zeyad.fleetops.telem;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import com.zeyad.fleetops.alert.Alert;
import com.zeyad.fleetops.alert.AlertDtos;
import com.zeyad.fleetops.alert.AlertService;
import com.zeyad.fleetops.device.Device;
import com.zeyad.fleetops.device.DeviceService;
import com.zeyad.fleetops.realtime.FleetEventBroadcaster;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class TelemetryService {

    private static final Instant RANGE_START = Instant.EPOCH;
    private static final Instant RANGE_END = Instant.parse("9999-12-31T23:59:59Z");

    private final TelemetryRepository telemetryRepository;
    private final DeviceService deviceService;
    private final AlertService alertService;
    private final FleetEventBroadcaster broadcaster;
    private final Counter ingestCounter;

    public TelemetryService(
            TelemetryRepository telemetryRepository,
            DeviceService deviceService,
            AlertService alertService,
            FleetEventBroadcaster broadcaster,
            MeterRegistry meterRegistry) {
        this.telemetryRepository = telemetryRepository;
        this.deviceService = deviceService;
        this.alertService = alertService;
        this.broadcaster = broadcaster;
        this.ingestCounter = Counter.builder("fleetops.telemetry.ingested")
                .description("Telemetry samples ingested")
                .register(meterRegistry);
    }

    @Transactional
    public TelemetryDtos.IngestResponse ingest(TelemetryDtos.IngestTelemetryRequest request) {
        Device device = resolveDevice(request);
        if (!request.hasAnyMetric()) {
            throw new IllegalArgumentException("At least one metric is required");
        }
        Instant ts = request.ts() != null ? request.ts() : Instant.now();
        Telemetry telemetry = new Telemetry(
                device.getId(),
                ts,
                request.temperatureC(),
                request.currentA(),
                request.vibrationMmS(),
                request.batteryPct());
        telemetryRepository.save(telemetry);
        device.markSeen(Instant.now());

        List<Alert> alerts = alertService.evaluateAndSave(device, telemetry);
        TelemetryDtos.TelemetryResponse telemetryResponse = TelemetryDtos.TelemetryResponse.from(telemetry);
        List<AlertDtos.AlertResponse> alertResponses = alerts.stream()
                .map(AlertDtos.AlertResponse::from)
                .toList();

        ingestCounter.increment();
        broadcaster.publishTelemetry(telemetryResponse);
        alertResponses.forEach(broadcaster::publishAlert);

        return new TelemetryDtos.IngestResponse(telemetryResponse, alertResponses);
    }

    @Transactional(readOnly = true)
    public Page<TelemetryDtos.TelemetryResponse> list(
            UUID deviceId, Instant from, Instant to, Pageable pageable) {
        deviceService.requireDevice(deviceId);
        Page<Telemetry> page;
        if (from == null && to == null) {
            page = telemetryRepository.findByDeviceIdOrderByTsDesc(deviceId, pageable);
        } else {
            Instant effectiveFrom = from != null ? from : RANGE_START;
            Instant effectiveTo = to != null ? to : RANGE_END;
            if (effectiveFrom.isAfter(effectiveTo)) {
                throw new IllegalArgumentException("'from' must not be after 'to'");
            }
            page = telemetryRepository.findInRange(deviceId, effectiveFrom, effectiveTo, pageable);
        }
        return page.map(TelemetryDtos.TelemetryResponse::from);
    }

    private Device resolveDevice(TelemetryDtos.IngestTelemetryRequest request) {
        boolean hasId = request.deviceId() != null;
        boolean hasSerial = request.serialNumber() != null && !request.serialNumber().isBlank();
        if (hasId == hasSerial) {
            throw new IllegalArgumentException("Provide exactly one of deviceId or serialNumber");
        }
        return hasId
                ? deviceService.requireDevice(request.deviceId())
                : deviceService.requireDeviceBySerial(request.serialNumber());
    }
}
