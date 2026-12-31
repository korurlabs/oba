package com.korur.oba.connect.google.validator;

// 1. Framework-level
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.ArrayList;
import java.util.List;

// 4. Internal
import com.korur.oba.connect.google.constant.GoogleConstant;
import com.korur.oba.connect.google.dto.api.GoogleApiTokenResponse;
import com.korur.oba.connect.google.exception.ExceptionDomainGoogleError;
import com.korur.oba.connect.google.properties.GoogleConnectionProperties;
import com.korur.oba.connect.oidc.service.OidcAssertionService;
import com.korur.oba.dojo.exception.internal.infrastructure.BadGatewayException;
import com.korur.oba.dojo.exception.internal.infrastructure.ServiceUnavailableException;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;

import static com.korur.oba.connect.google.constant.validator.GoogleConnectionValidatorLogConstant.*;

/**
 * Purpose:
 * Checks the settings of the deployment's one Google connection: at startup to warn the operator, and before a
 * use to refuse it. Also checks the tokens Google answers with.
 *
 * Bigger picture:
 * A log line names the settings an operator must correct, never a value, because each value identifies the
 * Google project or the Analytics property. A token is never logged either.
 *
 * @docType STANDARD
 * @author oba-agent-1
 * @since 2026-12-30
 * @updated 2026-12-31
 */
@Component
@RequiredArgsConstructor
public class GoogleConnectionValidator {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(GoogleConnectionValidator.class);

    private final GoogleConnectionProperties properties;
    private final OidcAssertionService oidcAssertionService;
    private final LoggingService loggingService;

    /**
     * Purpose:
     * Tells the operator which settings are missing when only a part is set, and whether the Analytics property id
     * is malformed. It never throws, so a mistake in this optional connection does not keep the server from starting.
     *
     * @docType STANDARD
     * @author oba-agent-1
     * @since 2026-12-30
     * @updated 2026-12-31
     */
    public void logIncompleteConfiguration() {
        loggingService.observe(LOG_PREFIX, LogLayer.VALIDATOR, CHECKING_SETTINGS);
        // A server without the connection is a choice, not a mistake, also when it has no issuer.
        if (isConnectionOff()) {
            loggingService.observe(LOG_PREFIX, LogLayer.VALIDATOR, CONNECTION_OFF);
            return;
        }
        // A wrong property id stops only the report, so it has its own line and the sign-in is still checked below.
        if (isPropertyIdMalformed()) {
            loggingService.error(LOG_PREFIX, LogLayer.VALIDATOR, REPORT_NOT_CONFIGURED,
                    GoogleConstant.ANALYTICS_PROPERTY_ID_KEY);
        }
        // Somebody started to set the connection up, so whatever is still missing is reported.
        List<String> missingKeys = findMissingKeys();
        if (!missingKeys.isEmpty()) {
            loggingService.error(LOG_PREFIX, LogLayer.VALIDATOR, NOT_CONFIGURED, missingKeys);
            return;
        }
        loggingService.observe(LOG_PREFIX, LogLayer.VALIDATOR, SETTINGS_CHECKED);
    }

    /**
     * Purpose:
     * Ensures the sign-in is completely set up, so nothing is sent to Google with half a configuration. The Analytics
     * property id does not count, because the sign-in works without it.
     *
     * @docType STANDARD
     * @author oba-agent-1
     * @since 2026-12-30
     * @updated 2026-12-31
     * @throws ServiceUnavailableException GGL_UPS_001 when a sign-in setting is missing or invalid, or none is set
     */
    public void ensureConfigured() {
        loggingService.observe(LOG_PREFIX, LogLayer.VALIDATOR, CHECKING_SETTINGS);
        // The log names what an operator must set; the client only learns that the connection is not configured.
        List<String> missingKeys = findMissingKeys();
        if (!missingKeys.isEmpty()) {
            loggingService.error(LOG_PREFIX, LogLayer.VALIDATOR, NOT_CONFIGURED, missingKeys);
            throw new ServiceUnavailableException(ExceptionDomainGoogleError.UPS_GOOGLE_NOT_CONFIGURED);
        }
        loggingService.observe(LOG_PREFIX, LogLayer.VALIDATOR, SETTINGS_CHECKED);
    }

