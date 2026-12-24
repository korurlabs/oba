package com.korur.oba.shrine.device.validator;

// 1. Framework-level
import org.springframework.stereotype.Component;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.time.Instant;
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
import com.korur.oba.shrine.device.entity.DeviceProfile;
import com.korur.oba.shrine.device.enums.DeviceEnrollmentStatus;
import com.korur.oba.shrine.device.exception.ExceptionDomainDeviceError;
import com.korur.oba.shrine.device.repository.DeviceEnrollmentRepository;
import com.korur.oba.shrine.device.repository.DeviceEnrollmentRequestRepository;
import com.korur.oba.shrine.device.repository.DeviceProfileRepository;
import com.korur.oba.shrine.device.repository.DeviceRepository;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.identity.enums.UserKind;
import com.korur.oba.shrine.identity.enums.UserStatus;
import com.korur.oba.shrine.organization.entity.OrganizationMember;
import com.korur.oba.shrine.organization.enums.OrganizationMemberStatus;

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
    private final DeviceProfileRepository deviceProfileRepository;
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
     * Returns the device profile of the organization, or refuses with 404.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-21
     * @updated 2026-12-21
     * @param organizationId the organization of the request
     * @param profileId      the device profile ID
     * @return the profile
     * @throws NotFoundException DEV_NOT_004 when the organization has no profile with the ID
     */
    public DeviceProfile ensureProfileExists(UUID organizationId, UUID profileId) {
        return deviceProfileRepository.findByIdAndOrganizationId(profileId, organizationId).orElseThrow(() -> {
            loggingService.info(LOG_PREFIX, LogLayer.VALIDATOR, DeviceExceptionLogConstant.DEVICE_PROFILE_NOT_FOUND,
                    profileId, organizationId);
            return new NotFoundException(ExceptionDomainDeviceError.NOT_DEVICE_PROFILE_FOUND);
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
     * Accepts the owner of a Mac only when the user is an active person with an ACTIVE membership of the
     * device's organization, or refuses with 404.
     *
     * Bigger picture:
     * Findings about a Mac go to its owner, so the owner must be someone of the organization who can act
     * on them: never an agent, a disabled user or a removed member. A user of another organization
     * answers like an unknown one, so the check reveals nothing about other tenants.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param organizationId the organization of the device
     * @param userId         the user to make the owner
     * @param ownerMember    the user's membership of the organization, or null when there is none
     * @throws NotFoundException DEV_NOT_002 when the user is not an active person of the organization
     */
    public void ensureOwnerIsActivePerson(UUID organizationId, UUID userId, OrganizationMember ownerMember) {
        if (ownerMember != null && ownerMember.getStatus() == OrganizationMemberStatus.ACTIVE) {
            User owner = ownerMember.getUser();
            if (owner != null && owner.getKind() == UserKind.HUMAN && owner.getStatus() == UserStatus.ACTIVE) {
                return;
            }
        }
        loggingService.info(LOG_PREFIX, LogLayer.VALIDATOR, DeviceExceptionLogConstant.DEVICE_OWNER_NOT_FOUND,
                userId, organizationId);
        throw new NotFoundException(ExceptionDomainDeviceError.NOT_DEVICE_OWNER_FOUND);
    }

    /**
     * Purpose:
     * Returns the enrollment request of the organization while it is unexpired and no certificate was
     * issued for it, or refuses with 409.
     *
     * Bigger picture:
     * Issuance marks every request of the serial used, so a second order for the same Mac, placed with
     * the same or an earlier ClientIdentifier, cannot issue a second identity. The expiry is checked again
     * at issuance, because a request may expire between the order and its finalize.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param organizationId the organization of the issuing connection
     * @param requestId      the enrollment request of the order
     * @param now            the time of issuance
     * @return the unused, unexpired request
     * @throws ConflictException DEV_STA_002 when the organization has no such request, it expired or it
     *         was used
     */
    public DeviceEnrollmentRequest ensureRequestOpen(UUID organizationId, UUID requestId, Instant now) {
        Optional<DeviceEnrollmentRequest> request =
                deviceEnrollmentRequestRepository.findByIdAndOrganizationId(requestId, organizationId);
        if (request.isEmpty() || request.get().getUsedAt() != null || !request.get().getExpiresAt().isAfter(now)) {
            loggingService.info(LOG_PREFIX, LogLayer.VALIDATOR, DeviceExceptionLogConstant.ENROLLMENT_REQUEST_CLOSED,
                    requestId, organizationId);
            throw new ConflictException(ExceptionDomainDeviceError.STA_ENROLLMENT_REQUEST_CLOSED);
        }
        return request.get();
    }
}
