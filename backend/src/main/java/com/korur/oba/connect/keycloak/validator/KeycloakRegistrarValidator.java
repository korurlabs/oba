package com.korur.oba.connect.keycloak.validator;

// 1. Framework-level
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.time.Clock;
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.connect.keycloak.constant.KeycloakConstant;
import com.korur.oba.connect.keycloak.dto.api.KeycloakApiRegistrationTokenResponse;
import com.korur.oba.connect.keycloak.dto.api.KeycloakApiTokenResponse;
import com.korur.oba.connect.keycloak.exception.ExceptionDomainKeycloakError;
import com.korur.oba.connect.keycloak.properties.KeycloakRegistrarProperties;
import com.korur.oba.dojo.exception.internal.infrastructure.BadGatewayException;
import com.korur.oba.dojo.exception.internal.infrastructure.ServiceUnavailableException;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;

import static com.korur.oba.connect.keycloak.constant.validator.KeycloakRegistrarValidatorLogConstant.*;

/**
 * Purpose:
 * Checks the settings of the service account before a registration token is requested, and each answer of the
 * login server before it is used.
 *
 * Bigger picture:
 * Logs name settings and paths only, never a token, the client secret, an organization or a Mac.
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
    private final Clock clock;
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

    /**
     * Purpose:
     * Ensures the sign-in answer of the service account carries an access token.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-24
     * @updated 2026-12-24
     * @param response the token answer, null when the body was JSON null
     * @throws BadGatewayException KCK_UPS_004 when the access token is missing
     */
    public void ensureAccessToken(KeycloakApiTokenResponse response) {
        loggingService.observe(LOG_PREFIX, LogLayer.VALIDATOR, CHECKING_ANSWER, KeycloakConstant.TOKEN_PATH);
        // Without an access token the registration token cannot be asked for.
        if (response == null || !StringUtils.hasText(response.accessToken())) {
            loggingService.error(LOG_PREFIX, LogLayer.VALIDATOR, ANSWER_INCOMPLETE, KeycloakConstant.TOKEN_PATH);
            throw new BadGatewayException(ExceptionDomainKeycloakError.UPS_KEYCLOAK_ANSWER_UNREADABLE);
        }
        loggingService.observe(LOG_PREFIX, LogLayer.VALIDATOR, ANSWER_CHECKED, KeycloakConstant.TOKEN_PATH);
    }

    /**
     * Purpose:
     * Ensures the registration token answer carries a token that has not expired yet.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-24
     * @updated 2026-12-24
     * @param response the registration token answer, null when the body was JSON null
     * @throws BadGatewayException KCK_UPS_004 when the token or a future expiry is missing
     */
    public void ensureRegistrationToken(KeycloakApiRegistrationTokenResponse response) {
        String path = KeycloakConstant.REGISTRATION_TOKENS_PATH;
        loggingService.observe(LOG_PREFIX, LogLayer.VALIDATOR, CHECKING_ANSWER, path);
        // A token without a future expiry would reach the Mac dead.
        if (response == null || !StringUtils.hasText(response.token()) || response.expiresAt() == null
                || !response.expiresAt().isAfter(clock.instant())) {
            loggingService.error(LOG_PREFIX, LogLayer.VALIDATOR, ANSWER_INCOMPLETE, path);
            throw new BadGatewayException(ExceptionDomainKeycloakError.UPS_KEYCLOAK_ANSWER_UNREADABLE);
        }
        loggingService.observe(LOG_PREFIX, LogLayer.VALIDATOR, ANSWER_CHECKED, path);
    }
}
