package com.korur.oba.connect.apple.validator;

// 1. Framework-level
import org.springframework.stereotype.Component;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.connect.apple.constant.validator.AppleConnectionValidatorLogConstant;
import com.korur.oba.connect.apple.entity.AppleConnection;
import com.korur.oba.connect.apple.exception.ExceptionDomainAppleError;
import com.korur.oba.connect.apple.properties.ApplePlatformSettings;
import com.korur.oba.connect.apple.repository.AppleConnectionRepository;
import com.korur.oba.dojo.exception.internal.business.ConflictException;
import com.korur.oba.dojo.exception.internal.business.NotFoundException;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.device.service.DeviceEnrollmentQueryService;

/**
 * Purpose:
 * Checks the rules of an organization's Apple connection that a request annotation cannot express: the
 * connection's organization, one connection per organization, no enrolled Mac before a delete, and a
 * configured vendor identity before a push certificate request.
 *
 * Bigger picture:
 * Each refusal logs why with the ids and throws, so the services call these methods first and never
 * inline a check.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-20
 * @updated 2026-12-20
 */
@Component
@RequiredArgsConstructor
public class AppleConnectionValidator {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(AppleConnectionValidator.class);

    private final AppleConnectionRepository appleConnectionRepository;
    private final DeviceEnrollmentQueryService deviceEnrollmentQueryService;
    private final ApplePlatformSettings applePlatformSettings;
    private final LoggingService loggingService;

    /**
     * Purpose:
     * Ensures the organization has the connection and returns it.
     *
     * Bigger picture:
     * A connection of another organization is a missing one, so its id reveals nothing to another tenant.
     *
     * @param organizationId organization of the request
     * @param connectionId   ID of the connection
     * @return the connection
     * @throws NotFoundException NOT_APPLE_CONNECTION_FOUND if the organization has no such connection
     */
    public AppleConnection ensureConnectionExists(UUID organizationId, UUID connectionId) {
        return appleConnectionRepository.findByIdAndOrganizationId(connectionId, organizationId)
                .orElseThrow(() -> {
                    loggingService.info(LOG_PREFIX, LogLayer.VALIDATOR,
                            AppleConnectionValidatorLogConstant.CONNECTION_NOT_FOUND, connectionId);
                    return new NotFoundException(ExceptionDomainAppleError.NOT_APPLE_CONNECTION_FOUND);
                });
    }

    /**
     * Purpose:
     * Ensures the organization has the connection and returns it locked until the transaction ends.
     *
     * Bigger picture:
     * Each upload step writes the whole row, so two steps of one connection run one after the other and
     * neither overwrites what the other stored.
     *
     * @param organizationId organization of the request
     * @param connectionId   ID of the connection
     * @return the locked connection
     * @throws NotFoundException NOT_APPLE_CONNECTION_FOUND if the organization has no such connection
     */
    public AppleConnection ensureConnectionExistsForUpdate(UUID organizationId, UUID connectionId) {
        return appleConnectionRepository.findByIdAndOrganizationIdForUpdate(connectionId, organizationId)
                .orElseThrow(() -> {
                    loggingService.info(LOG_PREFIX, LogLayer.VALIDATOR,
                            AppleConnectionValidatorLogConstant.CONNECTION_NOT_FOUND, connectionId);
                    return new NotFoundException(ExceptionDomainAppleError.NOT_APPLE_CONNECTION_FOUND);
                });
    }

    /**
     * Purpose:
     * Ensures the organization has no connection yet.
     *
     * Bigger picture:
     * A Mac reaches its organization's credentials through the one connection, so a second one would
     * leave it unclear which device CA and push certificate a Mac belongs to. The unique constraint on
     * organization_id backs this check against a concurrent create.
     *
     * @param organizationId organization of the request
     * @throws ConflictException STA_APPLE_CONNECTION_EXISTS if the organization already has a connection
     */
    public void ensureNoConnectionYet(UUID organizationId) {
        Optional<AppleConnection> existing = appleConnectionRepository.findByOrganizationId(organizationId);
        if (existing.isPresent()) {
            loggingService.info(LOG_PREFIX, LogLayer.VALIDATOR, AppleConnectionValidatorLogConstant.CONNECTION_EXISTS,
                    existing.get().getId());
            throw new ConflictException(ExceptionDomainAppleError.STA_APPLE_CONNECTION_EXISTS);
        }
    }

    /**
     * Purpose:
     * Ensures no Mac of the organization still depends on the connection.
     *
     * Bigger picture:
     * Deleting the connection deletes the device CA that issued every Mac's identity and the escrow key
     * every FileVault recovery key is encrypted to, so a Mac with an enrollment that is PENDING,
     * AUTHENTICATED or ACTIVE would be stranded and its recovery key lost.
     *
     * @param connection the connection about to be deleted
     * @throws ConflictException STA_APPLE_CONNECTION_IN_USE if an enrollment of the organization is open
     */
    public void ensureNoEnrolledMac(AppleConnection connection) {
        if (deviceEnrollmentQueryService.hasOpenEnrollment(connection.getOrganizationId())) {
            loggingService.info(LOG_PREFIX, LogLayer.VALIDATOR, AppleConnectionValidatorLogConstant.CONNECTION_IN_USE,
                    connection.getId());
            throw new ConflictException(ExceptionDomainAppleError.STA_APPLE_CONNECTION_IN_USE);
        }
    }

    /**
     * Purpose:
     * Ensures Korur's MDM vendor identity is configured, without which Apple issues no push certificate.
     *
     * @throws ConflictException STA_APPLE_MDM_VENDOR_NOT_CONFIGURED if the vendor pair is not set
     */
    public void ensureMdmVendorConfigured() {
        if (!applePlatformSettings.isMdmVendorConfigured()) {
            loggingService.info(LOG_PREFIX, LogLayer.VALIDATOR,
                    AppleConnectionValidatorLogConstant.MDM_VENDOR_NOT_CONFIGURED);
            throw new ConflictException(ExceptionDomainAppleError.STA_APPLE_MDM_VENDOR_NOT_CONFIGURED);
        }
    }
}
