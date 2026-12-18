package com.zeyad.fleetops.alert;

import java.util.List;
import java.util.UUID;

import jakarta.validation.Valid;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1")
public class AlertController {

    private final AlertService alertService;

    public AlertController(AlertService alertService) {
        this.alertService = alertService;
    }

    @PostMapping("/alert-rules")
    public ResponseEntity<AlertDtos.AlertRuleResponse> createRule(
            @Valid @RequestBody AlertDtos.CreateAlertRuleRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(alertService.createRule(request));
    }

    @GetMapping("/alert-rules")
    public List<AlertDtos.AlertRuleResponse> listRules() {
        return alertService.listRules();
    }

    @PatchMapping("/alert-rules/{id}/enabled")
    public AlertDtos.AlertRuleResponse toggleRule(
            @PathVariable UUID id,
            @Valid @RequestBody AlertDtos.ToggleRuleRequest request) {
        return alertService.setRuleEnabled(id, request.enabled());
    }

    @DeleteMapping("/alert-rules/{id}")
    public ResponseEntity<Void> deleteRule(@PathVariable UUID id) {
        alertService.deleteRule(id);
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/alerts")
    public Page<AlertDtos.AlertResponse> listAlerts(
            @RequestParam(required = false) AlertStatus status,
            @RequestParam(required = false) UUID deviceId,
            @PageableDefault(size = 20) Pageable pageable) {
        return alertService.listAlerts(status, deviceId, pageable);
    }

    @PostMapping("/alerts/{id}/acknowledge")
    public AlertDtos.AlertResponse acknowledge(
            @PathVariable UUID id,
            @AuthenticationPrincipal Jwt jwt) {
        return alertService.acknowledge(id, jwt.getClaimAsString("username"));
    }
}
