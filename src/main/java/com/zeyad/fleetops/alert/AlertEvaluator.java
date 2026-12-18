package com.zeyad.fleetops.alert;

import java.util.ArrayList;
import java.util.List;

import com.zeyad.fleetops.device.Device;
import com.zeyad.fleetops.telem.Telemetry;
import org.springframework.stereotype.Component;

/**
 * Pure rule evaluation: given a telemetry sample and the enabled rules, produce the alerts that
 * should fire. Kept free of persistence so it can be unit tested directly.
 */
@Component
public class AlertEvaluator {

    public List<Alert> evaluate(Device device, Telemetry telemetry, List<AlertRule> rules) {
        if (device == null || telemetry == null || rules == null || rules.isEmpty()) {
            return List.of();
        }
        List<Alert> triggered = new ArrayList<>();
        for (AlertRule rule : rules) {
            if (!rule.isEnabled()) {
                continue;
            }
            if (rule.getDeviceId() != null && !rule.getDeviceId().equals(device.getId())) {
                continue;
            }
            Double value = rule.getMetric().extract(
                    telemetry.getTemperatureC(),
                    telemetry.getCurrentA(),
                    telemetry.getVibrationMmS(),
                    telemetry.getBatteryPct());
            if (value == null) {
                continue;
            }
            if (!rule.getOperator().test(value, rule.getThreshold())) {
                continue;
            }
            String message = String.format(
                    "%s: %s = %.2f %s",
                    device.getName(),
                    rule.getMetric().wireName(),
                    value,
                    rule.getOperator().describe(value, rule.getThreshold()));
            triggered.add(new Alert(
                    device.getId(),
                    rule.getId(),
                    rule.getName(),
                    rule.getMetric(),
                    value,
                    rule.getThreshold(),
                    rule.getSeverity(),
                    message,
                    telemetry.getTs()));
        }
        return triggered;
    }
}
