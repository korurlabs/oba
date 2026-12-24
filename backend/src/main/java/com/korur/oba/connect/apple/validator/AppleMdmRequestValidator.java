package com.korur.oba.connect.apple.validator;

// 1. Framework-level
import org.springframework.stereotype.Component;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.Optional;
import java.util.UUID;
import java.util.regex.Pattern;

// 4. Internal
import com.korur.oba.connect.apple.constant.validator.AppleMdmRequestValidatorLogConstant;
import com.korur.oba.connect.apple.dto.AppleDeviceConnection;
import com.korur.oba.connect.apple.exception.ExceptionDomainAppleError;
import com.korur.oba.connect.apple.properties.ApplePlatformSettings;
import com.korur.oba.connect.apple.service.AppleConnectionQueryService;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.exception.internal.business.BadRequestException;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.device.constant.DeviceDeclarationConstant;
import com.korur.oba.shrine.device.enums.DeviceCheckInMessageType;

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
 * @updated 2026-12-22
 */
@Component
@RequiredArgsConstructor
public class AppleMdmRequestValidator {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(AppleMdmRequestValidator.class);
    // A declaration is asked for by one of the four classes and a non-empty identifier.
    private static final Pattern DECLARATION_ENDPOINT =
            Pattern.compile("^declaration/(activation|asset|configuration|management)/.+$");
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
     * @updated 2026-12-22
     * @param requestPath the request URI, without query
     * @return the connection, empty when the device paths are off or the id is malformed or unknown
     */
    public Optional<AppleDeviceConnection> resolveConnection(String requestPath) {
        // Record what was asked.
        loggingService.observe(LOG_PREFIX, LogLayer.VALIDATOR, AppleMdmRequestValidatorLogConstant.CONNECTION_RESOLVING,
                requestPath);
        // Without the public origin the device paths refuse every request; else read the id in the path.
        UUID connectionId = selectConnectionId(applePlatformSettings.isAcmeConfigured(), requestPath);
        // Look the connection up only for a well-formed id.
        Optional<AppleDeviceConnection> connection = findConnection(connectionId);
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

    private Optional<AppleDeviceConnection> findConnection(UUID connectionId) {
        if (connectionId == null) {
            return Optional.empty();
        }
        return appleConnectionQueryService.findDeviceConnection(connectionId);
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
     * Ensures a DeclarativeManagement check-in asks for an endpoint Ulak answers: tokens,
     * declaration-items, declaration/{class}/{identifier} for one of the four declaration classes, or
     * status with the report attached.
     *
     * Bigger picture:
     * Any other endpoint, or a status request without its report, is refused as an unreadable message before
     * the device domain runs, so the domain never guesses what was asked. Other message types pass unchecked.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-21
     * @updated 2026-12-22
     * @param messageType  the type of the check-in
     * @param endpoint     the Endpoint value of the message, null when absent
     * @param statusReport the status report of the message, null when absent
     * @throws BadRequestException APL_API_017 when the endpoint is missing or not answered
     */
    public void ensureDeclarativeEndpointSupported(DeviceCheckInMessageType messageType, String endpoint,
            String statusReport) {
        if (messageType == DeviceCheckInMessageType.DECLARATIVE_MANAGEMENT) {
            boolean listEndpoint = DeviceDeclarationConstant.ENDPOINT_TOKENS.equals(endpoint)
                    || DeviceDeclarationConstant.ENDPOINT_DECLARATION_ITEMS.equals(endpoint);
            boolean declarationEndpoint = endpoint != null && DECLARATION_ENDPOINT.matcher(endpoint).matches();
            boolean statusWithReport = DeviceDeclarationConstant.ENDPOINT_STATUS.equals(endpoint)
                    && statusReport != null;
            ensureMessageReadable(listEndpoint || declarationEndpoint || statusWithReport,
                    AppleMdmRequestValidatorLogConstant.REASON_UNSUPPORTED_ENDPOINT);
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
}
