package com.korur.oba.connect.apple.apns.client;

// 1. Framework-level
import org.springframework.stereotype.Component;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Clock;
import java.time.Instant;
import java.util.Base64;
import java.util.HexFormat;
import java.util.Map;
import java.util.regex.Matcher;

// 4. Internal
import com.korur.oba.connect.apple.apns.constant.ApnsConstant;
import com.korur.oba.connect.apple.apns.constant.client.ApnsClientLogConstant;
import com.korur.oba.connect.apple.apns.dto.ApnsCredentials;
import com.korur.oba.connect.apple.apns.enums.ApnsPushOutcome;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.dojo.util.JsonUtil;

/**
 * Purpose:
 * Sends one MDM push to Apple's push service with a connection's push certificate, and says what became
 * of it.
 *
 * Bigger picture:
 * Knows only APNs: certificate, topic, device token and push magic, never an organization or a device.
 * Each push is one attempt: it runs on the outbox's scheduler thread inside a transaction, so a busy or
 * unreachable Apple answers UNAVAILABLE at once and the outbox policy waits minutes before the next try,
 * instead of holding the thread and a database connection here. Logs carry only the first characters of a
 * token and never the payload, because the token and push magic let anyone holding the certificate wake
 * the Mac.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-20
 * @updated 2026-12-20
 */
@Component
@RequiredArgsConstructor
public class ApnsClient {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(ApnsClient.class);

    private final ApnsHttpClientPool apnsHttpClientPool;
    private final Clock clock;
    private final LoggingService loggingService;

    /**
     * Purpose:
     * Pushes the Mac addressed by the token, so it checks in and fetches its queued commands.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param credentials the connection's push certificate, key and topic
     * @param pushToken   the device token the Mac sent in its TokenUpdate, hex or base64
     * @param pushMagic   the value the Mac expects in the push
     * @return what became of the push
     */
    public ApnsPushOutcome push(ApnsCredentials credentials, String pushToken, String pushMagic) {
        // Logs name the Mac by the first characters of its token only.
        String tokenPrefix = shortenToken(pushToken);
        loggingService.observe(LOG_PREFIX, LogLayer.CLIENT, ApnsClientLogConstant.PUSHING,
                credentials.connectionId(), tokenPrefix);
        // APNs addresses the Mac by its token in hex; a token that is neither hex nor base64 has none.
        String deviceToken = findHexToken(pushToken);
        // Apple refuses an expired certificate at the handshake and an unusable token never delivers, so
        // either is answered here without a call.
        ApnsPushOutcome localRefusal = checkLocalRefusal(credentials, deviceToken, tokenPrefix);
        // Ask Apple once; a busy or unreachable Apple is asked again by the outbox, minutes later.
        ApnsPushOutcome outcome = sendUnlessRefused(localRefusal, credentials, deviceToken, pushMagic, tokenPrefix);
        loggingService.observe(LOG_PREFIX, LogLayer.CLIENT, ApnsClientLogConstant.PUSHED,
                credentials.connectionId(), tokenPrefix, outcome);
        return outcome;
    }

    private String shortenToken(String pushToken) {
        // A missing or very short token shows nothing at all.
        if (pushToken == null || pushToken.length() <= ApnsConstant.TOKEN_LOG_PREFIX_LENGTH) {
            return ApnsConstant.TOKEN_LOG_ELLIPSIS;
        }
        return pushToken.substring(0, ApnsConstant.TOKEN_LOG_PREFIX_LENGTH) + ApnsConstant.TOKEN_LOG_ELLIPSIS;
    }

    private String findHexToken(String pushToken) {
        // Without a token there is nothing to address.
        if (pushToken == null) {
            return null;
        }
        // A token kept in hex is used as it is.
        if (ApnsConstant.HEX_TOKEN.matcher(pushToken).matches()) {
            return pushToken.toLowerCase();
        }
        try {
            byte[] tokenBytes = Base64.getDecoder().decode(pushToken.strip());
            // An empty token addresses no Mac.
            if (tokenBytes.length == 0) {
                return null;
            }
            return HexFormat.of().formatHex(tokenBytes);
        } catch (IllegalArgumentException exception) {
            // rule-10-no-op -- reason: null makes the push answer TOKEN_REJECTED and log it; the decoder's
            // message may quote the token, so it is not kept.
            return null;
        }
    }

