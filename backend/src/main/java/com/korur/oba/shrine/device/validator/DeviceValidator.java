package com.korur.oba.shrine.device.validator;

// 1. Framework-level
import org.springframework.stereotype.Component;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.dojo.exception.internal.business.ConflictException;
import com.korur.oba.dojo.exception.internal.business.NotFoundException;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.device.constant.DeviceExceptionLogConstant;
import com.korur.oba.shrine.device.entity.Device;
import com.korur.oba.shrine.device.entity.DeviceEnrollment;
import com.korur.oba.shrine.device.entity.DeviceEnrollmentRequest;
import com.korur.oba.shrine.device.enums.DeviceEnrollmentStatus;
import com.korur.oba.shrine.device.exception.ExceptionDomainDeviceError;
import com.korur.oba.shrine.device.repository.DeviceEnrollmentRepository;
import com.korur.oba.shrine.device.repository.DeviceEnrollmentRequestRepository;
import com.korur.oba.shrine.device.repository.DeviceRepository;

/**
 * Purpose:
 * The device rules that need the database: the device belongs to the organization, and it has an
 * ACTIVE enrollment to send a command to. A device of another organization answers exactly like a
 * missing one, so its id reveals nothing to another tenant. Each refusal is a client error, logged at
 * info before the throw.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-20
 * @updated 2026-12-20
 */
@Component
@RequiredArgsConstructor
public class DeviceValidator {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(DeviceValidator.class);

    private final DeviceRepository deviceRepository;
    private final DeviceEnrollmentRepository deviceEnrollmentRepository;
    private final DeviceEnrollmentRequestRepository deviceEnrollmentRequestRepository;
    private final LoggingService loggingService;

    /**
     * Purpose:
     * Returns the live device of the organization, or refuses with 404.
     *
     * Bigger picture:
     * Every read of one device passes through here.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param organizationId the organization of the request
     * @param deviceId       the device ID
     * @return the device
     * @throws NotFoundException DEV_NOT_001 when the organization has no live device with the ID
     */
    public Device ensureDeviceExists(UUID organizationId, UUID deviceId) {
        return deviceRepository.findByIdAndOrganizationId(deviceId, organizationId).orElseThrow(() -> {
            loggingService.info(LOG_PREFIX, LogLayer.VALIDATOR, DeviceExceptionLogConstant.DEVICE_NOT_FOUND,
                    deviceId, organizationId);
            return new NotFoundException(ExceptionDomainDeviceError.NOT_DEVICE_FOUND);
        });
    }

    /**
     * Purpose:
     * Returns the live device of the organization locked until the transaction ends, or refuses with
     * 404.
     *
     * Bigger picture:
     * Every change to a device, its enrollments or its command queue takes this lock first, so two
     * changes to one Mac never interleave.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param organizationId the organization of the request
     * @param deviceId       the device ID
     * @return the locked device
     * @throws NotFoundException DEV_NOT_001 when the organization has no live device with the ID
     */
    public Device ensureDeviceExistsForUpdate(UUID organizationId, UUID deviceId) {
        return deviceRepository.findByIdAndOrganizationIdForUpdate(deviceId, organizationId).orElseThrow(() -> {
            loggingService.info(LOG_PREFIX, LogLayer.VALIDATOR, DeviceExceptionLogConstant.DEVICE_NOT_FOUND,
                    deviceId, organizationId);
            return new NotFoundException(ExceptionDomainDeviceError.NOT_DEVICE_FOUND);
        });
    }

    /**
     * Purpose:
     * Returns the ACTIVE enrollment of the device, or refuses with 409.
     *
     * Bigger picture:
     * A command always goes to the Mac's current management identity; a Mac without one has nobody to
     * send it to. A caller that holds the device-row lock keeps the enrollment ACTIVE until it commits.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param organizationId the organization of the request
     * @param deviceId       the device ID
     * @return the ACTIVE enrollment
     * @throws ConflictException DEV_STA_001 when the device has no ACTIVE enrollment
     */
    public DeviceEnrollment ensureActiveEnrollment(UUID organizationId, UUID deviceId) {
        return deviceEnrollmentRepository.findByDeviceIdAndOrganizationIdAndStatus(deviceId, organizationId,
                DeviceEnrollmentStatus.ACTIVE).orElseThrow(() -> {
                    loggingService.info(LOG_PREFIX, LogLayer.VALIDATOR,
                            DeviceExceptionLogConstant.DEVICE_NOT_ENROLLED, deviceId, organizationId);
                    return new ConflictException(ExceptionDomainDeviceError.STA_DEVICE_NOT_ENROLLED);
                });
    }

    /**
     * Purpose:
     * Returns the enrollment request of the organization while no certificate was issued for it, or
     * refuses with 409.
     *
     * Bigger picture:
     * Issuance marks every request of the serial used, so a second order for the same Mac, placed with
     * the same or an earlier ClientIdentifier, cannot issue a second identity.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param organizationId the organization of the issuing connection
     * @param requestId      the enrollment request of the order
     * @return the unused request
     * @throws ConflictException DEV_STA_002 when the organization has no such request or it was used
     */
    public DeviceEnrollmentRequest ensureRequestOpen(UUID organizationId, UUID requestId) {
        Optional<DeviceEnrollmentRequest> request =
                deviceEnrollmentRequestRepository.findByIdAndOrganizationId(requestId, organizationId);
        if (request.isEmpty() || request.get().getUsedAt() != null) {
            loggingService.info(LOG_PREFIX, LogLayer.VALIDATOR, DeviceExceptionLogConstant.ENROLLMENT_REQUEST_CLOSED,
                    requestId, organizationId);
            throw new ConflictException(ExceptionDomainDeviceError.STA_ENROLLMENT_REQUEST_CLOSED);
        }
        return request.get();
    }
}
