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
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.util.List;
import java.util.Map;

// 4. Internal
import com.korur.oba.connect.apple.abm.constant.AbmConstant;
import com.korur.oba.connect.apple.abm.dto.AbmHttpAnswer;
import com.korur.oba.connect.apple.abm.dto.AbmServerToken;
import com.korur.oba.connect.apple.abm.dto.AbmSession;
import com.korur.oba.connect.apple.abm.dto.api.AbmAccountResponse;
import com.korur.oba.connect.apple.abm.dto.api.AbmAssignProfileRequest;
import com.korur.oba.connect.apple.abm.dto.api.AbmDevicePageResponse;
import com.korur.oba.connect.apple.abm.dto.api.AbmDeviceRequest;
import com.korur.oba.connect.apple.abm.dto.api.AbmProfileRequest;
import com.korur.oba.connect.apple.abm.dto.api.AbmProfileResponse;
import com.korur.oba.connect.apple.abm.dto.api.AbmSessionResponse;
import com.korur.oba.connect.apple.abm.util.AbmRetryUtil;
import com.korur.oba.connect.apple.helper.AppleErrorTranslator;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;

import static com.korur.oba.connect.apple.abm.constant.client.AbmClientLogConstant.*;

/**
 * Talks to Apple's device enrollment service (mdmenrollment.apple.com) with an ABM MDM server's
 * decrypted server token: opens a session, reads the account, fetches and syncs the device list by
 * cursor, and defines and assigns enrollment profiles. It knows no organization or connection; the
 * caller passes the token and keeps the session.
 *
 * A session is opened with an OAuth 1.0a signed GET /session; every later call sends its value as
 * X-ADM-Auth-Session, takes a new value Apple hands out with an answer, and on a 401 opens a new
 * session once and repeats the call. A 429 or 503 is retried up to three attempts, after the
 * Retry-After Apple gives within a bound, else after a doubling backoff; Apple has not processed such
 * a call, so a retry cannot define a profile twice. Calls follow no redirect, have connect and read
 * timeouts, and read an answer up to a byte limit. A failure is logged here and thrown as an APL_UPS
 * error (see {@link AppleErrorTranslator}). No token, secret, session value or cursor is logged.
 */
@RequiredArgsConstructor
public class AbmClient {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(AbmClient.class);

    private final AbmHttpTransport transport;
    private final ObjectMapper objectMapper;
    private final Clock clock;
    private final AbmPause pause;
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

    /**
     * Fetches one page of the devices assigned to the MDM server. Start without a cursor and continue
     * with the cursor of each answer while more follow; then keep the last cursor for syncs.
     *
     * @param session the open session
     * @param cursor  the cursor of the previous page, or null for the first
     * @return the page
     */
    public AbmDevicePageResponse fetchDevices(AbmSession session, String cursor) {
        loggingService.observe(LOG_PREFIX, LogLayer.CLIENT, FETCHING_DEVICES, cursor != null);
        AbmDevicePageResponse page = call(AbmConstant.FETCH_DEVICES_PATH, session.getServerToken(), session,
                HttpMethod.POST, new AbmDeviceRequest(cursor, AbmConstant.DEVICE_PAGE_LIMIT),
                AbmDevicePageResponse.class);
        loggingService.observe(LOG_PREFIX, LogLayer.CLIENT, DEVICES_FETCHED, countDevices(page),
                page.moreToFollow());
        return page;
    }

    /**
     * Fetches one page of the changes to the device list since a cursor. Apple accepts a cursor for
     * seven days; an older one is refused with APL_UPS_007, and the list must then be fetched again from
     * the start.
     *
     * @param session the open session
     * @param cursor  the cursor of the last fetch or sync
     * @return the page of changed devices
     */
    public AbmDevicePageResponse syncDevices(AbmSession session, String cursor) {
        loggingService.observe(LOG_PREFIX, LogLayer.CLIENT, SYNCING_DEVICES);
        AbmDevicePageResponse page = call(AbmConstant.SYNC_DEVICES_PATH, session.getServerToken(), session,
                HttpMethod.POST, new AbmDeviceRequest(cursor, AbmConstant.DEVICE_PAGE_LIMIT),
                AbmDevicePageResponse.class);
        loggingService.observe(LOG_PREFIX, LogLayer.CLIENT, DEVICES_FETCHED, countDevices(page),
                page.moreToFollow());
        return page;
    }

    /**
     * Defines an enrollment profile, and assigns it to the serial numbers it lists.
     *
     * @param session the open session
     * @param profile the profile
     * @return the profile's identifier and the outcome per listed device
     */
    public AbmProfileResponse defineProfile(AbmSession session, AbmProfileRequest profile) {
        loggingService.observe(LOG_PREFIX, LogLayer.CLIENT, DEFINING_PROFILE, countSerialNumbers(profile.devices()));
        AbmProfileResponse response = call(AbmConstant.PROFILE_PATH, session.getServerToken(), session,
                HttpMethod.POST, profile, AbmProfileResponse.class);
        loggingService.observe(LOG_PREFIX, LogLayer.CLIENT, PROFILE_DEFINED, response.profileUuid());
        return response;
    }

