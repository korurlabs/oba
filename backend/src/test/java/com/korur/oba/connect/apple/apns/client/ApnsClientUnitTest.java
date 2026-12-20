package com.korur.oba.connect.apple.apns.client;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.ArgumentMatchers;
import org.mockito.Mock;
import org.mockito.Mockito;
import org.mockito.invocation.Invocation;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

// 3. Java SDK
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HexFormat;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Flow;
import javax.net.ssl.SSLContext;

// 4. Internal
import com.korur.oba.connect.apple.apns.dto.ApnsCredentials;
import com.korur.oba.connect.apple.apns.enums.ApnsPushOutcome;
import com.korur.oba.connect.apple.fixture.AppleCredentialTestData;
import com.korur.oba.dojo.logging.service.LoggingService;

/**
 * Purpose:
 * Pins what an MDM push sends to Apple and how Apple's answer is read, against a stubbed HTTP/2 client.
 *
 * Bigger picture:
 * A wrong header or payload means a Mac that never wakes for a lock or an erase; a misread answer means
 * a valid token cleared, a certificate failure missed, or a busy service hammered. The certificate and
 * key are generated per run, and the token and push magic are random, so no test holds a credential.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-20
 * @updated 2026-12-20
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("Pushing a Mac through APNs")
class ApnsClientUnitTest {

    private static final String TOPIC = "com.apple.mgmt.External.test-topic";
    private static final AppleCredentialTestData.Credential PUSH_CERTIFICATE =
            AppleCredentialTestData.rsa(TOPIC, Instant.now().plus(30, ChronoUnit.DAYS));

    // The connection that pushes.
    private final UUID connectionId = UUID.randomUUID();

    // The Mac's device token in hex and the magic it expects, fresh per test.
    private String hexToken;
    private String pushMagic;

    // Builds the HTTP/2 client; answers the stubbed one.
    @Mock
    private ApnsHttpClientFactory apnsHttpClientFactory;

    // Stands in for APNs.
    @Mock
    private HttpClient httpClient;

    // Takes the logs; tests check that no token or magic reaches them.
    @Mock
    private LoggingService loggingService;

    // The client under test.
    private ApnsClient apnsClient;

    /**
     * Purpose:
     * Builds the client and a random token and magic.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     */
    @BeforeEach
    void setUp() {
        apnsClient = new ApnsClient(apnsHttpClientFactory, loggingService);
        byte[] tokenBytes = new byte[32];
        new SecureRandom().nextBytes(tokenBytes);
        hexToken = HexFormat.of().formatHex(tokenBytes);
        pushMagic = UUID.randomUUID().toString().toUpperCase();
    }

    /**
     * Purpose:
     * The credentials of the connection with the given certificate.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param credential the certificate and its key
     * @return the credentials
     */
    private ApnsCredentials credentialsOf(AppleCredentialTestData.Credential credential) {
        return new ApnsCredentials(connectionId, credential.certificate(), credential.keyPair().getPrivate(), TOPIC);
    }

    /**
     * Purpose:
     * Arranges APNs to give the answers in order, one per attempt.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param answers the answers, each a status and a body
     */
    @SuppressWarnings("unchecked")
    private void apnsAnswers(Object... answers) throws IOException, InterruptedException {
        when(apnsHttpClientFactory.create(any(SSLContext.class))).thenReturn(httpClient);
        List<HttpResponse<String>> responses = new ArrayList<>();
        for (int index = 0; index < answers.length; index += 2) {
            HttpResponse<String> response = mock(HttpResponse.class);
            when(response.statusCode()).thenReturn((Integer) answers[index]);
            when(response.body()).thenReturn((String) answers[index + 1]);
            responses.add(response);
        }
        HttpResponse<String> first = responses.getFirst();
        HttpResponse<String>[] rest = responses.subList(1, responses.size()).toArray(new HttpResponse[0]);
        when(httpClient.send(any(HttpRequest.class), ArgumentMatchers.<HttpResponse.BodyHandler<String>>any()))
                .thenReturn(first, rest);
    }

    /**
     * Purpose:
     * The request APNs received, or the only one when it received one.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     * @return the last request sent
     */
    private HttpRequest sentRequest() throws IOException, InterruptedException {
        ArgumentCaptor<HttpRequest> request = ArgumentCaptor.forClass(HttpRequest.class);
        verify(httpClient, Mockito.atLeastOnce()).send(request.capture(),
                ArgumentMatchers.<HttpResponse.BodyHandler<String>>any());
        return request.getValue();
    }

    /**
     * Purpose:
     * The body of a request, as APNs would read it.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param request the request
     * @return the body as text
     */
    private static String bodyOf(HttpRequest request) {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        request.bodyPublisher().orElseThrow().subscribe(new Flow.Subscriber<ByteBuffer>() {
            @Override
            public void onSubscribe(Flow.Subscription subscription) {
                subscription.request(Long.MAX_VALUE);
            }

            @Override
            public void onNext(ByteBuffer item) {
                byte[] chunk = new byte[item.remaining()];
                item.get(chunk);
                bytes.write(chunk, 0, chunk.length);
            }

            @Override
            public void onError(Throwable throwable) {
                throw new IllegalStateException(throwable);
            }

            @Override
            public void onComplete() {
                // The string publisher completes synchronously; the bytes are complete here.
            }
        });
        return bytes.toString(StandardCharsets.UTF_8);
    }

    /**
     * Purpose:
     * Every argument passed to the logging service, as text.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     * @return the arguments of every log call
     */
    private List<String> loggedArguments() {
        List<String> loggedArguments = new ArrayList<>();
        for (Invocation invocation : Mockito.mockingDetails(loggingService).getInvocations()) {
            for (Object argument : invocation.getArguments()) {
                loggedArguments.add(String.valueOf(argument));
            }
        }
        return loggedArguments;
    }

    /**
     * Purpose:
     * Pushing one Mac.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     */
    @Nested
    @DisplayName("Pushing a Mac")
    class Push {

        @Test
        @DisplayName("The push goes to the token's device URL with the topic, the mdm type, priority 10 and only the magic")
        void acceptedPush_sendsMdmPushToTheDevice() throws Exception {
            // Arrange: APNs takes the push.
            apnsAnswers(200, "");

            // Act
            ApnsPushOutcome outcome = apnsClient.push(credentialsOf(PUSH_CERTIFICATE), hexToken, pushMagic);

            // Assert
            assertThat(outcome).isEqualTo(ApnsPushOutcome.DELIVERED);
            HttpRequest request = sentRequest();
            assertThat(request.uri().toString()).isEqualTo("https://api.push.apple.com:443/3/device/" + hexToken);
            assertThat(request.method()).isEqualTo("POST");
            assertThat(request.headers().firstValue("apns-topic")).contains(TOPIC);
            assertThat(request.headers().firstValue("apns-push-type")).contains("mdm");
            assertThat(request.headers().firstValue("apns-priority")).contains("10");
            assertThat(request.timeout()).isPresent();
            assertThat(bodyOf(request)).isEqualTo("{\"mdm\":\"" + pushMagic + "\"}");
        }

        @Test
        @DisplayName("A token kept as base64 is sent in hex")
        void base64Token_isSentInHex() throws Exception {
            // Arrange: the token as the Mac sent it in its plist; APNs takes the push.
            String base64Token = Base64.getEncoder().encodeToString(HexFormat.of().parseHex(hexToken));
            apnsAnswers(200, "");

            // Act
            apnsClient.push(credentialsOf(PUSH_CERTIFICATE), base64Token, pushMagic);

            // Assert: the URL names the token in hex.
            assertThat(sentRequest().uri().getPath()).isEqualTo("/3/device/" + hexToken);
        }

        @Test
        @DisplayName("410 Unregistered rejects the token")
        void unregistered_rejectsTheToken() throws Exception {
            // Arrange
            apnsAnswers(410, "{\"reason\":\"Unregistered\",\"timestamp\":1766217600000}");

            // Act and Assert
            assertThat(apnsClient.push(credentialsOf(PUSH_CERTIFICATE), hexToken, pushMagic))
                    .isEqualTo(ApnsPushOutcome.TOKEN_REJECTED);
        }

        @Test
        @DisplayName("400 BadDeviceToken rejects the token")
        void badDeviceToken_rejectsTheToken() throws Exception {
            // Arrange
            apnsAnswers(400, "{\"reason\":\"BadDeviceToken\"}");

            // Act and Assert
            assertThat(apnsClient.push(credentialsOf(PUSH_CERTIFICATE), hexToken, pushMagic))
                    .isEqualTo(ApnsPushOutcome.TOKEN_REJECTED);
        }

        @Test
        @DisplayName("403 BadCertificate rejects the certificate without a retry")
        void badCertificate_rejectsTheCertificate() throws Exception {
            // Arrange
            apnsAnswers(403, "{\"reason\":\"BadCertificate\"}");

            // Act
            ApnsPushOutcome outcome = apnsClient.push(credentialsOf(PUSH_CERTIFICATE), hexToken, pushMagic);

            // Assert
            assertThat(outcome).isEqualTo(ApnsPushOutcome.CERTIFICATE_REJECTED);
            verify(httpClient, times(1)).send(any(HttpRequest.class),
                    ArgumentMatchers.<HttpResponse.BodyHandler<String>>any());
        }

        @Test
        @DisplayName("An expired certificate is rejected without contacting Apple")
        void expiredCertificate_isRejectedWithoutACall() throws Exception {
            // Arrange: a certificate that ended yesterday.
            AppleCredentialTestData.Credential expired =
                    AppleCredentialTestData.rsa(TOPIC, Instant.now().minus(1, ChronoUnit.DAYS));

            // Act
            ApnsPushOutcome outcome = apnsClient.push(credentialsOf(expired), hexToken, pushMagic);

            // Assert
            assertThat(outcome).isEqualTo(ApnsPushOutcome.CERTIFICATE_REJECTED);
            verify(apnsHttpClientFactory, never()).create(any(SSLContext.class));
        }

        @Test
        @DisplayName("Another refusal, such as 400 BadTopic, is not retried")
        void otherRefusal_isRefusedWithoutARetry() throws Exception {
            // Arrange
            apnsAnswers(400, "{\"reason\":\"BadTopic\"}");

            // Act
            ApnsPushOutcome outcome = apnsClient.push(credentialsOf(PUSH_CERTIFICATE), hexToken, pushMagic);

            // Assert
            assertThat(outcome).isEqualTo(ApnsPushOutcome.REFUSED);
            verify(httpClient, times(1)).send(any(HttpRequest.class),
                    ArgumentMatchers.<HttpResponse.BodyHandler<String>>any());
        }

        @Test
        @DisplayName("A busy service is retried and the push delivered once it answers")
        void serviceUnavailableOnce_isRetriedAndDelivered() throws Exception {
            // Arrange: APNs is unavailable, then takes the push.
            apnsAnswers(503, "{\"reason\":\"ServiceUnavailable\"}", 200, "");

            // Act
            ApnsPushOutcome outcome = apnsClient.push(credentialsOf(PUSH_CERTIFICATE), hexToken, pushMagic);

            // Assert
            assertThat(outcome).isEqualTo(ApnsPushOutcome.DELIVERED);
            verify(httpClient, times(2)).send(any(HttpRequest.class),
                    ArgumentMatchers.<HttpResponse.BodyHandler<String>>any());
        }

        @Test
        @DisplayName("Too many requests on every attempt ends unavailable after three attempts")
        void tooManyRequestsEveryTime_isUnavailableAfterThreeAttempts() throws Exception {
            // Arrange
            apnsAnswers(429, "{\"reason\":\"TooManyRequests\"}");

            // Act
            ApnsPushOutcome outcome = apnsClient.push(credentialsOf(PUSH_CERTIFICATE), hexToken, pushMagic);

            // Assert
            assertThat(outcome).isEqualTo(ApnsPushOutcome.UNAVAILABLE);
            verify(httpClient, times(3)).send(any(HttpRequest.class),
                    ArgumentMatchers.<HttpResponse.BodyHandler<String>>any());
        }

        @Test
        @DisplayName("A network failure on every attempt ends unavailable")
        void networkFailureEveryTime_isUnavailable() throws Exception {
            // Arrange: the connection to APNs fails each time.
            when(apnsHttpClientFactory.create(any(SSLContext.class))).thenReturn(httpClient);
            when(httpClient.send(any(HttpRequest.class), ArgumentMatchers.<HttpResponse.BodyHandler<String>>any()))
                    .thenThrow(new IOException("connection reset"));

            // Act
            ApnsPushOutcome outcome = apnsClient.push(credentialsOf(PUSH_CERTIFICATE), hexToken, pushMagic);

            // Assert
            assertThat(outcome).isEqualTo(ApnsPushOutcome.UNAVAILABLE);
            verify(httpClient, times(3)).send(any(HttpRequest.class),
                    ArgumentMatchers.<HttpResponse.BodyHandler<String>>any());
        }

        @Test
        @DisplayName("The connection's client is reused while its certificate is unchanged")
        void sameCertificate_reusesTheClient() throws Exception {
            // Arrange
            apnsAnswers(200, "", 200, "");

            // Act: two pushes with the same certificate.
            apnsClient.push(credentialsOf(PUSH_CERTIFICATE), hexToken, pushMagic);
            apnsClient.push(credentialsOf(PUSH_CERTIFICATE), hexToken, pushMagic);

            // Assert: one client was built.
            verify(apnsHttpClientFactory, times(1)).create(any(SSLContext.class));
        }

        @Test
        @DisplayName("A renewed certificate gets a new client and the old one is shut down")
        void renewedCertificate_replacesTheClient() throws Exception {
            // Arrange: APNs takes both pushes; the renewed certificate has another key.
            apnsAnswers(200, "", 200, "");
            AppleCredentialTestData.Credential renewed =
                    AppleCredentialTestData.rsa(TOPIC, Instant.now().plus(365, ChronoUnit.DAYS));

            // Act
            apnsClient.push(credentialsOf(PUSH_CERTIFICATE), hexToken, pushMagic);
            apnsClient.push(credentialsOf(renewed), hexToken, pushMagic);

            // Assert
            verify(apnsHttpClientFactory, times(2)).create(any(SSLContext.class));
            verify(httpClient).shutdown();
        }

        @Test
        @DisplayName("No log line holds the token or the push magic")
        void tokenAndMagic_areNeverLogged() throws Exception {
            // Arrange: a failed attempt, then a delivered push, so every log path runs.
            apnsAnswers(500, "{\"reason\":\"InternalServerError\"}", 200, "");

            // Act
            apnsClient.push(credentialsOf(PUSH_CERTIFICATE), hexToken, pushMagic);

            // Assert: the logs show at most the token's first six characters.
            List<String> loggedArguments = loggedArguments();
            assertThat(loggedArguments).isNotEmpty().contains(hexToken.substring(0, 6) + "...");
            for (String loggedArgument : loggedArguments) {
                assertThat(loggedArgument).doesNotContain(hexToken).doesNotContain(pushMagic);
            }
        }
    }
}
