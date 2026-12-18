package com.zeyad.fleetops.alert;

import java.time.Instant;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

@Entity
@Table(name = "alerts")
public class Alert {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "device_id", nullable = false)
    private UUID deviceId;

    @Column(name = "rule_id")
    private UUID ruleId;

    @Column(name = "rule_name", nullable = false, length = 120)
    private String ruleName;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 30)
    private Metric metric;

    @Column(name = "metric_value", nullable = false)
    private double metricValue;

    @Column(nullable = false)
    private double threshold;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private Severity severity;

    @Column(nullable = false, length = 500)
    private String message;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private AlertStatus status;

    @Column(name = "triggered_at", nullable = false)
    private Instant triggeredAt;

    @Column(name = "acknowledged_at")
    private Instant acknowledgedAt;

    @Column(name = "acknowledged_by", length = 50)
    private String acknowledgedBy;

    protected Alert() {
        // for JPA
    }

    public Alert(
            UUID deviceId,
            UUID ruleId,
            String ruleName,
            Metric metric,
            double metricValue,
            double threshold,
            Severity severity,
            String message,
            Instant triggeredAt) {
        this.deviceId = deviceId;
        this.ruleId = ruleId;
        this.ruleName = ruleName;
        this.metric = metric;
        this.metricValue = metricValue;
        this.threshold = threshold;
        this.severity = severity;
        this.message = message;
        this.status = AlertStatus.OPEN;
        this.triggeredAt = triggeredAt;
    }

    public UUID getId() {
        return id;
    }

    public UUID getDeviceId() {
        return deviceId;
    }

    public UUID getRuleId() {
        return ruleId;
    }

    public String getRuleName() {
        return ruleName;
    }

    public Metric getMetric() {
        return metric;
    }

    public double getMetricValue() {
        return metricValue;
    }

    public double getThreshold() {
        return threshold;
    }

    public Severity getSeverity() {
        return severity;
    }

    public String getMessage() {
        return message;
    }

    public AlertStatus getStatus() {
        return status;
    }

    public Instant getTriggeredAt() {
        return triggeredAt;
    }

    public Instant getAcknowledgedAt() {
        return acknowledgedAt;
    }

    public String getAcknowledgedBy() {
        return acknowledgedBy;
    }

    public void acknowledge(String username, Instant when) {
        this.status = AlertStatus.ACKNOWLEDGED;
        this.acknowledgedBy = username;
        this.acknowledgedAt = when;
    }
}
