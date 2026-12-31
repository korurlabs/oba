package com.korur.oba.connect.google.client;

// 1. Framework-level
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

// 2. Third-party
import lombok.RequiredArgsConstructor;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.ObjectMapper;

// 3. Java SDK
import java.time.Duration;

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
 * The federated token could do more than read Analytics, so it never leaves this class. An exception of the HTTP
 * client can quote the address of the service account and one of the parser the answer, so only their class names
 * are logged and no exception thrown here carries a cause.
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
    private final ObjectMapper objectMapper;
    private final GoogleConnectionProperties properties;
    private final GoogleConnectionValidator validator;
    private final OidcAssertionService oidcAssertionService;
    private final GooglePause pause;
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
        byte[] exchangeAnswer = sendRequest(exchangeRequest, GoogleConstant.STEP_TOKEN_EXCHANGE,
                ExceptionDomainGoogleError.UPS_GOOGLE_EXCHANGE_REFUSED);
        GoogleApiTokenResponse federatedToken = readAnswer(exchangeAnswer, GoogleConstant.STEP_TOKEN_EXCHANGE);
        validator.ensureUsableToken(federatedToken, GoogleConstant.STEP_TOKEN_EXCHANGE);
        // Ask for the token of the service account with the federated token.
        RestClient.RequestBodySpec accountRequest = buildServiceAccountRequest(federatedToken.accessToken());
        byte[] accountAnswer = sendRequest(accountRequest, GoogleConstant.STEP_SERVICE_ACCOUNT_TOKEN,
                ExceptionDomainGoogleError.UPS_GOOGLE_SERVICE_ACCOUNT_REFUSED);
        GoogleApiTokenResponse accountToken = readAnswer(accountAnswer, GoogleConstant.STEP_SERVICE_ACCOUNT_TOKEN);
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

    /** Sends a request until Google answers it for good, and returns the body of a success, cut above the limit. */
    private byte[] sendRequest(RestClient.RequestBodySpec request, String step, ExceptionDomainGoogleError refusal) {
        loggingService.observe(LOG_PREFIX, LogLayer.CLIENT, SENDING_REQUEST, step);
        Duration wait = GoogleConstant.FIRST_BACKOFF;
        String failure = null;
        // Each pass is one attempt; only a failure that can pass leads to another one.
        for (int attempt = 1; attempt <= GoogleConstant.MAX_ATTEMPTS; attempt++) {
            try {
                ResponseEntity<byte[]> answer = request.exchange((sentRequest, response) -> {
                    // The body of any other answer is not needed and could repeat what was sent, so it is not read.
                    if (!response.getStatusCode().is2xxSuccessful()) {
                        return ResponseEntity.status(response.getStatusCode()).build();
                    }
                    // One byte more than the limit tells an oversized answer from one at the limit.
                    return ResponseEntity.status(response.getStatusCode())
                            .body(response.getBody().readNBytes(GoogleConstant.MAX_ANSWER_BYTES + 1));
                });
                HttpStatusCode status = answer.getStatusCode();
                if (status.is2xxSuccessful()) {
                    loggingService.observe(LOG_PREFIX, LogLayer.CLIENT, REQUEST_ANSWERED, step);
                    return answer.getBody();
                }
                // A redirect is not followed, so no assertion or token reaches another host.
                if (!status.is4xxClientError() && !status.is5xxServerError()) {
                    loggingService.error(LOG_PREFIX, LogLayer.CLIENT, STATUS_UNUSABLE, step, status.value());
                    throw new BadGatewayException(ExceptionDomainGoogleError.UPS_GOOGLE_ANSWER_UNREADABLE);
                }
                // A refusal stays one until an operator corrects the setup; too many requests passes by itself.
                if (status.is4xxClientError() && status.value() != HttpStatus.TOO_MANY_REQUESTS.value()) {
                    loggingService.error(LOG_PREFIX, LogLayer.CLIENT, REFUSED, step, status.value());
                    throw new BadGatewayException(refusal);
                }
                failure = String.valueOf(status.value());
            } catch (RestClientException exception) {
                // A timeout or a lost connection, also while the answer is read; the message can hold the address.
                failure = exception.getClass().getSimpleName();
            }
            loggingService.warn(LOG_PREFIX, LogLayer.CLIENT, ATTEMPT_FAILED, step, attempt, failure);
            // Give Google time before the next attempt, twice as long each time; after the last one none follows.
            if (attempt < GoogleConstant.MAX_ATTEMPTS) {
                try {
                    pause.pause(wait);
                } catch (InterruptedException exception) {
                    // Keep the interrupt for the code that asked for it, and send nothing more.
                    Thread.currentThread().interrupt();
                    loggingService.error(LOG_PREFIX, LogLayer.CLIENT, WAIT_INTERRUPTED, exception, step);
                    throw new BadGatewayException(ExceptionDomainGoogleError.UPS_GOOGLE_UNAVAILABLE);
                }
                wait = wait.multipliedBy(2);
            }
        }
        loggingService.error(LOG_PREFIX, LogLayer.CLIENT, UNREACHABLE, step, GoogleConstant.MAX_ATTEMPTS, failure);
        throw new BadGatewayException(ExceptionDomainGoogleError.UPS_GOOGLE_UNAVAILABLE);
    }

    /** Reads the token out of an answer; null when the answer is JSON null. */
    private GoogleApiTokenResponse readAnswer(byte[] answer, String step) {
        loggingService.observe(LOG_PREFIX, LogLayer.CLIENT, READING_ANSWER, step);
        // A larger answer is not Google's, so it is not parsed.
        if (answer.length > GoogleConstant.MAX_ANSWER_BYTES) {
            loggingService.error(LOG_PREFIX, LogLayer.CLIENT, ANSWER_TOO_LARGE, step, GoogleConstant.MAX_ANSWER_BYTES);
            throw new BadGatewayException(ExceptionDomainGoogleError.UPS_GOOGLE_ANSWER_UNREADABLE);
        }
        GoogleApiTokenResponse tokenAnswer;
        try {
            tokenAnswer = objectMapper.readValue(answer, GoogleApiTokenResponse.class);
        } catch (JacksonException exception) {
            // The parser's message can quote the answer, so only its class is logged.
            loggingService.error(LOG_PREFIX, LogLayer.CLIENT, ANSWER_UNREADABLE, step,
                    exception.getClass().getSimpleName());
            throw new BadGatewayException(ExceptionDomainGoogleError.UPS_GOOGLE_ANSWER_UNREADABLE);
        }
        loggingService.observe(LOG_PREFIX, LogLayer.CLIENT, ANSWER_READ, step);
        return tokenAnswer;
    }
}
