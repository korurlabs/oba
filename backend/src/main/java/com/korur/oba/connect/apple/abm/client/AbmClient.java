package com.korur.oba.connect.apple.abm.client;

// 1. Framework-level
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.util.StringUtils;

// 2. Third-party
import lombok.RequiredArgsConstructor;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.ObjectMapper;

// 3. Java SDK

// 4. Internal
import com.korur.oba.connect.apple.abm.constant.AbmConstant;
import com.korur.oba.connect.apple.abm.dto.AbmHttpAnswer;
import com.korur.oba.connect.apple.abm.dto.AbmServerToken;
import com.korur.oba.connect.apple.abm.dto.AbmSession;
import com.korur.oba.connect.apple.abm.dto.api.AbmAccountResponse;
import com.korur.oba.connect.apple.abm.dto.api.AbmSessionResponse;
import com.korur.oba.connect.apple.helper.AppleErrorTranslator;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;

import static com.korur.oba.connect.apple.abm.constant.client.AbmClientLogConstant.*;

/**
 * Talks to Apple's device enrollment service (mdmenrollment.apple.com) with an ABM MDM server's
 * decrypted server token: opens a session and reads the account. It knows no organization or
 * connection; the caller passes the token and keeps the session.
 *
 * A session is opened with an OAuth 1.0a signed GET /session; every later call sends its value as
 * X-ADM-Auth-Session, takes a new value Apple hands out with an answer, and on a 401 opens a new
 * session once and repeats the call. Calls follow no redirect, have connect and read
 * timeouts, and read an answer up to a byte limit. A failure is logged here and thrown as an APL_UPS
 * error (see {@link AppleErrorTranslator}). No token, secret or session value is logged.
 */
@RequiredArgsConstructor
public class AbmClient {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(AbmClient.class);

    private final AbmHttpTransport transport;
    private final ObjectMapper objectMapper;
    private final LoggingService loggingService;

    /**
     * Opens a session with a server token. A token Apple does not accept answers APL_UPS_002, so a
     * single call also proves an uploaded token.
     *
     * @param serverToken the decrypted server token
     * @return the open session
     */
    public AbmSession openSession(AbmServerToken serverToken) {
        loggingService.observe(LOG_PREFIX, LogLayer.CLIENT, OPENING_SESSION);
        // Ask Apple for a session value with the signed token.
        AbmSessionResponse response = call(AbmConstant.SESSION_PATH, serverToken, null, HttpMethod.GET, null,
                AbmSessionResponse.class);
        // An answer without a session value cannot be used for any later call.
        AbmSession session = buildSession(serverToken, response);
        loggingService.observe(LOG_PREFIX, LogLayer.CLIENT, SESSION_OPENED);
        return session;
    }

    /**
     * Reads the account of the MDM server the session's token belongs to.
     *
     * @param session the open session
     * @return the account
     */
    public AbmAccountResponse fetchAccount(AbmSession session) {
        loggingService.observe(LOG_PREFIX, LogLayer.CLIENT, FETCHING_ACCOUNT);
        AbmAccountResponse account = call(AbmConstant.ACCOUNT_PATH, session.getServerToken(), session,
                HttpMethod.GET, null, AbmAccountResponse.class);
        loggingService.observe(LOG_PREFIX, LogLayer.CLIENT, ACCOUNT_FETCHED, account.serverUuid());
        return account;
    }

    private AbmSession buildSession(AbmServerToken serverToken, AbmSessionResponse response) {
        // Apple's answer must carry the session value, or no later call can be made.
        if (response.authSessionToken() == null || response.authSessionToken().isBlank()) {
            loggingService.error(LOG_PREFIX, LogLayer.CLIENT, SESSION_VALUE_MISSING);
            throw AppleErrorTranslator.unreadable();
        }
        return new AbmSession(serverToken, response.authSessionToken());
    }

    /**
     * One call to Apple with its session handling and limits. Without a session the call is
     * the session call itself, signed with OAuth.
     */
    private <T> T call(String path, AbmServerToken serverToken, AbmSession session, HttpMethod method, Object body,
                       Class<T> responseType) {
        boolean sessionRenewed = false;
        // Each pass is one attempt; a renewed session leads to another.
        while (true) {
            AbmHttpAnswer answer = transport.send(method, path, serverToken, session, body);
            // Apple rejected the session value: open a new session once and repeat the call.
            if (answer.status() == HttpStatus.UNAUTHORIZED.value() && session != null && !sessionRenewed) {
                loggingService.warn(LOG_PREFIX, LogLayer.CLIENT, SESSION_REJECTED_RENEWING, path);
                session.setSessionToken(openSession(serverToken).getSessionToken());
                sessionRenewed = true;
                continue;
            }
            // Any other answer than a success ends the call; a redirect is not followed and ends it too.
            if (!HttpStatusCode.valueOf(answer.status()).is2xxSuccessful()) {
                loggingService.error(LOG_PREFIX, LogLayer.CLIENT, CALL_FAILED_STATUS, path, answer.status());
                throw AppleErrorTranslator.fromStatus(answer.status());
            }
            if (answer.body().length > AbmConstant.MAX_ANSWER_BYTES) {
                loggingService.error(LOG_PREFIX, LogLayer.CLIENT, ANSWER_TOO_LARGE, path,
                        AbmConstant.MAX_ANSWER_BYTES);
                throw AppleErrorTranslator.unreadable();
            }
            // Apple hands out a new session value from time to time; later calls must use it.
            if (session != null && StringUtils.hasText(answer.sessionToken())) {
                session.setSessionToken(answer.sessionToken());
            }
            try {
                return objectMapper.readValue(answer.body(), responseType);
            } catch (JacksonException exception) {
                // Jackson's message may quote the body, which can hold a session value: log its class only.
                loggingService.error(LOG_PREFIX, LogLayer.CLIENT, ANSWER_UNREADABLE, path,
                        exception.getClass().getSimpleName());
                throw AppleErrorTranslator.unreadable();
            }
        }
    }
}
