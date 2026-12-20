package com.korur.oba.connect.apple.abm.client;

// 1. Framework-level
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

// 2. Third-party
import lombok.RequiredArgsConstructor;
import tools.jackson.databind.ObjectMapper;

// 3. Java SDK
import java.net.URI;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.time.Clock;
import java.util.HexFormat;

// 4. Internal
import com.korur.oba.connect.apple.abm.constant.AbmConstant;
import com.korur.oba.connect.apple.abm.dto.AbmHttpAnswer;
import com.korur.oba.connect.apple.abm.dto.AbmServerToken;
import com.korur.oba.connect.apple.abm.dto.AbmSession;
import com.korur.oba.connect.apple.abm.util.AbmOAuthUtil;
import com.korur.oba.connect.apple.helper.AppleErrorTranslator;
import com.korur.oba.dojo.exception.enums.ExceptionInternalError;
import com.korur.oba.dojo.exception.internal.infrastructure.InternalServerErrorException;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;

import static com.korur.oba.connect.apple.abm.constant.client.AbmClientLogConstant.*;

/**
 * Sends one request to Apple's device enrollment service with the headers Apple requires and brings
 * back its status, the session and retry headers and the body, whatever the status. The session call
 * is signed with OAuth 1.0a, with a new nonce and timestamp each time; every other call carries the
 * session value. A request that gets no answer is logged and thrown as APL_UPS_001.
 */
@RequiredArgsConstructor
public class AbmHttpTransport {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(AbmHttpTransport.class);

    private final RestClient restClient;
    private final ObjectMapper objectMapper;
    private final Clock clock;
    private final LoggingService loggingService;
    private final SecureRandom secureRandom = new SecureRandom();

    /**
     * Sends one request.
     *
     * @param session the open session, or null for the session call, which serverToken signs
     * @param body    the JSON body, or null
     * @return what Apple answered
     */
    public AbmHttpAnswer send(HttpMethod method, String path, AbmServerToken serverToken, AbmSession session,
                              Object body) {
        // The session call proves the token with a signature; every other call shows the session value.
        String authorization = buildAuthorization(path, serverToken, session);
        // Send it and keep what Apple answered, error statuses included, for the client to judge.
        return exchange(method, path, session, authorization, body);
    }

    private String buildAuthorization(String path, AbmServerToken serverToken, AbmSession session) {
        // Calls made within a session carry no signature.
        if (session != null) {
            return null;
        }
        try {
            byte[] nonce = new byte[AbmConstant.OAUTH_NONCE_BYTES];
            secureRandom.nextBytes(nonce);
            return AbmOAuthUtil.buildAuthorizationHeader(serverToken, AbmConstant.BASE_URL + path,
                    clock.instant().getEpochSecond(), HexFormat.of().formatHex(nonce));
        } catch (GeneralSecurityException exception) {
            loggingService.error(LOG_PREFIX, LogLayer.CLIENT, SIGNING_FAILED, exception);
            throw new InternalServerErrorException(ExceptionInternalError.UNEXPECTED);
        }
    }

    private AbmHttpAnswer exchange(HttpMethod method, String path, AbmSession session, String authorization,
                                   Object body) {
        try {
            RestClient.RequestBodySpec request = restClient.method(method)
                    .uri(URI.create(AbmConstant.BASE_URL + path))
                    .header(HttpHeaders.USER_AGENT, AbmConstant.USER_AGENT)
                    .header(HttpHeaders.ACCEPT, AbmConstant.CONTENT_TYPE_JSON)
                    .header(AbmConstant.PROTOCOL_VERSION_HEADER, AbmConstant.PROTOCOL_VERSION);
            // The session call is signed; any other call shows the session value.
            if (authorization != null) {
                request.header(HttpHeaders.AUTHORIZATION, authorization);
            } else {
                request.header(AbmConstant.SESSION_HEADER, session.getSessionToken());
            }
            // Only the POST calls carry a JSON body.
            if (body != null) {
                request.header(HttpHeaders.CONTENT_TYPE, AbmConstant.CONTENT_TYPE_JSON)
                        .body(objectMapper.writeValueAsBytes(body));
            }
            return request.exchange((sent, response) -> new AbmHttpAnswer(response.getStatusCode().value(),
                    response.getHeaders().getFirst(AbmConstant.SESSION_HEADER),
                    response.getHeaders().getFirst(HttpHeaders.RETRY_AFTER),
                    response.getBody().readNBytes(AbmConstant.MAX_ANSWER_BYTES + 1)));
        } catch (RestClientException exception) {
            // The exception's message may quote the request, so only its class is logged.
            loggingService.error(LOG_PREFIX, LogLayer.CLIENT, CALL_FAILED_IO, path,
                    exception.getClass().getSimpleName());
            throw AppleErrorTranslator.unreachable();
        }
    }
}