    /**
     * Purpose:
     * Ensures the Analytics property id can be used, so no report is asked for without a valid property. It checks
     * nothing else: the sign-in has its own check, {@link #ensureConfigured()}.
     *
     * @docType STANDARD
     * @author oba-agent-1
     * @since 2026-12-31
     * @updated 2026-12-31
     * @throws ServiceUnavailableException GGL_UPS_001 when the property id is missing or malformed
     */
    public void ensureReportConfigured() {
        loggingService.observe(LOG_PREFIX, LogLayer.VALIDATOR, CHECKING_REPORT_SETTING);
        // The log names what an operator must set; the client only learns that the connection is not configured.
        if (!StringUtils.hasText(properties.analyticsPropertyId()) || isPropertyIdMalformed()) {
            loggingService.error(LOG_PREFIX, LogLayer.VALIDATOR, REPORT_NOT_CONFIGURED,
                    GoogleConstant.ANALYTICS_PROPERTY_ID_KEY);
            throw new ServiceUnavailableException(ExceptionDomainGoogleError.UPS_GOOGLE_NOT_CONFIGURED);
        }
        loggingService.observe(LOG_PREFIX, LogLayer.VALIDATOR, REPORT_SETTING_CHECKED);
    }

    /**
     * Purpose:
     * Ensures Google's answer to a sign-in call carries a token that can be sent on in a header.
     *
     * @docType STANDARD
     * @author oba-agent-1
     * @since 2026-12-31
     * @updated 2026-12-31
     * @param answer the token answer, null when the body was JSON null
     * @param step the name of the call, so the log tells an operator which one failed
     * @throws BadGatewayException GGL_UPS_005 when the token is missing or holds anything but visible ASCII
     */
    public void ensureUsableToken(GoogleApiTokenResponse answer, String step) {
        loggingService.observe(LOG_PREFIX, LogLayer.VALIDATOR, CHECKING_TOKEN, step);
        // The HTTP client would quote a token it cannot send in its exception, so such a token stops here.
        if (answer == null || answer.accessToken() == null
                || !GoogleConstant.TOKEN_PATTERN.matcher(answer.accessToken()).matches()) {
            loggingService.error(LOG_PREFIX, LogLayer.VALIDATOR, TOKEN_UNUSABLE, step);
            throw new BadGatewayException(ExceptionDomainGoogleError.UPS_GOOGLE_ANSWER_UNREADABLE);
        }
        loggingService.observe(LOG_PREFIX, LogLayer.VALIDATOR, TOKEN_CHECKED, step);
    }

    /** Whether no setting of the connection is set. The issuer does not count: other connections use it too. */
    private boolean isConnectionOff() {
        return !StringUtils.hasText(properties.providerAudience()) && !StringUtils.hasText(properties.serviceAccount())
                && !StringUtils.hasText(properties.analyticsPropertyId());
    }

    /** Whether the Analytics property id is set, but is not a number of 1 to 20 digits. A blank one only leaves the report off. */
    private boolean isPropertyIdMalformed() {
        loggingService.observe(LOG_PREFIX, LogLayer.VALIDATOR, CHECKING_PROPERTY_ID);
        boolean malformed = StringUtils.hasText(properties.analyticsPropertyId())
                && !GoogleConstant.ANALYTICS_PROPERTY_ID_PATTERN.matcher(properties.analyticsPropertyId()).matches();
        loggingService.observe(LOG_PREFIX, LogLayer.VALIDATOR, PROPERTY_ID_CHECKED, malformed);
        return malformed;
    }

    /** The names of the sign-in settings an operator must still set or correct, empty when the sign-in can be used. */
    private List<String> findMissingKeys() {
        List<String> missingKeys = new ArrayList<>();
        // Google exchanges a sign-in only for the full name of a provider; any other text counts as missing.
        if (!StringUtils.hasText(properties.providerAudience())
                || !GoogleConstant.PROVIDER_AUDIENCE_PATTERN.matcher(properties.providerAudience()).matches()) {
            missingKeys.add(GoogleConstant.PROVIDER_AUDIENCE_KEY);
        }
        // The address becomes part of a URL, so text that could change that URL counts as missing.
        if (!StringUtils.hasText(properties.serviceAccount())
                || !GoogleConstant.SERVICE_ACCOUNT_PATTERN.matcher(properties.serviceAccount()).matches()) {
            missingKeys.add(GoogleConstant.SERVICE_ACCOUNT_KEY);
        }
        // Without its own issuer the server cannot prove to Google who it is.
        if (!oidcAssertionService.isConfigured()) {
            missingKeys.add(GoogleConstant.ISSUER_URL_KEY);
        }
        return missingKeys;
    }
}
