package com.zeyad.fleetops.device;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

public interface DeviceRepository extends JpaRepository<Device, UUID> {

    boolean existsBySerialNumber(String serialNumber);

    Optional<Device> findBySerialNumber(String serialNumber);

    Page<Device> findByStatus(DeviceStatus status, Pageable pageable);

    List<Device> findByStatusAndLastSeenAtBefore(DeviceStatus status, Instant cutoff);
}
