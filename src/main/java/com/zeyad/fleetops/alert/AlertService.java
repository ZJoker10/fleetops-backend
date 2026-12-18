package com.zeyad.fleetops.alert;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import com.zeyad.fleetops.common.ConflictException;
import com.zeyad.fleetops.common.NotFoundException;
import com.zeyad.fleetops.device.Device;
import com.zeyad.fleetops.device.DeviceService;
import com.zeyad.fleetops.realtime.FleetEventBroadcaster;
import com.zeyad.fleetops.telem.Telemetry;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AlertService {

    private final AlertRuleRepository ruleRepository;
    private final AlertRepository alertRepository;
    private final DeviceService deviceService;
    private final AlertEvaluator evaluator;
    private final FleetEventBroadcaster broadcaster;
    private final Counter triggeredCounter;

    public AlertService(
            AlertRuleRepository ruleRepository,
            AlertRepository alertRepository,
            DeviceService deviceService,
            AlertEvaluator evaluator,
            FleetEventBroadcaster broadcaster,
            MeterRegistry meterRegistry) {
        this.ruleRepository = ruleRepository;
        this.alertRepository = alertRepository;
        this.deviceService = deviceService;
        this.evaluator = evaluator;
        this.broadcaster = broadcaster;
        this.triggeredCounter = Counter.builder("fleetops.alerts.triggered")
                .description("Alerts triggered by telemetry evaluation")
                .register(meterRegistry);
    }

    @Transactional
    public AlertDtos.AlertRuleResponse createRule(AlertDtos.CreateAlertRuleRequest request) {
        if (request.deviceId() != null) {
            deviceService.requireDevice(request.deviceId());
        }
        boolean enabled = request.enabled() == null || request.enabled();
        AlertRule rule = new AlertRule(
                request.name().trim(),
                request.metric(),
                request.operator(),
                request.threshold(),
                request.severity(),
                request.deviceId(),
                enabled,
                Instant.now());
        return AlertDtos.AlertRuleResponse.from(ruleRepository.save(rule));
    }

    @Transactional(readOnly = true)
    public List<AlertDtos.AlertRuleResponse> listRules() {
        return ruleRepository.findAllByOrderByCreatedAtAsc().stream()
                .map(AlertDtos.AlertRuleResponse::from)
                .toList();
    }

    @Transactional
    public AlertDtos.AlertRuleResponse setRuleEnabled(UUID id, boolean enabled) {
        AlertRule rule = ruleRepository.findById(id)
                .orElseThrow(() -> new NotFoundException("Alert rule not found: " + id));
        rule.setEnabled(enabled);
        return AlertDtos.AlertRuleResponse.from(rule);
    }

    @Transactional
    public void deleteRule(UUID id) {
        if (!ruleRepository.existsById(id)) {
            throw new NotFoundException("Alert rule not found: " + id);
        }
        ruleRepository.deleteById(id);
    }

    @Transactional
    public List<Alert> evaluateAndSave(Device device, Telemetry telemetry) {
        List<AlertRule> rules = ruleRepository.findByEnabledTrue();
        List<Alert> triggered = evaluator.evaluate(device, telemetry, rules);
        if (triggered.isEmpty()) {
            return List.of();
        }
        List<Alert> saved = alertRepository.saveAll(triggered);
        triggeredCounter.increment(saved.size());
        return saved;
    }

    @Transactional(readOnly = true)
    public Page<AlertDtos.AlertResponse> listAlerts(AlertStatus status, UUID deviceId, Pageable pageable) {
        Page<Alert> page;
        if (deviceId != null && status != null) {
            page = alertRepository.findByDeviceIdAndStatusOrderByTriggeredAtDesc(deviceId, status, pageable);
        } else if (deviceId != null) {
            page = alertRepository.findByDeviceIdOrderByTriggeredAtDesc(deviceId, pageable);
        } else if (status != null) {
            page = alertRepository.findByStatusOrderByTriggeredAtDesc(status, pageable);
        } else {
            page = alertRepository.findAllByOrderByTriggeredAtDesc(pageable);
        }
        return page.map(AlertDtos.AlertResponse::from);
    }

    @Transactional(readOnly = true)
    public long countOpen() {
        return alertRepository.countByStatus(AlertStatus.OPEN);
    }

    @Transactional
    public AlertDtos.AlertResponse acknowledge(UUID id, String username) {
        Alert alert = alertRepository.findById(id)
                .orElseThrow(() -> new NotFoundException("Alert not found: " + id));
        if (alert.getStatus() == AlertStatus.ACKNOWLEDGED) {
            throw new ConflictException("Alert already acknowledged: " + id);
        }
        alert.acknowledge(username, Instant.now());
        AlertDtos.AlertResponse response = AlertDtos.AlertResponse.from(alert);
        broadcaster.publishAlert(response);
        return response;
    }
}
