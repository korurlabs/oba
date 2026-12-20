package com.korur.oba.connect.apple.apns.client;

// 1. Framework-level
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

// 3. Java SDK
import java.net.http.HttpClient;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.connect.apple.apns.dto.ApnsCredentials;
import com.korur.oba.connect.apple.fixture.AppleCredentialTestData;
import com.korur.oba.dojo.logging.service.LoggingService;

/**
 * Purpose:
 * Pins the clients the APNs pool keeps: HTTP/2 with the push certificate and no redirects, one per
 * connection while its certificate is unchanged, and none kept for a connection that stopped pushing.
 *
 * Bigger picture:
 * A client per push would open a TLS connection per push, which Apple treats as abuse; a client kept for
 * a deleted connection would hold its key and a connection thread for the life of the server. The
 * certificates are generated per run.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-20
 * @updated 2026-12-20
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("Keeping the APNs HTTP clients")
class ApnsHttpClientPoolUnitTest {

    private static final String TOPIC = "com.apple.mgmt.External.test-topic";
    private static final Instant NOW = Instant.parse("2026-12-20T10:00:00Z");
    private static final AppleCredentialTestData.Credential PUSH_CERTIFICATE =
            AppleCredentialTestData.rsa(TOPIC, Instant.now().plus(30, ChronoUnit.DAYS));

    // Says what time it is for each lookup.
    @Mock
    private Clock clock;

    // Takes the logs.
    @Mock
    private LoggingService loggingService;

    // The pool under test.
    private ApnsHttpClientPool apnsHttpClientPool;

    // Every client a test got, shut down after it.
    private final List<HttpClient> clientsHandedOut = new ArrayList<>();

    /**
     * Purpose:
     * Builds the pool.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     */
    @BeforeEach
    void setUp() {
        apnsHttpClientPool = new ApnsHttpClientPool(clock, loggingService);
    }

    /**
     * Purpose:
     * Ends the clients a test got, so no connection thread outlives it.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     */
    @AfterEach
    void tearDown() {
        for (HttpClient httpClient : clientsHandedOut) {
            httpClient.shutdownNow();
        }
    }

    /**
     * Purpose:
     * The client for the credentials, noted for the shutdown after the test.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param credentials the connection's credentials
     * @return the client
     */
    private HttpClient clientFor(ApnsCredentials credentials) {
        HttpClient httpClient = apnsHttpClientPool.clientFor(credentials);
        clientsHandedOut.add(httpClient);
        return httpClient;
    }

    /**
     * Purpose:
     * The credentials of a connection with the given certificate.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param connectionId the connection
     * @param credential   the certificate and its key
     * @return the credentials
     */
    private static ApnsCredentials credentialsOf(UUID connectionId, AppleCredentialTestData.Credential credential) {
        return new ApnsCredentials(connectionId, credential.certificate(), credential.keyPair().getPrivate(), TOPIC);
    }

    /**
     * Purpose:
     * Asking for a connection's client.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     */
    @Nested
    @DisplayName("Asking for a connection's client")
    class ClientFor {

        @Test
        @DisplayName("The client speaks HTTP/2 with a connect timeout and never follows a redirect")
        void firstPush_buildsHttp2ClientWithoutRedirects() {
            // Arrange
            when(clock.instant()).thenReturn(NOW);

            // Act
            HttpClient httpClient = clientFor(credentialsOf(UUID.randomUUID(), PUSH_CERTIFICATE));

            // Assert
            assertThat(httpClient.version()).isEqualTo(HttpClient.Version.HTTP_2);
            assertThat(httpClient.followRedirects()).isEqualTo(HttpClient.Redirect.NEVER);
            assertThat(httpClient.connectTimeout()).isPresent();
        }

        @Test
        @DisplayName("The connection's client is reused while its certificate is unchanged")
        void sameCertificate_reusesTheClient() {
            // Arrange
            when(clock.instant()).thenReturn(NOW, NOW.plus(Duration.ofMinutes(5)));
            UUID connectionId = UUID.randomUUID();

            // Act: two pushes with the same certificate.
            HttpClient first = clientFor(credentialsOf(connectionId, PUSH_CERTIFICATE));
            HttpClient second = clientFor(credentialsOf(connectionId, PUSH_CERTIFICATE));

            // Assert
            assertThat(second).isSameAs(first);
        }

        @Test
        @DisplayName("A renewed certificate gets a new client and the old one is shut down")
        void renewedCertificate_replacesTheClient() throws Exception {
            // Arrange: the renewed certificate has another key.
            when(clock.instant()).thenReturn(NOW, NOW.plus(Duration.ofMinutes(5)));
            UUID connectionId = UUID.randomUUID();
            AppleCredentialTestData.Credential renewed =
                    AppleCredentialTestData.rsa(TOPIC, Instant.now().plus(365, ChronoUnit.DAYS));

            // Act
            HttpClient first = clientFor(credentialsOf(connectionId, PUSH_CERTIFICATE));
            HttpClient second = clientFor(credentialsOf(connectionId, renewed));

            // Assert
            assertThat(second).isNotSameAs(first);
            assertThat(isShutDown(first)).isTrue();
        }

        @Test
        @DisplayName("A connection that pushed nothing for over an hour loses its client at the next lookup")
        void idleConnection_isShutDownAtTheNextLookup() throws Exception {
            // Arrange: a connection pushes once, then another pushes 61 minutes later.
            when(clock.instant()).thenReturn(NOW, NOW.plus(Duration.ofMinutes(61)), NOW.plus(Duration.ofMinutes(62)));
            UUID idleConnection = UUID.randomUUID();
            HttpClient idleClient = clientFor(credentialsOf(idleConnection, PUSH_CERTIFICATE));

            // Act
            clientFor(credentialsOf(UUID.randomUUID(), PUSH_CERTIFICATE));
            HttpClient afterEviction = clientFor(credentialsOf(idleConnection, PUSH_CERTIFICATE));

            // Assert: the idle client was shut down and the connection got a new one.
            assertThat(isShutDown(idleClient)).isTrue();
            assertThat(afterEviction).isNotSameAs(idleClient);
        }
    }

    /**
     * Purpose:
     * Whether a client ended after it was shut down; a client with no push in flight ends at once.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param httpClient the client
     * @return true when the client ended
     */
    private static boolean isShutDown(HttpClient httpClient) throws InterruptedException {
        return httpClient.awaitTermination(Duration.ofSeconds(5));
    }
}
