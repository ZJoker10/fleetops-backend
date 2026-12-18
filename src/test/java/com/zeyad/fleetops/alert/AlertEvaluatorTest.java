package com.zeyad.fleetops.alert;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import com.zeyad.fleetops.device.Device;
import com.zeyad.fleetops.telem.Telemetry;
import org.junit.jupiter.api.Test;

class AlertEvaluatorTest {

    private final AlertEvaluator evaluator = new AlertEvaluator();
    private final Instant now = Instant.parse("2026-12-18T10:00:00Z");
    private final Device device = new Device("Arm-01", "UR5e", "SN-001", "Lab A", now);

    private static AlertRule rule(
            String name, Metric metric, ComparisonOperator operator, double threshold, Severity severity, boolean enabled) {
        return new AlertRule(name, metric, operator, threshold, severity, null, enabled, Instant.now());
    }

    @Test
    void triggersWhenMetricExceedsThreshold() {
        Telemetry telemetry = new Telemetry(UUID.randomUUID(), now, null, null, 12.5, null);
        AlertRule vibration = rule("High vibration", Metric.VIBRATION_MM_S, ComparisonOperator.GT, 10.0,
                Severity.HIGH, true);

        List<Alert> alerts = evaluator.evaluate(device, telemetry, List.of(vibration));

        assertThat(alerts).hasSize(1);
        Alert alert = alerts.getFirst();
        assertThat(alert.getMetric()).isEqualTo(Metric.VIBRATION_MM_S);
        assertThat(alert.getMetricValue()).isEqualTo(12.5);
        assertThat(alert.getThreshold()).isEqualTo(10.0);
        assertThat(alert.getSeverity()).isEqualTo(Severity.HIGH);
        assertThat(alert.getStatus()).isEqualTo(AlertStatus.OPEN);
        assertThat(alert.getMessage()).contains("Arm-01").contains("vibration_mm_s").contains("12.50");
        assertThat(alert.getTriggeredAt()).isEqualTo(now);
        assertThat(alert.getDeviceId()).isNull();
    }

    @Test
    void strictGreaterThanDoesNotTriggerAtThreshold() {
        Telemetry telemetry = new Telemetry(UUID.randomUUID(), now, 60.0, null, null, null);
        AlertRule temperature = rule("Hot", Metric.TEMPERATURE_C, ComparisonOperator.GT, 60.0, Severity.MEDIUM, true);

        assertThat(evaluator.evaluate(device, telemetry, List.of(temperature))).isEmpty();
    }

    @Test
    void greaterThanOrEqualTriggersAtThreshold() {
        Telemetry telemetry = new Telemetry(UUID.randomUUID(), now, 60.0, null, null, null);
        AlertRule temperature = rule("Hot", Metric.TEMPERATURE_C, ComparisonOperator.GTE, 60.0, Severity.MEDIUM, true);

        assertThat(evaluator.evaluate(device, telemetry, List.of(temperature))).hasSize(1);
    }

    @Test
    void triggersWhenMetricFallsBelowThreshold() {
        Telemetry telemetry = new Telemetry(UUID.randomUUID(), now, null, null, null, 15.0);
        AlertRule lowBattery = rule("Low battery", Metric.BATTERY_PCT, ComparisonOperator.LT, 20.0,
                Severity.CRITICAL, true);

        List<Alert> alerts = evaluator.evaluate(device, telemetry, List.of(lowBattery));

        assertThat(alerts).hasSize(1);
        assertThat(alerts.getFirst().getMessage()).contains("fell below");
        assertThat(alerts.getFirst().getSeverity()).isEqualTo(Severity.CRITICAL);
    }

    @Test
    void lessThanOrEqualTriggersAtThreshold() {
        Telemetry telemetry = new Telemetry(UUID.randomUUID(), now, null, 5.0, null, null);
        AlertRule overCurrent = rule("Over current", Metric.CURRENT_A, ComparisonOperator.LTE, 5.0,
                Severity.LOW, true);

        assertThat(evaluator.evaluate(device, telemetry, List.of(overCurrent))).hasSize(1);
    }

    @Test
    void ignoresDisabledRulesAndMissingMetrics() {
        Telemetry telemetry = new Telemetry(UUID.randomUUID(), now, 99.0, null, null, null);
        AlertRule disabled = rule("Disabled", Metric.TEMPERATURE_C, ComparisonOperator.GT, 10.0,
                Severity.HIGH, false);
        AlertRule missingMetric = rule("Vibration", Metric.VIBRATION_MM_S, ComparisonOperator.GT, 1.0,
                Severity.HIGH, true);

        assertThat(evaluator.evaluate(device, telemetry, List.of(disabled, missingMetric))).isEmpty();
    }

    @Test
    void ignoresRulesScopedToAnotherDevice() {
        Telemetry telemetry = new Telemetry(UUID.randomUUID(), now, 99.0, null, null, null);
        AlertRule otherDevice = new AlertRule("Other device", Metric.TEMPERATURE_C, ComparisonOperator.GT, 10.0,
                Severity.HIGH, UUID.randomUUID(), true, Instant.now());

        assertThat(evaluator.evaluate(device, telemetry, List.of(otherDevice))).isEmpty();
    }

    @Test
    void multipleRulesCanFireForOneSample() {
        Telemetry telemetry = new Telemetry(UUID.randomUUID(), now, 95.0, 12.0, 15.0, 5.0);
        List<AlertRule> rules = List.of(
                rule("Hot", Metric.TEMPERATURE_C, ComparisonOperator.GT, 80.0, Severity.HIGH, true),
                rule("Over current", Metric.CURRENT_A, ComparisonOperator.GT, 10.0, Severity.CRITICAL, true),
                rule("Vibration", Metric.VIBRATION_MM_S, ComparisonOperator.GT, 10.0, Severity.MEDIUM, true),
                rule("Low battery", Metric.BATTERY_PCT, ComparisonOperator.LT, 20.0, Severity.CRITICAL, true),
                rule("Cold", Metric.TEMPERATURE_C, ComparisonOperator.LT, 0.0, Severity.LOW, true));

        List<Alert> alerts = evaluator.evaluate(device, telemetry, rules);

        assertThat(alerts).extracting(Alert::getRuleName)
                .containsExactly("Hot", "Over current", "Vibration", "Low battery");
    }
}
