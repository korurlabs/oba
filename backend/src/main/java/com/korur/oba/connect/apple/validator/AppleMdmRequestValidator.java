package com.korur.oba.connect.apple.validator;

// 1. Framework-level
import org.springframework.stereotype.Component;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.connect.apple.constant.validator.AppleMdmRequestValidatorLogConstant;
import com.korur.oba.connect.apple.dto.AppleMdmConnection;
import com.korur.oba.connect.apple.exception.ExceptionDomainAppleError;
import com.korur.oba.connect.apple.properties.ApplePlatformSettings;
import com.korur.oba.connect.apple.service.AppleConnectionQueryService;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.exception.enums.ExceptionInternalError;
import com.korur.oba.dojo.exception.internal.business.BadRequestException;
import com.korur.oba.dojo.exception.internal.infrastructure.InternalServerErrorException;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.device.enums.DeviceCheckInMessageType;
import com.korur.oba.shrine.device.enums.DeviceCommandRequestType;

/**
 * Purpose:
 * Resolves the Apple connection a device path names and refuses a device message it cannot read.
 *
 * Bigger picture:
 * A Mac sends no organization: the connection segment of its path is the only source of it. Without the
 * public origin of the device URLs the device paths are off and every request is refused. A malformed or
 * unknown id resolves to nothing, which the chain answers 401, never 404, so the paths reveal nothing
 * about which connections exist.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-20
 * @updated 2026-12-20
 */
@Component
@RequiredArgsConstructor
public class AppleMdmRequestValidator {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(AppleMdmRequestValidator.class);
    // "/ulak/mdm/{connectionId}/..." split on "/" puts the connection id at this index.
    private static final int CONNECTION_SEGMENT_INDEX = 3;

    private final ApplePlatformSettings applePlatformSettings;
    private final AppleConnectionQueryService appleConnectionQueryService;
    private final LoggingService loggingService;

    /**
     * Purpose:
     * Resolves the Apple connection of a device request path.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param requestPath the request URI, without query
     * @return the connection, empty when the device paths are off or the id is malformed or unknown
     */
    public Optional<AppleMdmConnection> resolveConnection(String requestPath) {
        // Record what was asked.
        loggingService.observe(LOG_PREFIX, LogLayer.VALIDATOR, AppleMdmRequestValidatorLogConstant.CONNECTION_RESOLVING,
                requestPath);
        // Without the public origin the device paths refuse every request; else read the id in the path.
        UUID connectionId = selectConnectionId(applePlatformSettings.isAcmeConfigured(), requestPath);
        // Look the connection up only for a well-formed id.
        Optional<AppleMdmConnection> connection = findConnection(connectionId);
        // Record whether it resolved.
        loggingService.observe(LOG_PREFIX, LogLayer.VALIDATOR, AppleMdmRequestValidatorLogConstant.CONNECTION_RESOLVED,
                requestPath, connection.isPresent());
        return connection;
    }

    private static UUID selectConnectionId(boolean acmeConfigured, String requestPath) {
        if (!acmeConfigured || requestPath == null) {
            return null;
        }
        String[] segments = requestPath.split("/");
        if (segments.length <= CONNECTION_SEGMENT_INDEX) {
            return null;
        }
        try {
            return UUID.fromString(segments[CONNECTION_SEGMENT_INDEX]);
        } catch (IllegalArgumentException e) {
            // rule-10-no-op -- reason: a malformed id is an unauthenticated request, which the chain answers 401
            return null;
        }
    }

    private Optional<AppleMdmConnection> findConnection(UUID connectionId) {
        if (connectionId == null) {
            return Optional.empty();
        }
        return appleConnectionQueryService.findMdmConnection(connectionId);
    }

    /**
     * Purpose:
     * Refuses with 400 a device message that failed one of the reading checks.
     *
     * Bigger picture:
     * The reason names the check, never a part of the body, because a body can carry push tokens and
     * the bootstrap token of the Mac.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param readable whether the check passed
     * @param reason   the check, from {@link AppleMdmRequestValidatorLogConstant}
     * @throws BadRequestException APL_API_017 when the check failed
     */
    public void ensureMessageReadable(boolean readable, String reason) {
        if (!readable) {
            loggingService.info(LOG_PREFIX, LogLayer.VALIDATOR, AppleMdmRequestValidatorLogConstant.MESSAGE_REFUSED,
                    reason);
            throw new BadRequestException(ExceptionDomainAppleError.API_APPLE_MDM_MESSAGE_UNREADABLE);
        }
    }

    /**
     * Purpose:
     * Refuses with 400 a check-in message that lacks a key its type needs.
     *
     * Bigger picture:
     * Authenticate names the Mac by the serial number and UDID it attested; TokenUpdate carries the push
     * token and magic that reach it. Both name the push topic. CheckOut and UserAuthenticate need no key,
     * so a message never fails half way through a transition for want of one.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-21
     * @updated 2026-12-21
     * @param messageType  the type of the message
     * @param topic        the push topic, or null when absent
     * @param serialNumber the serial number, or null when absent
     * @param udid         the UDID, or null when absent
     * @param pushToken    the push token as hex, or null when absent
     * @param pushMagic    the push magic, or null when absent
     * @throws BadRequestException APL_API_017 when a key the type needs is absent
     */
    public void ensureCheckInComplete(DeviceCheckInMessageType messageType, String topic, String serialNumber,
            String udid, String pushToken, String pushMagic) {
        if (messageType == DeviceCheckInMessageType.AUTHENTICATE) {
            ensureMessageReadable(topic != null && serialNumber != null && udid != null,
                    AppleMdmRequestValidatorLogConstant.REASON_MISSING_KEY);
        }
        if (messageType == DeviceCheckInMessageType.TOKEN_UPDATE) {
            ensureMessageReadable(topic != null && pushToken != null && pushMagic != null,
                    AppleMdmRequestValidatorLogConstant.REASON_MISSING_KEY);
        }
    }

    /**
     * Purpose:
     * Fails with 500 when a command's stored payload is no readable Command dictionary.
     *
     * Bigger picture:
     * The payload is written by Ulak at queueing, so an unreadable one is a fault of Ulak, not of the Mac.
     * The log line names the command, never the payload, which can carry a secret.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param readable    whether the payload was read as a dictionary
     * @param commandUuid the command's CommandUUID
     * @param requestType the kind of command
     * @throws InternalServerErrorException when the payload is unreadable
     */
    public void ensureStoredCommandReadable(boolean readable, UUID commandUuid, DeviceCommandRequestType requestType) {
        if (!readable) {
            loggingService.error(LOG_PREFIX, LogLayer.VALIDATOR,
                    AppleMdmRequestValidatorLogConstant.STORED_COMMAND_UNREADABLE, commandUuid, requestType);
            throw new InternalServerErrorException(ExceptionInternalError.UNEXPECTED);
        }
    }
}