    /**
     * Assigns a defined enrollment profile to devices, at most 1000 per call.
     *
     * @param session       the open session
     * @param profileUuid   the profile
     * @param serialNumbers the devices
     * @return the outcome per device
     */
    public AbmProfileResponse assignProfile(AbmSession session, String profileUuid, List<String> serialNumbers) {
        loggingService.observe(LOG_PREFIX, LogLayer.CLIENT, ASSIGNING_PROFILE, profileUuid,
                countSerialNumbers(serialNumbers));
        AbmProfileResponse response = call(AbmConstant.PROFILE_DEVICES_PATH, session.getServerToken(), session,
                HttpMethod.POST, new AbmAssignProfileRequest(profileUuid, serialNumbers), AbmProfileResponse.class);
        loggingService.observe(LOG_PREFIX, LogLayer.CLIENT, PROFILE_ASSIGNED, profileUuid,
                countAnsweredDevices(response.devices()));
        return response;
    }

    private AbmSession buildSession(AbmServerToken serverToken, AbmSessionResponse response) {
        // Apple's answer must carry the session value, or no later call can be made.
        if (response.authSessionToken() == null || response.authSessionToken().isBlank()) {
            loggingService.error(LOG_PREFIX, LogLayer.CLIENT, SESSION_VALUE_MISSING);
            throw AppleErrorTranslator.unreadable();
        }
        return new AbmSession(serverToken, response.authSessionToken());
    }

    private int countDevices(AbmDevicePageResponse page) {
        // Apple leaves the list out of a page without devices.
        if (page.devices() == null) {
            return 0;
        }
        return page.devices().size();
    }

    private int countSerialNumbers(List<String> serialNumbers) {
        // A profile defined without devices lists none.
        if (serialNumbers == null) {
            return 0;
        }
        return serialNumbers.size();
    }

    private int countAnsweredDevices(Map<String, String> outcomes) {
        // Apple leaves the outcomes out when it answered for no device.
        if (outcomes == null) {
            return 0;
        }
        return outcomes.size();
    }

    /**
     * Tells whether Apple refused the cursor of a device list read. Apple names the refusal in the body of a
     * 400; the body is only searched for those words, never logged.
     */
    private boolean isCursorRefused(String path, AbmHttpAnswer answer) {
        if (answer.status() != HttpStatus.BAD_REQUEST.value() || !AbmConstant.DEVICE_LIST_PATHS.contains(path)) {
            return false;
        }
        String body = new String(answer.body(), StandardCharsets.UTF_8);
        for (String refusal : AbmConstant.CURSOR_REFUSALS) {
            if (body.contains(refusal)) {
                return true;
            }
        }
        return false;
    }

    /**
     * One call to Apple with its session handling, retries and limits. Without a session the call is
     * the session call itself, signed with OAuth.
     */
    private <T> T call(String path, AbmServerToken serverToken, AbmSession session, HttpMethod method, Object body,
                       Class<T> responseType) {
        boolean sessionRenewed = false;
        int attempt = 1;
        // Each pass is one attempt; a renewed session or a throttled answer leads to another.
        while (true) {
            AbmHttpAnswer answer = transport.send(method, path, serverToken, session, body);
            // Apple rejected the session value: open a new session once and repeat the call.
            if (answer.status() == HttpStatus.UNAUTHORIZED.value() && session != null && !sessionRenewed) {
                loggingService.warn(LOG_PREFIX, LogLayer.CLIENT, SESSION_REJECTED_RENEWING, path);
                session.setSessionToken(openSession(serverToken).getSessionToken());
                sessionRenewed = true;
                continue;
            }
            // Apple asked to come back later: wait as asked within the bound, then repeat the call.
            Duration wait = null;
            if (AbmConstant.RETRIED_STATUSES.contains(answer.status()) && attempt < AbmConstant.MAX_ATTEMPTS) {
                wait = AbmRetryUtil.findWait(answer.retryAfter(), attempt, clock.instant());
            }
            if (wait != null) {
                loggingService.warn(LOG_PREFIX, LogLayer.CLIENT, THROTTLED_RETRYING, path, answer.status(), attempt,
                        wait.toMillis());
                try {
                    pause.pause(wait);
                } catch (InterruptedException exception) {
                    // Keep the interrupt for the code that asked for it, and give up the call.
                    Thread.currentThread().interrupt();
                    loggingService.error(LOG_PREFIX, LogLayer.CLIENT, WAIT_INTERRUPTED, exception, path);
                    throw AppleErrorTranslator.unreachable();
                }
                attempt = attempt + 1;
                continue;
            }
            // A device list read whose cursor Apple no longer accepts must start over, which only the caller can do.
            if (isCursorRefused(path, answer)) {
                loggingService.warn(LOG_PREFIX, LogLayer.CLIENT, CURSOR_REFUSED, path);
                throw AppleErrorTranslator.cursorExpired();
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