    private ApnsPushOutcome checkLocalRefusal(ApnsCredentials credentials, String deviceToken, String tokenPrefix) {
        Instant notAfter = credentials.certificate().getNotAfter().toInstant();
        // An expired certificate fails every push of the connection until an admin renews it.
        if (notAfter.isBefore(clock.instant())) {
            loggingService.error(LOG_PREFIX, LogLayer.CLIENT, ApnsClientLogConstant.CERTIFICATE_EXPIRED,
                    credentials.connectionId(), notAfter);
            return ApnsPushOutcome.CERTIFICATE_REJECTED;
        }
        // A token with no hex form never delivers; the Mac sends a new one in its next TokenUpdate.
        if (deviceToken == null) {
            loggingService.info(LOG_PREFIX, LogLayer.CLIENT, ApnsClientLogConstant.TOKEN_UNUSABLE, tokenPrefix);
            return ApnsPushOutcome.TOKEN_REJECTED;
        }
        return null;
    }

    private ApnsPushOutcome sendUnlessRefused(ApnsPushOutcome localRefusal, ApnsCredentials credentials,
            String deviceToken, String pushMagic, String tokenPrefix) {
        // A push refused here never reaches Apple.
        if (localRefusal != null) {
            return localRefusal;
        }
        // Reuse the connection's client while its certificate is unchanged.
        HttpClient httpClient = apnsHttpClientPool.clientFor(credentials);
        // Name the certificate's topic and the mdm push type, and carry only the push magic.
        String payload = JsonUtil.toJson(Map.of(ApnsConstant.PAYLOAD_MAGIC_FIELD, pushMagic));
        HttpRequest request = HttpRequest.newBuilder(URI.create(ApnsConstant.DEVICE_URL_PREFIX + deviceToken))
                .timeout(ApnsConstant.REQUEST_TIMEOUT)
                .header(ApnsConstant.HEADER_TOPIC, credentials.topic())
                .header(ApnsConstant.HEADER_PUSH_TYPE, ApnsConstant.PUSH_TYPE_MDM)
                .header(ApnsConstant.HEADER_PRIORITY, ApnsConstant.PRIORITY_IMMEDIATE)
                .POST(HttpRequest.BodyPublishers.ofString(payload))
                .build();
        HttpResponse<String> response;
        try {
            response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());
        } catch (IOException exception) {
            // The exception's message may name the request URL, which holds the token: log its class only.
            loggingService.warn(LOG_PREFIX, LogLayer.CLIENT, ApnsClientLogConstant.PUSH_FAILED,
                    credentials.connectionId(), tokenPrefix, exception.getClass().getSimpleName());
            return ApnsPushOutcome.UNAVAILABLE;
        } catch (InterruptedException exception) {
            // Keep the interrupt for the thread's owner; the outbox retries the push later.
            Thread.currentThread().interrupt();
            loggingService.error(LOG_PREFIX, LogLayer.CLIENT, ApnsClientLogConstant.INTERRUPTED,
                    credentials.connectionId(), tokenPrefix);
            return ApnsPushOutcome.UNAVAILABLE;
        }
        int status = response.statusCode();
        String reason = null;
        Matcher reasonMatcher = ApnsConstant.REASON.matcher(response.body());
        // Apple names the reason of a refusal in the body.
        if (reasonMatcher.find()) {
            reason = reasonMatcher.group(1);
        }
        loggingService.info(LOG_PREFIX, LogLayer.CLIENT, ApnsClientLogConstant.PUSH_ANSWERED,
                credentials.connectionId(), tokenPrefix, status, reason);
        // Read Apple's answer: taken, a dead token, a refused certificate, busy or failing, or another refusal.
        if (status == ApnsConstant.STATUS_OK) {
            return ApnsPushOutcome.DELIVERED;
        }
        if (status == ApnsConstant.STATUS_UNREGISTERED
                || (status == ApnsConstant.STATUS_BAD_REQUEST && ApnsConstant.TOKEN_REJECTED_REASONS.contains(reason))) {
            return ApnsPushOutcome.TOKEN_REJECTED;
        }
        if (status == ApnsConstant.STATUS_FORBIDDEN && ApnsConstant.CERTIFICATE_REJECTED_REASONS.contains(reason)) {
            return ApnsPushOutcome.CERTIFICATE_REJECTED;
        }
        if (status == ApnsConstant.STATUS_TOO_MANY_REQUESTS || status >= ApnsConstant.STATUS_FIRST_SERVER_ERROR) {
            return ApnsPushOutcome.UNAVAILABLE;
        }
        return ApnsPushOutcome.REFUSED;
    }
}
