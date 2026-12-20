package com.korur.oba.connect.apple.validator;

// 1. Framework-level
import org.springframework.stereotype.Component;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.UUID;

// 4. Internal
import com.korur.oba.connect.apple.constant.validator.AppleConnectionValidatorLogConstant;
import com.korur.oba.connect.apple.entity.AppleConnection;
import com.korur.oba.connect.apple.exception.ExceptionDomainAppleError;
import com.korur.oba.connect.apple.repository.AppleConnectionRepository;
import com.korur.oba.dojo.exception.internal.business.NotFoundException;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;

/**
 * Purpose:
 * Checks the rules of an organization's Apple connection that a request annotation cannot express: the
 * connection belongs to the organization of the request.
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
}
