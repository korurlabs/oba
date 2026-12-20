package com.korur.oba.shrine.device.service.impl;

// 1. Framework-level
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.device.constant.service.DeviceAbmServiceLogConstant;
import com.korur.oba.shrine.device.dto.DeviceAbmEntry;
import com.korur.oba.shrine.device.entity.Device;
import com.korur.oba.shrine.device.repository.DeviceRepository;
import com.korur.oba.shrine.device.service.DeviceAbmService;

/**
 * Purpose:
 * Writes the Apple Business state of the organization's Macs; see {@link DeviceAbmService}.
 *
 * Bigger picture:
 * The device row is read under its lock before it is changed, because a save writes every column and
 * would otherwise put back what a check-in of the same Mac wrote meanwhile.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-20
 * @updated 2026-12-20
 */
@Service
@RequiredArgsConstructor
public class DeviceAbmServiceImpl implements DeviceAbmService {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(DeviceAbmServiceImpl.class);

    private final DeviceRepository deviceRepository;
    private final LoggingService loggingService;

    @Override
    @Transactional
    public void applyAbmEntry(UUID organizationId, DeviceAbmEntry entry) {
        // Record what was asked, without the serial number.
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, DeviceAbmServiceLogConstant.ENTRY_APPLYING,
                organizationId);
        // The organization's live device with the serial, locked until the commit.
        Optional<Device> found = deviceRepository.findByOrganizationIdAndSerialNumberForUpdate(organizationId,
                entry.serialNumber());
        // Store the list's state on it, or make the device of a newly listed Mac.
        boolean stored = saveListedDevice(found, organizationId, entry);
        // Record the outcome.
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, DeviceAbmServiceLogConstant.ENTRY_APPLIED,
                organizationId, stored);
    }

    @Override
    @Transactional
    public void recordProfileOutcome(UUID organizationId, String serialNumber, String profileUuid, String errorCode) {
        // Record what was asked, without the serial number.
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, DeviceAbmServiceLogConstant.PROFILE_OUTCOME_RECORDING,
                organizationId, errorCode);
        // The organization's live device with the serial, locked until the commit.
        Optional<Device> found = deviceRepository.findByOrganizationIdAndSerialNumberForUpdate(organizationId,
                serialNumber);
        // A success stores the profile and clears an earlier failure; a failure keeps the profile it had.
        boolean stored = saveProfileOutcome(found, profileUuid, errorCode);
        // Record the outcome.
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, DeviceAbmServiceLogConstant.PROFILE_OUTCOME_RECORDED,
                organizationId, stored);
    }

    /**
     * Writes the list's state. A Mac removed before Ulak ever stored it gets no row: it can no longer
     * enroll through Apple Business, so the row would only show a Mac the organization does not manage.
     */
    private boolean saveListedDevice(Optional<Device> found, UUID organizationId, DeviceAbmEntry entry) {
        Device device;
        if (found.isPresent()) {
            device = found.get();
        } else if (entry.removedAt() != null) {
            return false;
        } else {
            device = Device.builder().organizationId(organizationId).serialNumber(entry.serialNumber()).build();
        }
        // A removal keeps when the Mac was assigned and last listed; a listed Mac clears an earlier removal.
        if (entry.removedAt() == null) {
            device.setAbmAssignedAt(entry.assignedAt());
            device.setAbmListedAt(entry.listedAt());
        }
        device.setAbmRemovedAt(entry.removedAt());
        device.setAbmProfileUuid(entry.profileUuid());
        // A profile Apple reports on the Mac ends an earlier failed assignment.
        if (entry.profileUuid() != null) {
            device.setAbmProfileError(null);
        }
        deviceRepository.save(device);
        return true;
    }

    /**
     * Writes Apple's answer for one Mac. A Mac deleted since the assignment has nothing to record.
     */
    private boolean saveProfileOutcome(Optional<Device> found, String profileUuid, String errorCode) {
        if (found.isEmpty()) {
            return false;
        }
        Device device = found.get();
        if (errorCode == null) {
            device.setAbmProfileUuid(profileUuid);
        }
        device.setAbmProfileError(errorCode);
        deviceRepository.save(device);
        return true;
    }
}
