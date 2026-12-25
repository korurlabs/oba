package com.korur.oba.connect.keycloak.client;

// 1. Framework-level
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

// 2. Third-party
import lombok.RequiredArgsConstructor;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.ObjectMapper;

// 3. Java SDK
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.Set;
import java.util.UUID;

// 4. Internal
import com.korur.oba.connect.keycloak.constant.KeycloakConstant;
import com.korur.oba.connect.keycloak.dto.MacRegistrationToken;
import com.korur.oba.connect.keycloak.dto.api.KeycloakApiRegistrationTokenRequest;
import com.korur.oba.connect.keycloak.dto.api.KeycloakApiRegistrationTokenResponse;
import com.korur.oba.connect.keycloak.dto.api.KeycloakApiTokenResponse;
import com.korur.oba.connect.keycloak.exception.ExceptionDomainKeycloakError;
import com.korur.oba.connect.keycloak.properties.KeycloakRegistrarProperties;
import com.korur.oba.connect.keycloak.validator.KeycloakRegistrarValidator;
import com.korur.oba.dojo.exception.internal.infrastructure.BadGatewayException;
import com.korur.oba.dojo.exception.internal.infrastructure.ServiceUnavailableException;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;

import static com.korur.oba.connect.keycloak.constant.client.KeycloakRegistrarClientLogConstant.*;

/**
 * Purpose:
 * Asks the login server for the single-use token one Mac registers its keys with, as the service account of
 * {@link KeycloakRegistrarProperties}.
 *
 * Bigger picture:
 * Both calls go to the configured realm only, follow no redirect, time out and read at most
 * KeycloakConstant.MAX_ANSWER_BYTES. Each request is one attempt: a failure is thrown to the caller, which asks
 * again on a later run, because a retry here could hand out a second token for the same Mac. Every answer carries
 * a secret, so a failure is logged by path, status and exception type, never with the exception itself, whose
 * message can repeat the answer. Only a status of KeycloakConstant.MAC_REFUSAL_STATUSES on the registration token
 * request refuses the identity of one Mac, so it has its own error code and the caller can go on with the next
 * Mac. Every other refusal, such as a 401, a 403 for a missing realm role, a 404 for a realm without the extension
 * or a 429, refuses the service account for every Mac, so the caller stops. The token is returned, never stored or
 * logged here.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-22
 * @updated 2026-12-25
 */
@RequiredArgsConstructor
public class KeycloakRegistrarClient {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(KeycloakRegistrarClient.class);

    private final RestClient restClient;
    private final ObjectMapper objectMapper;
    private final KeycloakRegistrarProperties properties;
    private final KeycloakRegistrarValidator validator;
    private final LoggingService loggingService;

    /**
     * Purpose:
     * Tells whether the service account may register the Macs of an organization at an issuer.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-24
     * @param organizationId the organization that manages the Macs
     * @param issuer         the issuer the organization signs in at
     * @return true when every setting is present, the organization is allowed and the issuer is the account's realm
     */
    public boolean canRegister(UUID organizationId, String issuer) {
        loggingService.observe(LOG_PREFIX, LogLayer.CLIENT, CHECKING_REGISTRATION);
        // A Mac may only be sent for registration when the service account can and may register it.
        boolean registrationAllowed = isCompleteAndServes(organizationId, issuer);
        loggingService.observe(LOG_PREFIX, LogLayer.CLIENT, REGISTRATION_CHECKED, registrationAllowed);
        return registrationAllowed;
    }

