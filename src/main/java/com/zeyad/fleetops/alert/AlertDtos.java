package com.zeyad.fleetops.alert;

import java.time.Instant;
import java.util.UUID;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public final class AlertDtos {

    private AlertDtos() {
    }

    public record CreateAlertRuleRequest(
            @NotBlank @Size(max = 120) String name,
            @NotNull Metric metric,
            @NotNull ComparisonOperator operator,
            @NotNull Double threshold,
            @NotNull Severity severity,
            UUID deviceId,
            Boolean enabled) {
    }

    public record ToggleRuleRequest(
            @NotNull Boolean enabled) {
    }

    public record AlertRuleResponse(
            UUID id,
            String name,
            Metric metric,
            ComparisonOperator operator,
            double threshold,
            Severity severity,
            UUID deviceId,
            boolean enabled,
            Instant createdAt) {

        public static AlertRuleResponse from(AlertRule rule) {
            return new AlertRuleResponse(
                    rule.getId(),
                    rule.getName(),
                    rule.getMetric(),
                    rule.getOperator(),
                    rule.getThreshold(),
                    rule.getSeverity(),
                    rule.getDeviceId(),
                    rule.isEnabled(),
                    rule.getCreatedAt());
        }
    }

    public record AlertResponse(
            UUID id,
            UUID deviceId,
            UUID ruleId,
            String ruleName,
            Metric metric,
            double metricValue,
            double threshold,
            Severity severity,
            String message,
            AlertStatus status,
            Instant triggeredAt,
            Instant acknowledgedAt,
            String acknowledgedBy) {

        public static AlertResponse from(Alert alert) {
            return new AlertResponse(
                    alert.getId(),
                    alert.getDeviceId(),
                    alert.getRuleId(),
                    alert.getRuleName(),
                    alert.getMetric(),
                    alert.getMetricValue(),
                    alert.getThreshold(),
                    alert.getSeverity(),
                    alert.getMessage(),
                    alert.getStatus(),
                    alert.getTriggeredAt(),
                    alert.getAcknowledgedAt(),
                    alert.getAcknowledgedBy());
        }
    }
}
