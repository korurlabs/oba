package com.korur.oba.connect.apple.apns.client;

// 1. Framework-level
import org.springframework.stereotype.Component;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.io.IOException;
import java.net.http.HttpClient;
import java.security.GeneralSecurityException;
import java.security.KeyStore;
import java.security.MessageDigest;
import java.security.cert.Certificate;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import javax.net.ssl.KeyManagerFactory;
import javax.net.ssl.SSLContext;

// 4. Internal
import com.korur.oba.connect.apple.apns.constant.ApnsConstant;
import com.korur.oba.connect.apple.apns.constant.client.ApnsClientLogConstant;
import com.korur.oba.connect.apple.apns.dto.ApnsCredentials;
import com.korur.oba.connect.apple.exception.ExceptionDomainAppleError;
import com.korur.oba.dojo.exception.internal.infrastructure.InternalServerErrorException;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;

/**
 * Purpose:
 * Keeps one HTTP/2 client per Apple connection, presenting that connection's push certificate.
 *
 * Bigger picture:
 * APNs speaks only HTTP/2, authenticates the sender by the TLS client certificate and expects a provider
 * to keep its connection open, so pushes of one connection reuse one client. A certificate with another
 * fingerprint replaces the client, and a client that pushed nothing for an hour is shut down, so a deleted
 * connection does not keep its key and connection thread alive. Redirects are never followed: a push goes
 * to Apple's host and nowhere else.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-20
 * @updated 2026-12-20
 */
@Component
@RequiredArgsConstructor
public class ApnsHttpClientPool {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(ApnsHttpClientPool.class);

    private final Clock clock;
    private final LoggingService loggingService;

    // One client per connection, with the fingerprint of the certificate it presents and its last push.
    private final Map<UUID, ConnectionClient> clientsByConnection = new HashMap<>();

    /**
     * Purpose:
     * The client that pushes with the connection's certificate, built when the connection has none yet or
     * its certificate changed.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param credentials the connection's push certificate and key
     * @return the client presenting that certificate
     * @throws InternalServerErrorException INT_APPLE_STORED_CREDENTIAL_UNREADABLE when TLS cannot be set up
     */
    public synchronized HttpClient clientFor(ApnsCredentials credentials) {
        loggingService.debug(LOG_PREFIX, LogLayer.CLIENT, ApnsClientLogConstant.HTTP_CLIENT_SELECTING,
                credentials.connectionId());
        Instant now = clock.instant();
        // A connection that pushed nothing for an hour was most likely deleted or replaced, so its client goes.
        evictIdleClients(now);
        // The fingerprint tells a renewed certificate from the one the kept client presents.
        String certificateFingerprint = findCertificateFingerprint(credentials);
        // Reuse the connection's client while its certificate is unchanged, else build one for the new one.
        HttpClient httpClient = selectOrBuildClient(credentials, certificateFingerprint, now);
        loggingService.debug(LOG_PREFIX, LogLayer.CLIENT, ApnsClientLogConstant.HTTP_CLIENT_SELECTED,
                credentials.connectionId());
        return httpClient;
    }

    private void evictIdleClients(Instant now) {
        Instant idleSince = now.minus(ApnsConstant.CLIENT_IDLE_EVICTION);
        List<UUID> idleConnections = new ArrayList<>();
        // Note every connection whose client has not pushed since the idle limit.
        for (Map.Entry<UUID, ConnectionClient> entry : clientsByConnection.entrySet()) {
            if (entry.getValue().lastUsedAt().isBefore(idleSince)) {
                idleConnections.add(entry.getKey());
            }
        }
        // Shut each one down; a push for it later builds a new client.
        for (UUID connectionId : idleConnections) {
            clientsByConnection.remove(connectionId).httpClient().shutdown();
            loggingService.info(LOG_PREFIX, LogLayer.CLIENT, ApnsClientLogConstant.HTTP_CLIENT_EVICTED, connectionId);
        }
    }

    private String findCertificateFingerprint(ApnsCredentials credentials) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance(ApnsConstant.FINGERPRINT_ALGORITHM)
                    .digest(credentials.certificate().getEncoded()));
        } catch (GeneralSecurityException exception) {
            // The certificate was read when stored, so only a server fault ends here.
            loggingService.error(LOG_PREFIX, LogLayer.CLIENT, ApnsClientLogConstant.TLS_SETUP_FAILED, exception,
                    credentials.connectionId());
            throw new InternalServerErrorException(ExceptionDomainAppleError.INT_APPLE_STORED_CREDENTIAL_UNREADABLE);
        }
    }

    private HttpClient selectOrBuildClient(ApnsCredentials credentials, String certificateFingerprint, Instant now) {
        ConnectionClient kept = clientsByConnection.get(credentials.connectionId());
        // The kept client presents this certificate: push with it and note the push.
        if (kept != null && kept.certificateFingerprint().equals(certificateFingerprint)) {
            clientsByConnection.put(credentials.connectionId(),
                    new ConnectionClient(certificateFingerprint, kept.httpClient(), now));
            return kept.httpClient();
        }
        SSLContext sslContext;
        try {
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
        HttpClient httpClient = HttpClient.newBuilder()
                .version(HttpClient.Version.HTTP_2)
                .sslContext(sslContext)
                .connectTimeout(ApnsConstant.CONNECT_TIMEOUT)
                .followRedirects(HttpClient.Redirect.NEVER)
                .build();
        clientsByConnection.put(credentials.connectionId(), new ConnectionClient(certificateFingerprint, httpClient, now));
        // A renewed certificate takes over; the old client finishes its pushes and closes.
        if (kept != null) {
            kept.httpClient().shutdown();
        }
        loggingService.info(LOG_PREFIX, LogLayer.CLIENT, ApnsClientLogConstant.HTTP_CLIENT_BUILT,
                credentials.connectionId());
        return httpClient;
    }

    /**
     * The client a connection pushes with, the fingerprint of the certificate it presents and when it last
     * pushed.
     *
     * @param certificateFingerprint SHA-256 of the certificate, in hex
     * @param httpClient             the HTTP/2 client presenting that certificate
     * @param lastUsedAt             when the connection last asked for the client
     */
    private record ConnectionClient(String certificateFingerprint, HttpClient httpClient, Instant lastUsedAt) {
    }
}
