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
import java.security.GeneralSecurityException;
import java.security.KeyStore;
import java.security.MessageDigest;
import java.security.cert.Certificate;
import java.time.Instant;
import java.util.Base64;
import java.util.HexFormat;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Matcher;
import javax.net.ssl.KeyManagerFactory;
import javax.net.ssl.SSLContext;

// 4. Internal
import com.korur.oba.connect.apple.apns.constant.ApnsConstant;
import com.korur.oba.connect.apple.apns.constant.client.ApnsClientLogConstant;
import com.korur.oba.connect.apple.apns.dto.ApnsCredentials;
import com.korur.oba.connect.apple.apns.enums.ApnsPushOutcome;
import com.korur.oba.connect.apple.exception.ExceptionDomainAppleError;
import com.korur.oba.dojo.exception.internal.infrastructure.InternalServerErrorException;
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
 * Each connection keeps one HTTP/2 client, so pushes reuse the TLS connection Apple expects to stay open;
 * an uploaded certificate with another fingerprint replaces it. A busy or failing service is retried a
 * few times with growing waits. Logs carry only the first characters of a token and never the payload,
 * because the token and push magic let anyone holding the certificate wake the Mac.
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

    private final ApnsHttpClientFactory apnsHttpClientFactory;
    private final LoggingService loggingService;

    // One client per connection, with the fingerprint of the certificate it presents.
    private final Map<UUID, ConnectionClient> clientsByConnection = new ConcurrentHashMap<>();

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
        String tokenPrefix = shortenToken(pushToken);
        loggingService.observe(LOG_PREFIX, LogLayer.CLIENT, ApnsClientLogConstant.PUSHING,
                credentials.connectionId(), tokenPrefix);
        // Apple refuses an expired certificate at the handshake; say so without a call.
        if (isCertificateExpired(credentials)) {
            loggingService.error(LOG_PREFIX, LogLayer.CLIENT, ApnsClientLogConstant.CERTIFICATE_EXPIRED,
                    credentials.connectionId(), credentials.certificate().getNotAfter().toInstant());
            return ApnsPushOutcome.CERTIFICATE_REJECTED;
        }
        // APNs addresses the Mac by its token in hex; a token that is neither hex nor base64 never delivers.
        String deviceToken = toHexToken(pushToken);
        if (deviceToken == null) {
            loggingService.info(LOG_PREFIX, LogLayer.CLIENT, ApnsClientLogConstant.TOKEN_UNUSABLE, tokenPrefix);
            return ApnsPushOutcome.TOKEN_REJECTED;
        }
        // Reuse the connection's client while its certificate is unchanged.
        HttpClient httpClient = selectHttpClient(credentials);
        // Name the certificate's topic and the mdm push type, and carry only the push magic.
        HttpRequest request = buildRequest(credentials.topic(), deviceToken, pushMagic);
        // Send, retrying a busy or failing service a few times.
        ApnsPushOutcome outcome = sendWithRetries(httpClient, request, credentials.connectionId(), tokenPrefix);
        loggingService.observe(LOG_PREFIX, LogLayer.CLIENT, ApnsClientLogConstant.PUSHED,
                credentials.connectionId(), tokenPrefix, outcome);
        return outcome;
    }

    private String shortenToken(String pushToken) {
        if (pushToken == null || pushToken.length() <= ApnsConstant.TOKEN_LOG_PREFIX_LENGTH) {
            return ApnsConstant.TOKEN_LOG_ELLIPSIS;
        }
        return pushToken.substring(0, ApnsConstant.TOKEN_LOG_PREFIX_LENGTH) + ApnsConstant.TOKEN_LOG_ELLIPSIS;
    }

    private boolean isCertificateExpired(ApnsCredentials credentials) {
        return credentials.certificate().getNotAfter().toInstant().isBefore(Instant.now());
    }

    private String toHexToken(String pushToken) {
        if (pushToken == null) {
            return null;
        }
        if (ApnsConstant.HEX_TOKEN.matcher(pushToken).matches()) {
            return pushToken.toLowerCase();
        }
        try {
            byte[] tokenBytes = Base64.getDecoder().decode(pushToken.strip());
            if (tokenBytes.length == 0) {
                return null;
            }
            return HexFormat.of().formatHex(tokenBytes);
        } catch (IllegalArgumentException exception) {
            // rule-10-no-op -- reason: null makes the caller answer TOKEN_REJECTED and log it; the decoder's
            // message may quote the token, so it is not kept.
            return null;
        }
    }

    private synchronized HttpClient selectHttpClient(ApnsCredentials credentials) {
        String fingerprint;
        SSLContext sslContext;
        try {
            fingerprint = HexFormat.of().formatHex(MessageDigest.getInstance(ApnsConstant.FINGERPRINT_ALGORITHM)
                    .digest(credentials.certificate().getEncoded()));
            ConnectionClient cached = clientsByConnection.get(credentials.connectionId());
            if (cached != null && cached.certificateFingerprint().equals(fingerprint)) {
                return cached.httpClient();
            }
            // A key store that lives only in memory; its entry needs a password, which protects nothing here.
            char[] entryPassword = new char[0];
            KeyStore keyStore = KeyStore.getInstance(ApnsConstant.KEY_STORE_TYPE);
            keyStore.load(null, null);
            keyStore.setKeyEntry(ApnsConstant.KEY_ENTRY_ALIAS, credentials.privateKey(), entryPassword,
                    new Certificate[]{credentials.certificate()});
            KeyManagerFactory keyManagerFactory = KeyManagerFactory.getInstance(
                    KeyManagerFactory.getDefaultAlgorithm());
            keyManagerFactory.init(keyStore, entryPassword);
            // The default trust store verifies Apple's server certificate.
            sslContext = SSLContext.getInstance(ApnsConstant.TLS_PROTOCOL);
            sslContext.init(keyManagerFactory.getKeyManagers(), null, null);
        } catch (GeneralSecurityException | IOException exception) {
            // The certificate and key were read and matched when stored, so only a server fault ends here.
            loggingService.error(LOG_PREFIX, LogLayer.CLIENT, ApnsClientLogConstant.TLS_SETUP_FAILED, exception,
                    credentials.connectionId());
            throw new InternalServerErrorException(ExceptionDomainAppleError.INT_APPLE_STORED_CREDENTIAL_UNREADABLE);
        }
        HttpClient httpClient = apnsHttpClientFactory.create(sslContext);
        ConnectionClient replaced = clientsByConnection.put(credentials.connectionId(),
                new ConnectionClient(fingerprint, httpClient));
        if (replaced != null) {
            // The renewed certificate takes over; the old client finishes its pushes and closes.
            replaced.httpClient().shutdown();
        }
        loggingService.info(LOG_PREFIX, LogLayer.CLIENT, ApnsClientLogConstant.HTTP_CLIENT_BUILT,
                credentials.connectionId());
        return httpClient;
    }

    private HttpRequest buildRequest(String topic, String deviceToken, String pushMagic) {
        String payload = JsonUtil.toJson(Map.of(ApnsConstant.PAYLOAD_MAGIC_FIELD, pushMagic));
        return HttpRequest.newBuilder(URI.create(ApnsConstant.DEVICE_URL_PREFIX + deviceToken))
                .timeout(ApnsConstant.REQUEST_TIMEOUT)
                .header(ApnsConstant.HEADER_TOPIC, topic)
                .header(ApnsConstant.HEADER_PUSH_TYPE, ApnsConstant.PUSH_TYPE_MDM)
                .header(ApnsConstant.HEADER_PRIORITY, ApnsConstant.PRIORITY_IMMEDIATE)
                .POST(HttpRequest.BodyPublishers.ofString(payload))
                .build();
    }

    private ApnsPushOutcome sendWithRetries(HttpClient httpClient, HttpRequest request, UUID connectionId,
            String tokenPrefix) {
        long backoffMillis = ApnsConstant.FIRST_BACKOFF_MILLIS;
        for (int attempt = 1; attempt <= ApnsConstant.MAX_ATTEMPTS; attempt++) {
            try {
                HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());
                int status = response.statusCode();
                String reason = null;
                Matcher reasonMatcher = ApnsConstant.REASON.matcher(response.body());
                if (reasonMatcher.find()) {
                    reason = reasonMatcher.group(1);
                }
                loggingService.info(LOG_PREFIX, LogLayer.CLIENT, ApnsClientLogConstant.ATTEMPT_ANSWERED,
                        connectionId, tokenPrefix, attempt, status, reason);
                if (status == ApnsConstant.STATUS_OK) {
                    return ApnsPushOutcome.DELIVERED;
                }
                if (status == ApnsConstant.STATUS_UNREGISTERED) {
                    return ApnsPushOutcome.TOKEN_REJECTED;
                }
                if (status == ApnsConstant.STATUS_BAD_REQUEST
                        && ApnsConstant.TOKEN_REJECTED_REASONS.contains(reason)) {
                    return ApnsPushOutcome.TOKEN_REJECTED;
                }
                if (status == ApnsConstant.STATUS_FORBIDDEN
                        && ApnsConstant.CERTIFICATE_REJECTED_REASONS.contains(reason)) {
                    return ApnsPushOutcome.CERTIFICATE_REJECTED;
                }
                if (status != ApnsConstant.STATUS_TOO_MANY_REQUESTS && status < ApnsConstant.STATUS_FIRST_SERVER_ERROR) {
                    return ApnsPushOutcome.REFUSED;
                }
            } catch (IOException exception) {
                // The exception's message may name the request URL, which holds the token: log its class only.
                loggingService.warn(LOG_PREFIX, LogLayer.CLIENT, ApnsClientLogConstant.ATTEMPT_FAILED, connectionId,
                        tokenPrefix, attempt, exception.getClass().getSimpleName());
            } catch (InterruptedException exception) {
                // Keep the interrupt for the thread's owner; the outbox retries the push later.
                Thread.currentThread().interrupt();
                loggingService.error(LOG_PREFIX, LogLayer.CLIENT, ApnsClientLogConstant.INTERRUPTED, connectionId,
                        tokenPrefix);
                return ApnsPushOutcome.UNAVAILABLE;
            }
            if (attempt < ApnsConstant.MAX_ATTEMPTS) {
                try {
                    Thread.sleep(backoffMillis);
                } catch (InterruptedException exception) {
                    Thread.currentThread().interrupt();
                    loggingService.error(LOG_PREFIX, LogLayer.CLIENT, ApnsClientLogConstant.INTERRUPTED,
                            connectionId, tokenPrefix);
                    return ApnsPushOutcome.UNAVAILABLE;
                }
                backoffMillis = backoffMillis * 2;
            }
        }
        loggingService.error(LOG_PREFIX, LogLayer.CLIENT, ApnsClientLogConstant.ATTEMPTS_EXHAUSTED,
                ApnsConstant.MAX_ATTEMPTS, connectionId, tokenPrefix);
        return ApnsPushOutcome.UNAVAILABLE;
    }

    /**
     * The client a connection pushes with, and the fingerprint of the certificate it presents.
     *
     * @param certificateFingerprint SHA-256 of the certificate, in hex
     * @param httpClient             the HTTP/2 client presenting that certificate
     */
    private record ConnectionClient(String certificateFingerprint, HttpClient httpClient) {
    }
}
