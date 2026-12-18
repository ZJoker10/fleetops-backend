package com.zeyad.fleetops.alert;

import java.util.UUID;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

public interface AlertRepository extends JpaRepository<Alert, UUID> {

    Page<Alert> findAllByOrderByTriggeredAtDesc(Pageable pageable);

    Page<Alert> findByStatusOrderByTriggeredAtDesc(AlertStatus status, Pageable pageable);

    Page<Alert> findByDeviceIdOrderByTriggeredAtDesc(UUID deviceId, Pageable pageable);

    Page<Alert> findByDeviceIdAndStatusOrderByTriggeredAtDesc(
            UUID deviceId, AlertStatus status, Pageable pageable);

    long countByStatus(AlertStatus status);
}
