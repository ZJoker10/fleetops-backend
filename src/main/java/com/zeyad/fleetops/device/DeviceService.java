package com.zeyad.fleetops.device;

import java.time.Instant;
import java.util.UUID;

import com.zeyad.fleetops.common.ConflictException;
import com.zeyad.fleetops.common.NotFoundException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class DeviceService {

    private final DeviceRepository deviceRepository;

    public DeviceService(DeviceRepository deviceRepository) {
        this.deviceRepository = deviceRepository;
    }

    @Transactional
    public DeviceDtos.DeviceResponse register(DeviceDtos.RegisterDeviceRequest request) {
        String serialNumber = request.serialNumber().trim();
        if (deviceRepository.existsBySerialNumber(serialNumber)) {
            throw new ConflictException("A device with serial number already exists: " + serialNumber);
        }
        Device device = new Device(
                request.name().trim(),
                trimToNull(request.model()),
                serialNumber,
                trimToNull(request.location()),
                Instant.now());
        return DeviceDtos.DeviceResponse.from(deviceRepository.save(device));
    }

    @Transactional(readOnly = true)
    public DeviceDtos.DeviceResponse get(UUID id) {
        return DeviceDtos.DeviceResponse.from(requireDevice(id));
    }

    @Transactional(readOnly = true)
    public Page<DeviceDtos.DeviceResponse> list(DeviceStatus status, Pageable pageable) {
        Page<Device> page = status == null
                ? deviceRepository.findAll(pageable)
                : deviceRepository.findByStatus(status, pageable);
        return page.map(DeviceDtos.DeviceResponse::from);
    }

    @Transactional
    public DeviceDtos.DeviceResponse updateStatus(UUID id, DeviceStatus status) {
        Device device = requireDevice(id);
        device.setStatus(status);
        return DeviceDtos.DeviceResponse.from(device);
    }

    @Transactional
    public void delete(UUID id) {
        if (!deviceRepository.existsById(id)) {
            throw new NotFoundException("Device not found: " + id);
        }
        deviceRepository.deleteById(id);
    }

    @Transactional(readOnly = true)
    public Device requireDevice(UUID id) {
        return deviceRepository.findById(id)
                .orElseThrow(() -> new NotFoundException("Device not found: " + id));
    }

    @Transactional(readOnly = true)
    public Device requireDeviceBySerial(String serialNumber) {
        return deviceRepository.findBySerialNumber(serialNumber.trim())
                .orElseThrow(() -> new NotFoundException("Device not found for serial number: " + serialNumber));
    }

    private static String trimToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }
}