    /**
     * Purpose:
     * Requests the registration token of one Mac.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-25
     * @param organizationId the organization that manages the Mac
     * @param issuer         the issuer the organization signs in at
     * @param serialNumber   the serial number of the Mac
     * @param hardwareUuid   the hardware UUID of the Mac
     * @return the token and when it expires
     * @throws ServiceUnavailableException KCK_UPS_001 when a setting of the service account is missing,
     *                                     KCK_UPS_002 when it may not register the organization's Macs at the issuer
     * @throws BadGatewayException         KCK_UPS_003 when the login server refuses the service account (any
     *                                     refusal of the sign-in, and a 401, 403, 404, 429 or any other status
     *                                     outside KeycloakConstant.MAC_REFUSAL_STATUSES on the token request),
     *                                     answers 5xx or cannot be reached, KCK_UPS_004 when its answer cannot be
     *                                     read, KCK_UPS_005 when it refuses the identity of this Mac with a status
     *                                     of KeycloakConstant.MAC_REFUSAL_STATUSES (400)
     */
    public MacRegistrationToken requestRegistrationToken(UUID organizationId, String issuer, String serialNumber,
                                                         String hardwareUuid) {
        loggingService.observe(LOG_PREFIX, LogLayer.CLIENT, REQUESTING_TOKEN);
        // Without every setting nothing is sent; the log names what an operator must set.
        validator.ensureConfigured();
        // The token makes a Mac trusted in the realm, so an organization that is not allowed gets none.
        validator.ensureServed(organizationId, issuer);
        // Sign in as the service account, whose realm role allows registration tokens.
        HttpHeaders accountHeaders = buildServiceAccountHeaders();
        MultiValueMap<String, String> credentialsForm = buildClientCredentialsForm();
        // A refused sign-in refuses the service account for every Mac, so any refusal is the unavailable server.
        byte[] signInAnswer = sendRequest(KeycloakConstant.TOKEN_PATH, accountHeaders, credentialsForm,
                KeycloakConstant.NO_MAC_REFUSAL_STATUSES);
        KeycloakApiTokenResponse signIn = readAnswer(signInAnswer, KeycloakConstant.TOKEN_PATH,
                KeycloakApiTokenResponse.class);
        validator.ensureAccessToken(signIn);
        // Ask for the token of this one Mac with the access token.
        HttpHeaders bearerHeaders = buildBearerHeaders(signIn.accessToken());
        KeycloakApiRegistrationTokenRequest macIdentity = new KeycloakApiRegistrationTokenRequest(serialNumber,
                hardwareUuid);
        // Only the extension's refusal of a Mac's identity lets the caller go on with the next Mac; a refused
        // access token or role refuses every Mac.
        byte[] tokenAnswer = sendRequest(KeycloakConstant.REGISTRATION_TOKENS_PATH, bearerHeaders, macIdentity,
                KeycloakConstant.MAC_REFUSAL_STATUSES);
        KeycloakApiRegistrationTokenResponse tokenResponse = readAnswer(tokenAnswer,
                KeycloakConstant.REGISTRATION_TOKENS_PATH, KeycloakApiRegistrationTokenResponse.class);
        validator.ensureRegistrationToken(tokenResponse);
        MacRegistrationToken registrationToken = new MacRegistrationToken(tokenResponse.token(),
                tokenResponse.expiresAt());
        loggingService.observe(LOG_PREFIX, LogLayer.CLIENT, TOKEN_RECEIVED, registrationToken.expiresAt());
        return registrationToken;
    }

    /** Every setting must be present, and the operator must have named the organization and its realm. */
    private boolean isCompleteAndServes(UUID organizationId, String issuer) {
        loggingService.observe(LOG_PREFIX, LogLayer.CLIENT, CHECKING_SETTINGS);
        boolean complete = properties.findMissingKeys().isEmpty();
        // Without every setting the service account cannot sign in, so no Mac could get a token.
        if (!complete) {
            loggingService.observe(LOG_PREFIX, LogLayer.CLIENT, SETTINGS_CHECKED, false);
            return false;
        }
        boolean serves = properties.serves(organizationId, issuer);
        loggingService.observe(LOG_PREFIX, LogLayer.CLIENT, SETTINGS_CHECKED, serves);
        return serves;
    }

    private HttpHeaders buildServiceAccountHeaders() {
        loggingService.observe(LOG_PREFIX, LogLayer.CLIENT, BUILDING_HEADERS, KeycloakConstant.TOKEN_PATH);
        HttpHeaders headers = new HttpHeaders();
        // OAuth 2.0 form-encodes the client id and secret before they enter the Basic header.
        String encodedId = URLEncoder.encode(properties.getClientId(), StandardCharsets.UTF_8);
        String encodedSecret = URLEncoder.encode(properties.getClientSecret(), StandardCharsets.UTF_8);
        headers.setBasicAuth(encodedId, encodedSecret);
        headers.setContentType(MediaType.APPLICATION_FORM_URLENCODED);
        loggingService.observe(LOG_PREFIX, LogLayer.CLIENT, HEADERS_BUILT, KeycloakConstant.TOKEN_PATH);
        return headers;
    }

