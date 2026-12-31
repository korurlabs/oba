package com.korur.oba.connect.google.client;

// 1. Framework-level
import org.springframework.http.MediaType;
import org.springframework.web.client.RestClient;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 4. Internal
import com.korur.oba.connect.google.constant.GoogleConstant;
import com.korur.oba.connect.google.dto.api.GoogleApiServiceAccountTokenRequest;
import com.korur.oba.connect.google.dto.api.GoogleApiTokenExchangeRequest;
import com.korur.oba.connect.google.dto.api.GoogleApiTokenResponse;
import com.korur.oba.connect.google.exception.ExceptionDomainGoogleError;
import com.korur.oba.connect.google.properties.GoogleConnectionProperties;
import com.korur.oba.connect.google.validator.GoogleConnectionValidator;
import com.korur.oba.connect.oidc.service.OidcAssertionService;
import com.korur.oba.dojo.exception.internal.infrastructure.BadGatewayException;
import com.korur.oba.dojo.exception.internal.infrastructure.ServiceUnavailableException;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;

import static com.korur.oba.connect.google.constant.client.GoogleAccessTokenProviderLogConstant.*;

/**
 * Purpose:
 * Signs in to Google as the deployment's service account without a stored key: Google exchanges an assertion of
 * this server for a federated token, and issues the service account token for that one.
 *
 * Bigger picture:
 * The federated token could do more than read Analytics, so no caller gets it: it only passes through
 * {@link GoogleRequestSender}, which neither keeps nor logs it.
 *
 * @docType STANDARD
 * @author oba-agent-1
 * @since 2026-12-31
 * @updated 2026-12-31
 */
@RequiredArgsConstructor
public class GoogleAccessTokenProvider {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(GoogleAccessTokenProvider.class);

    private final RestClient restClient;
    private final GoogleRequestSender requestSender;
    private final GoogleConnectionProperties properties;
    private final GoogleConnectionValidator validator;
    private final OidcAssertionService oidcAssertionService;
    private final LoggingService loggingService;

    /**
     * Purpose:
     * Gets a new access token of the service account that can only read Analytics.
     *
     * Bigger picture:
     * It checks no organization, so only background code of the deployment may call it, never the request thread
     * of an organization's endpoint. Never call it inside a database transaction either: it can hold the thread
     * for about 84 seconds when Google does not answer. Every call signs in again; no token is kept.
     *
     * @docType STANDARD
     * @author oba-agent-1
     * @since 2026-12-31
     * @updated 2026-12-31
     * @return the access token, a secret that must not be logged
     * @throws ServiceUnavailableException GGL_UPS_001 when a setting is missing or invalid
     * @throws BadGatewayException GGL_UPS_002 when Google refuses the exchange, GGL_UPS_003 when it refuses the
     *                             service account token, GGL_UPS_004 when it cannot be reached or the wait for
     *                             another attempt is interrupted, GGL_UPS_005 when its answer cannot be used
     */
    public String getAccessToken() {
        loggingService.observe(LOG_PREFIX, LogLayer.CLIENT, SIGNING_IN);
        // Without complete settings nothing is signed or sent.
        validator.ensureConfigured();
        // Prove to Google who this server is; the assertion outlives every attempt of the exchange.
        String assertion = oidcAssertionService.issue(GoogleConstant.ASSERTION_SUBJECT, properties.providerAudience());
        loggingService.info(LOG_PREFIX, LogLayer.CLIENT, ASSERTION_SIGNED);
        // Exchange the assertion for a federated token.
        RestClient.RequestBodySpec exchangeRequest = buildExchangeRequest(assertion);
        GoogleApiTokenResponse federatedToken = requestSender.send(exchangeRequest,
                GoogleConstant.STEP_TOKEN_EXCHANGE, ExceptionDomainGoogleError.UPS_GOOGLE_EXCHANGE_REFUSED,
                GoogleApiTokenResponse.class);
        validator.ensureUsableToken(federatedToken, GoogleConstant.STEP_TOKEN_EXCHANGE);
        // Ask for the token of the service account with the federated token.
        RestClient.RequestBodySpec accountRequest = buildServiceAccountRequest(federatedToken.accessToken());
        GoogleApiTokenResponse accountToken = requestSender.send(accountRequest,
                GoogleConstant.STEP_SERVICE_ACCOUNT_TOKEN,
                ExceptionDomainGoogleError.UPS_GOOGLE_SERVICE_ACCOUNT_REFUSED, GoogleApiTokenResponse.class);
        validator.ensureUsableToken(accountToken, GoogleConstant.STEP_SERVICE_ACCOUNT_TOKEN);
        loggingService.observe(LOG_PREFIX, LogLayer.CLIENT, SIGNED_IN);
        return accountToken.accessToken();
    }

    /** The exchange of the assertion. It has no Authorization header: the assertion in the body is the proof. */
    private RestClient.RequestBodySpec buildExchangeRequest(String assertion) {
        loggingService.observe(LOG_PREFIX, LogLayer.CLIENT, BUILDING_REQUEST, GoogleConstant.STEP_TOKEN_EXCHANGE);
        GoogleApiTokenExchangeRequest body = new GoogleApiTokenExchangeRequest(
                GoogleConstant.GRANT_TYPE_TOKEN_EXCHANGE, GoogleConstant.TOKEN_TYPE_ACCESS_TOKEN,
                GoogleConstant.TOKEN_TYPE_JWT, assertion, properties.providerAudience(),
                GoogleConstant.FEDERATED_TOKEN_SCOPE);
        RestClient.RequestBodySpec request = restClient.post()
                .uri(GoogleConstant.TOKEN_EXCHANGE_URL)
                .contentType(MediaType.APPLICATION_JSON)
                .accept(MediaType.APPLICATION_JSON)
                .body(body);
        loggingService.observe(LOG_PREFIX, LogLayer.CLIENT, REQUEST_BUILT, GoogleConstant.STEP_TOKEN_EXCHANGE);
        return request;
    }

    /** The request for the service account's token, limited to reading Analytics. */
    private RestClient.RequestBodySpec buildServiceAccountRequest(String federatedToken) {
        loggingService.observe(LOG_PREFIX, LogLayer.CLIENT, BUILDING_REQUEST,
                GoogleConstant.STEP_SERVICE_ACCOUNT_TOKEN);
        RestClient.RequestBodySpec request = restClient.post()
                .uri(GoogleConstant.SERVICE_ACCOUNT_TOKEN_URL, properties.serviceAccount())
                .headers(headers -> headers.setBearerAuth(federatedToken))
                .contentType(MediaType.APPLICATION_JSON)
                .accept(MediaType.APPLICATION_JSON)
                .body(new GoogleApiServiceAccountTokenRequest(GoogleConstant.SERVICE_ACCOUNT_TOKEN_SCOPES));
        loggingService.observe(LOG_PREFIX, LogLayer.CLIENT, REQUEST_BUILT, GoogleConstant.STEP_SERVICE_ACCOUNT_TOKEN);
        return request;
    }
}
