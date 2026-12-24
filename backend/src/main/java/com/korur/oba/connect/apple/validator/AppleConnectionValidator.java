package com.korur.oba.connect.apple.validator;

// 1. Framework-level
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.multipart.MultipartFile;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.connect.apple.abm.constant.AbmConstant;
import com.korur.oba.connect.apple.constant.ApnsConstant;
import com.korur.oba.connect.apple.constant.validator.AppleConnectionValidatorLogConstant;
import com.korur.oba.connect.apple.entity.AppleConnection;
import com.korur.oba.connect.apple.exception.ExceptionDomainAppleError;
import com.korur.oba.connect.apple.properties.ApplePlatformSettings;
import com.korur.oba.connect.apple.repository.AppleConnectionRepository;
import com.korur.oba.dojo.exception.enums.ExceptionApiError;
import com.korur.oba.dojo.exception.enums.ExceptionValidationError;
import com.korur.oba.dojo.exception.internal.business.BadRequestException;
import com.korur.oba.dojo.exception.internal.business.ConflictException;
import com.korur.oba.dojo.exception.internal.business.NotFoundException;
import com.korur.oba.dojo.exception.internal.business.ValidationException;
import com.korur.oba.dojo.exception.internal.infrastructure.ApplicationException;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.device.service.DeviceEnrollmentQueryService;

