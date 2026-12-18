package com.zeyad.fleetops.telem;

import java.time.Instant;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

@Entity
@Table(name = "telemetry")
public class Telemetry {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "device_id", nullable = false)
    private UUID deviceId;

    @Column(nullable = false)
    private Instant ts;

    @Column(name = "temperature_c")
    private Double temperatureC;

    @Column(name = "current_a")
    private Double currentA;

    @Column(name = "vibration_mm_s")
    private Double vibrationMmS;

    @Column(name = "battery_pct")
    private Double batteryPct;

    protected Telemetry() {
        // for JPA
    }

    public Telemetry(
            UUID deviceId,
            Instant ts,
            Double temperatureC,
            Double currentA,
            Double vibrationMmS,
            Double batteryPct) {
        this.deviceId = deviceId;
        this.ts = ts;
        this.temperatureC = temperatureC;
        this.currentA = currentA;
        this.vibrationMmS = vibrationMmS;
        this.batteryPct = batteryPct;
    }

    public Long getId() {
        return id;
    }

    public UUID getDeviceId() {
        return deviceId;
    }

    public Instant getTs() {
        return ts;
    }

    public Double getTemperatureC() {
        return temperatureC;
    }

    public Double getCurrentA() {
        return currentA;
    }

    public Double getVibrationMmS() {
        return vibrationMmS;
    }

    public Double getBatteryPct() {
        return batteryPct;
    }
}
