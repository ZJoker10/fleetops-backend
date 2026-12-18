package com.zeyad.fleetops.telem;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.zeyad.fleetops.alert.AlertDtos;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;

public final class TelemetryDtos {

    private TelemetryDtos() {
    }

    public record IngestTelemetryRequest(
            UUID deviceId,
            String serialNumber,
            Instant ts,
            @DecimalMin("-100.0") @DecimalMax("300.0") Double temperatureC,
            @DecimalMin("-1000.0") @DecimalMax("1000.0") Double currentA,
            @DecimalMin("0.0") @DecimalMax("1000.0") Double vibrationMmS,
            @DecimalMin("0.0") @DecimalMax("100.0") Double batteryPct) {

        public boolean hasAnyMetric() {
            return temperatureC != null || currentA != null || vibrationMmS != null || batteryPct != null;
        }
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record TelemetryResponse(
            Long id,
            UUID deviceId,
            Instant ts,
            Double temperatureC,
            Double currentA,
            Double vibrationMmS,
            Double batteryPct) {

        public static TelemetryResponse from(Telemetry telemetry) {
            return new TelemetryResponse(
                    telemetry.getId(),
                    telemetry.getDeviceId(),
                    telemetry.getTs(),
                    telemetry.getTemperatureC(),
                    telemetry.getCurrentA(),
                    telemetry.getVibrationMmS(),
                    telemetry.getBatteryPct());
        }
    }

    public record IngestResponse(
            TelemetryResponse telemetry,
            List<AlertDtos.AlertResponse> triggeredAlerts) {
    }
}
