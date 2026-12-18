package com.zeyad.fleetops.telem;

import java.util.UUID;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface TelemetryRepository extends JpaRepository<Telemetry, Long> {

    Page<Telemetry> findByDeviceIdOrderByTsDesc(UUID deviceId, Pageable pageable);

    @Query("""
            select t from Telemetry t
            where t.deviceId = :deviceId
              and t.ts >= :from
              and t.ts <= :to
            order by t.ts desc
            """)
    Page<Telemetry> findInRange(
            @Param("deviceId") UUID deviceId,
            @Param("from") java.time.Instant from,
            @Param("to") java.time.Instant to,
            Pageable pageable);
}