/**
 * Purpose:
 * Checks the rules of an organization's Apple connection that a request annotation cannot express: the
 * connection's organization, one connection per organization, no enrolled Mac before a delete, and the
 * push certificate steps: a configured vendor identity, a waiting request, an uploaded file within its
 * limit and a push topic that never changes, and an Apple Business server token file within its limit.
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
     * A delete and a Mac's issuance also take this lock first, so neither can miss what the other writes.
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
     * Ensures the organization has its one connection and returns it.
     *
     * Bigger picture:
     * Device work that is not tied to a device path, such as opening an escrowed key, finds the
     * connection through the organization of the request alone.
     *
     * @param organizationId organization of the request
     * @return the organization's connection
     * @throws NotFoundException NOT_APPLE_CONNECTION_FOUND if the organization has no connection
     */
    public AppleConnection ensureOrganizationConnectionExists(UUID organizationId) {
        return appleConnectionRepository.findByOrganizationId(organizationId).orElseThrow(() -> {
            loggingService.info(LOG_PREFIX, LogLayer.VALIDATOR,
                    AppleConnectionValidatorLogConstant.ORGANIZATION_CONNECTION_NOT_FOUND);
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

    /**
     * Purpose:
     * Ensures a push certificate request of the connection is waiting for its certificate.
     *
     * Bigger picture:
     * A push certificate is accepted only for the key of the latest request, so an upload with no request
     * waiting has no key to belong to.
     *
     * @param connection the connection
     * @throws ConflictException STA_APPLE_APNS_REQUEST_MISSING if no request is waiting
     */
    public void ensureApnsRequestPending(AppleConnection connection) {
        if (connection.getApnsPendingKeyEncrypted() == null) {
            loggingService.info(LOG_PREFIX, LogLayer.VALIDATOR,
                    AppleConnectionValidatorLogConstant.APNS_REQUEST_MISSING, connection.getId());
            throw new ConflictException(ExceptionDomainAppleError.STA_APPLE_APNS_REQUEST_MISSING);
        }
    }

    /**
     * Purpose:
     * Ensures the uploaded push certificate file is present, not empty and within its size limit.
     *
     * Bigger picture:
     * A push certificate PEM is about 2 KB, so the limit is far below the default multipart limit; the
     * file is read into memory only after this check. Neither the content nor the file name is logged.
     *
     * @param file the uploaded file part
     * @throws ValidationException  when the part is missing or empty
     * @throws ApplicationException 413 FILE_TOO_LARGE when the file is above the limit
     */
    public void ensureCertificateUploadable(MultipartFile file) {
        if (file == null || file.isEmpty()) {
            loggingService.info(LOG_PREFIX, LogLayer.VALIDATOR,
                    AppleConnectionValidatorLogConstant.CERTIFICATE_FILE_MISSING);
            throw new ValidationException(ExceptionValidationError.VALIDATION,
                    Map.of(ApnsConstant.PART_FILE, ApnsConstant.FILE_REQUIRED_MESSAGE));
        }
        if (file.getSize() > ApnsConstant.CERTIFICATE_UPLOAD_MAX_BYTES) {
            loggingService.info(LOG_PREFIX, LogLayer.VALIDATOR,
                    AppleConnectionValidatorLogConstant.CERTIFICATE_FILE_TOO_LARGE, file.getSize(),
                    ApnsConstant.CERTIFICATE_UPLOAD_MAX_BYTES);
            throw new ApplicationException(HttpStatus.PAYLOAD_TOO_LARGE, ExceptionApiError.FILE_TOO_LARGE,
                    Map.of(ApnsConstant.FIELD_LIMIT_BYTES, ApnsConstant.CERTIFICATE_UPLOAD_MAX_BYTES));
        }
    }

    /**
     * Purpose:
     * Ensures the uploaded Apple Business server token file is present, not empty and within its size limit.
     *
     * Bigger picture:
     * The .p7m is about 5 KB and is read whole into memory to be decrypted, so the limit is far below the
     * default multipart limit and is checked before any byte is read. Neither the content nor the file name
     * is logged, because the file holds the encrypted token.
     *
     * @param file the uploaded file part
     * @throws ValidationException  when the part is missing or empty
     * @throws ApplicationException 413 FILE_TOO_LARGE when the file is above the limit
     */
    public void ensureServerTokenUploadable(MultipartFile file) {
        if (file == null || file.isEmpty()) {
            loggingService.info(LOG_PREFIX, LogLayer.VALIDATOR,
                    AppleConnectionValidatorLogConstant.SERVER_TOKEN_FILE_MISSING);
            throw new ValidationException(ExceptionValidationError.VALIDATION,
                    Map.of(AbmConstant.PART_FILE, AbmConstant.FILE_REQUIRED_MESSAGE));
        }
        if (file.getSize() > AbmConstant.SERVER_TOKEN_UPLOAD_MAX_BYTES) {
            loggingService.info(LOG_PREFIX, LogLayer.VALIDATOR,
                    AppleConnectionValidatorLogConstant.SERVER_TOKEN_FILE_TOO_LARGE, file.getSize(),
                    AbmConstant.SERVER_TOKEN_UPLOAD_MAX_BYTES);
            throw new ApplicationException(HttpStatus.PAYLOAD_TOO_LARGE, ExceptionApiError.FILE_TOO_LARGE,
                    Map.of(AbmConstant.FIELD_LIMIT_BYTES, AbmConstant.SERVER_TOKEN_UPLOAD_MAX_BYTES));
        }
    }

    /**
     * Purpose:
     * Ensures the push certificate names an MDM push topic.
     *
     * Bigger picture:
     * Apple's MDM push certificates carry the topic in the subject UID, starting with com.apple.mgmt.; any
     * other certificate, even one of the right key, cannot push to a Mac.
     *
     * @param topic the subject UID of the uploaded certificate, or null when it has none
     * @throws BadRequestException API_APPLE_APNS_TOPIC_MISSING if it is no MDM push topic
     */
    public void ensureApnsTopic(String topic) {
        if (topic == null || !topic.startsWith(ApnsConstant.TOPIC_PREFIX)
                || topic.length() == ApnsConstant.TOPIC_PREFIX.length()) {
            loggingService.info(LOG_PREFIX, LogLayer.VALIDATOR, AppleConnectionValidatorLogConstant.APNS_TOPIC_MISSING);
            throw new BadRequestException(ExceptionDomainAppleError.API_APPLE_APNS_TOPIC_MISSING);
        }
    }

    /**
     * Purpose:
     * Ensures a renewed push certificate keeps the connection's topic.
     *
     * Bigger picture:
     * Every enrolled Mac is bound to the topic it enrolled with; a certificate of another topic comes from
     * another Apple Account and would silently stop every push. The first certificate sets the topic.
     *
     * @param connection the connection
     * @param topic      the topic of the uploaded certificate
     * @throws BadRequestException API_APPLE_APNS_TOPIC_CHANGED if a stored topic differs
     */
    public void ensureApnsTopicUnchanged(AppleConnection connection, String topic) {
        if (connection.getApnsTopic() != null && !connection.getApnsTopic().equals(topic)) {
            loggingService.info(LOG_PREFIX, LogLayer.VALIDATOR, AppleConnectionValidatorLogConstant.APNS_TOPIC_CHANGED,
                    connection.getId(), connection.getApnsTopic(), topic);
            throw new BadRequestException(ExceptionDomainAppleError.API_APPLE_APNS_TOPIC_CHANGED);
        }
    }

    /**
     * Purpose:
     * Ensures a connection exists, whichever organization it belongs to, for a job that spans every
     * organization and takes the organization from the connection.
     *
     * @param connectionId ID of the connection
     * @return the connection
     * @throws NotFoundException NOT_APPLE_CONNECTION_FOUND if the connection was deleted meanwhile
     */
    public AppleConnection ensureConnectionExistsById(UUID connectionId) {
        return appleConnectionRepository.findById(connectionId)
                .orElseThrow(() -> {
                    loggingService.info(LOG_PREFIX, LogLayer.VALIDATOR,
                            AppleConnectionValidatorLogConstant.CONNECTION_NOT_FOUND, connectionId);
                    return new NotFoundException(ExceptionDomainAppleError.NOT_APPLE_CONNECTION_FOUND);
                });
    }
}
