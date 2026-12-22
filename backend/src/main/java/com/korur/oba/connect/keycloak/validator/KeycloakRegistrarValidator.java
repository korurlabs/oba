package com.korur.oba.connect.keycloak.validator;

// 1. Framework-level
import org.springframework.stereotype.Component;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.connect.keycloak.constant.KeycloakConstant;
import com.korur.oba.connect.keycloak.exception.ExceptionDomainKeycloakError;
import com.korur.oba.connect.keycloak.properties.KeycloakRegistrarProperties;
import com.korur.oba.dojo.exception.internal.infrastructure.ServiceUnavailableException;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;

import static com.korur.oba.connect.keycloak.constant.validator.KeycloakRegistrarValidatorLogConstant.*;

/**
 * Purpose:
 * Checks the settings of the service account before a registration token is requested.
 *
 * Bigger picture:
 * Logs name settings only, never a value, the client secret, an organization or a Mac.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-24
 * @updated 2026-12-24
 */
@Component
@RequiredArgsConstructor
public class KeycloakRegistrarValidator {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(KeycloakRegistrarValidator.class);

    private final KeycloakRegistrarProperties properties;
    private final LoggingService loggingService;

    /**
     * Purpose:
     * Ensures every setting of the service account is present, so nothing is sent with half a configuration.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-24
     * @updated 2026-12-24
     * @throws ServiceUnavailableException KCK_UPS_001 when a setting is missing or invalid
     */
    public void ensureConfigured() {
        loggingService.observe(LOG_PREFIX, LogLayer.VALIDATOR, CHECKING_SETTINGS);
        List<String> missingKeys = properties.findMissingKeys();
        // The log names what an operator must set, never a value.
        if (!missingKeys.isEmpty()) {
            loggingService.error(LOG_PREFIX, LogLayer.VALIDATOR, NOT_CONFIGURED, missingKeys);
            throw new ServiceUnavailableException(ExceptionDomainKeycloakError.UPS_KEYCLOAK_REGISTRAR_NOT_CONFIGURED);
        }
        loggingService.observe(LOG_PREFIX, LogLayer.VALIDATOR, SETTINGS_CHECKED);
    }

    /**
     * Purpose:
     * Ensures the service account may register the Macs of the organization at the issuer, because a token makes
     * a Mac trusted in the realm.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-24
     * @updated 2026-12-24
     * @param organizationId the organization that manages the Mac
     * @param issuer         the issuer the organization signs in at
     * @throws ServiceUnavailableException KCK_UPS_002 when the organization or the issuer is not the operator's
     */
    public void ensureServed(UUID organizationId, String issuer) {
        loggingService.observe(LOG_PREFIX, LogLayer.VALIDATOR, CHECKING_SERVED);
        // An organization or a realm the operator did not name gets no token.
        if (!properties.serves(organizationId, issuer)) {
            loggingService.error(LOG_PREFIX, LogLayer.VALIDATOR, NOT_SERVED, KeycloakConstant.ORGANIZATION_IDS_KEY,
                    KeycloakConstant.ISSUER_KEY);
            throw new ServiceUnavailableException(ExceptionDomainKeycloakError.UPS_KEYCLOAK_REALM_NOT_SERVED);
        }
        loggingService.observe(LOG_PREFIX, LogLayer.VALIDATOR, SERVED_CHECKED);
    }
}
