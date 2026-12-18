package com.zeyad.fleetops.device;

import java.time.Instant;
import java.util.UUID;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public final class DeviceDtos {

    private DeviceDtos() {
    }

    public record RegisterDeviceRequest(
            @NotBlank @Size(max = 100) String name,
            @Size(max = 100) String model,
            @NotBlank @Size(max = 100) String serialNumber,
            @Size(max = 200) String location) {
    }

    public record UpdateStatusRequest(
            @NotNull DeviceStatus status) {
    }

    public record DeviceResponse(
            UUID id,
            String name,
            String model,
            String serialNumber,
            String location,
            DeviceStatus status,
            Instant createdAt,
            Instant lastSeenAt) {

        public static DeviceResponse from(Device device) {
            return new DeviceResponse(
                    device.getId(),
                    device.getName(),
                    device.getModel(),
                    device.getSerialNumber(),
                    device.getLocation(),
                    device.getStatus(),
                    device.getCreatedAt(),
                    device.getLastSeenAt());
        }
    }
}
