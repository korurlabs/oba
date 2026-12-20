package com.korur.oba.connect.apple.validator;

// 1. Framework-level
import org.springframework.stereotype.Component;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.connect.apple.constant.validator.AppleAcmeRequestValidatorLogConstant;
import com.korur.oba.connect.apple.dto.AppleDeviceConnection;
import com.korur.oba.connect.apple.dto.request.AppleAcmeNewAccountRequest;
import com.korur.oba.connect.apple.entity.AppleAcmeAccount;
import com.korur.oba.connect.apple.exception.ExceptionDomainAppleError;
import com.korur.oba.connect.apple.properties.ApplePlatformSettings;
import com.korur.oba.connect.apple.service.AppleConnectionQueryService;
import com.korur.oba.dojo.exception.internal.business.BadRequestException;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;

/**
 * Purpose:
 * Decides which Apple connection an ACME request is for, for the ACME security chains.
 *
 * Bigger picture:
 * Every ACME path carries the connection id as its third segment, and the connection's organization is
 * the only source of the Mac's organization: no header, body value or configuration names it. A
 * malformed or unknown id, or a platform without the public device origin, yields no connection, so the
 * chain answers 401 and the path never tells which connections exist.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-20
 * @updated 2026-12-20
 */
@Component
@RequiredArgsConstructor
public class AppleAcmeRequestValidator {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(AppleAcmeRequestValidator.class);
    // "/ulak/acme/{connectionId}/..." split on "/" puts the connection id at this index.
    private static final int CONNECTION_SEGMENT_INDEX = 3;

    private final ApplePlatformSettings applePlatformSettings;
    private final AppleConnectionQueryService appleConnectionQueryService;
    private final LoggingService loggingService;

    /**
     * Purpose:
     * Resolves the connection of an ACME request path.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param requestPath the request URI, without query
     * @return the connection, empty when the device paths are off or the id is malformed or unknown
     */
    public Optional<AppleDeviceConnection> resolveConnection(String requestPath) {
        // Record what was asked.
        loggingService.observe(LOG_PREFIX, LogLayer.VALIDATOR,
                AppleAcmeRequestValidatorLogConstant.CONNECTION_RESOLVING, requestPath);
        // Without the public origin the device paths refuse every request; else read the id in the path.
        Optional<UUID> connectionId = selectConnectionId(applePlatformSettings.isAcmeConfigured(), requestPath);
        // Look the connection up only for a well-formed id.
        Optional<AppleDeviceConnection> connection = findConnection(connectionId);
        // Record whether it resolved.
        loggingService.observe(LOG_PREFIX, LogLayer.VALIDATOR,
                AppleAcmeRequestValidatorLogConstant.CONNECTION_RESOLVED, requestPath, connection.isPresent());
        return connection;
    }

    /**
     * Purpose:
     * Ensures a new-account request may create an account when its key has none.
     *
     * Bigger picture:
     * With onlyReturnExisting a Mac asks for its account without creating one (RFC 8555 section 7.3.1),
     * so a key without an account answers 400 and nothing is stored.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param connectionId the connection of the request
     * @param request      the new-account payload
     * @param existing     the account of the key, if any
     * @throws BadRequestException API_APPLE_ACME_ACCOUNT_MISSING when none exists and none may be created
     */
    public void ensureAccountMayBeCreated(UUID connectionId, AppleAcmeNewAccountRequest request,
                                          Optional<AppleAcmeAccount> existing) {
        if (existing.isEmpty() && Boolean.TRUE.equals(request.onlyReturnExisting())) {
            loggingService.info(LOG_PREFIX, LogLayer.VALIDATOR, AppleAcmeRequestValidatorLogConstant.ACCOUNT_MISSING,
                    connectionId);
            throw new BadRequestException(ExceptionDomainAppleError.API_APPLE_ACME_ACCOUNT_MISSING);
        }
    }

    private static Optional<UUID> selectConnectionId(boolean acmeConfigured, String requestPath) {
        if (!acmeConfigured || requestPath == null) {
            return Optional.empty();
        }
        String[] segments = requestPath.split("/");
        if (segments.length <= CONNECTION_SEGMENT_INDEX) {
            return Optional.empty();
        }
        try {
            return Optional.of(UUID.fromString(segments[CONNECTION_SEGMENT_INDEX]));
        } catch (IllegalArgumentException e) {
            // rule-10-no-op -- reason: a malformed id is an unauthenticated request, which the chain answers 401
            return Optional.empty();
        }
    }

    private Optional<AppleDeviceConnection> findConnection(Optional<UUID> connectionId) {
        if (connectionId.isEmpty()) {
            return Optional.empty();
        }
        return appleConnectionQueryService.findDeviceConnection(connectionId.get());
    }
}