    private MultiValueMap<String, String> buildClientCredentialsForm() {
        loggingService.observe(LOG_PREFIX, LogLayer.CLIENT, BUILDING_FORM);
        MultiValueMap<String, String> form = new LinkedMultiValueMap<>();
        // The client credentials grant of OAuth 2.0 needs no other field.
        form.add(KeycloakConstant.GRANT_TYPE_PARAMETER, KeycloakConstant.GRANT_TYPE_CLIENT_CREDENTIALS);
        loggingService.observe(LOG_PREFIX, LogLayer.CLIENT, FORM_BUILT);
        return form;
    }

    private HttpHeaders buildBearerHeaders(String accessToken) {
        String path = KeycloakConstant.REGISTRATION_TOKENS_PATH;
        loggingService.observe(LOG_PREFIX, LogLayer.CLIENT, BUILDING_HEADERS, path);
        HttpHeaders headers = new HttpHeaders();
        // The access token proves the realm role; the body is the Mac's identity as JSON.
        headers.setBearerAuth(accessToken);
        headers.setContentType(MediaType.APPLICATION_JSON);
        loggingService.observe(LOG_PREFIX, LogLayer.CLIENT, HEADERS_BUILT, path);
        return headers;
    }

    /**
     * Sends one request; a status of macRefusalStatuses refuses one Mac, while any other refusal, a redirect, a 5xx
     * or a connection failure is the unavailable server.
     */
    private byte[] sendRequest(String path, HttpHeaders headers, Object body, Set<Integer> macRefusalStatuses) {
        loggingService.observe(LOG_PREFIX, LogLayer.CLIENT, SENDING_REQUEST, path);
        byte[] answer;
        try {
            answer = restClient.post()
                    .uri(properties.getIssuer() + path)
                    .headers(requestHeaders -> requestHeaders.addAll(headers))
                    .accept(MediaType.APPLICATION_JSON)
                    .body(body)
                    .exchange((request, response) -> {
                        int status = response.getStatusCode().value();
                        // A refusal or a redirect is not followed; its body is never read or logged.
                        if (!response.getStatusCode().is2xxSuccessful()) {
                            loggingService.error(LOG_PREFIX, LogLayer.CLIENT, STATUS_REFUSED, path, status);
                            // Only the extension's refusal of a Mac's identity spares the other Macs; anything
                            // else means the server cannot serve this service account now.
                            if (macRefusalStatuses.contains(status)) {
                                throw new BadGatewayException(ExceptionDomainKeycloakError.UPS_KEYCLOAK_MAC_REFUSED);
                            }
                            throw new BadGatewayException(ExceptionDomainKeycloakError.UPS_KEYCLOAK_UNAVAILABLE);
                        }
                        // One byte more than the limit tells an oversized answer from one at the limit.
                        return response.getBody().readNBytes(KeycloakConstant.MAX_ANSWER_BYTES + 1);
                    });
        } catch (RestClientException exception) {
            loggingService.error(LOG_PREFIX, LogLayer.CLIENT, UNREACHABLE, path, exception.getClass().getSimpleName());
            throw new BadGatewayException(ExceptionDomainKeycloakError.UPS_KEYCLOAK_UNAVAILABLE);
        }
        // A larger answer is not Keycloak's, so it is not parsed.
        if (answer.length > KeycloakConstant.MAX_ANSWER_BYTES) {
            loggingService.error(LOG_PREFIX, LogLayer.CLIENT, ANSWER_TOO_LARGE, KeycloakConstant.MAX_ANSWER_BYTES,
                    path);
            throw new BadGatewayException(ExceptionDomainKeycloakError.UPS_KEYCLOAK_ANSWER_UNREADABLE);
        }
        loggingService.observe(LOG_PREFIX, LogLayer.CLIENT, REQUEST_SENT, path);
        return answer;
    }

    private <T> T readAnswer(byte[] answer, String path, Class<T> answerType) {
        loggingService.observe(LOG_PREFIX, LogLayer.CLIENT, READING_ANSWER, path);
        T parsedAnswer;
        try {
            parsedAnswer = objectMapper.readValue(answer, answerType);
        } catch (JacksonException exception) {
            // The parser's message can quote the answer, so only its type is logged.
            loggingService.error(LOG_PREFIX, LogLayer.CLIENT, ANSWER_UNREADABLE, path,
                    exception.getClass().getSimpleName());
            throw new BadGatewayException(ExceptionDomainKeycloakError.UPS_KEYCLOAK_ANSWER_UNREADABLE);
        }
        loggingService.observe(LOG_PREFIX, LogLayer.CLIENT, ANSWER_READ, path);
        return parsedAnswer;
    }
}
