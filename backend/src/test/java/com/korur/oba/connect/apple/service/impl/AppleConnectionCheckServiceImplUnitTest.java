package com.korur.oba.connect.apple.service.impl;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.invocation.Invocation;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mockingDetails;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

// 2. Third-party
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

// 3. Java SDK
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.connect.apple.abm.AbmTestData;
import com.korur.oba.connect.apple.abm.client.AbmClient;
import com.korur.oba.connect.apple.abm.dto.AbmServerToken;
import com.korur.oba.connect.apple.abm.dto.AbmSession;
import com.korur.oba.connect.apple.constant.service.AppleConnectionCheckServiceLogConstant;
import com.korur.oba.connect.apple.entity.AppleConnection;
import com.korur.oba.connect.apple.enums.AppleExpiringCredential;
import com.korur.oba.connect.apple.event.AppleCredentialEndingEvent;
import com.korur.oba.connect.apple.exception.ExceptionDomainAppleError;
import com.korur.oba.connect.apple.repository.AppleConnectionRepository;
import com.korur.oba.connect.apple.service.AppleConnectionService;
import com.korur.oba.dojo.exception.internal.infrastructure.BadGatewayException;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.dojo.security.service.AESEncryptionService;

/**
 * Purpose:
 * Pins the daily check of one Apple connection: Apple is asked once with the stored token before the
 * result is stored, an ended credential stores its own code without asking Apple, a credential ending
 * within 30 days is published after the result is stored, and no log line holds a token value.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-20
 * @updated 2026-12-20
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("Checking one Apple connection")
class AppleConnectionCheckServiceImplUnitTest {

    private static final Instant NOW = Instant.parse("2026-12-20T04:45:00Z");
    private static final Clock CLOCK = Clock.fixed(NOW, ZoneOffset.UTC);
    // A stand-in for AES output; the mocked encryption maps it to the token's JSON.
    private static final String STORED_TOKEN = "encrypted:server-token";

    private final UUID organizationId = UUID.randomUUID();
    private final UUID connectionId = UUID.randomUUID();
    private final ObjectMapper objectMapper = JsonMapper.builder().build();

    @Mock
    private AppleConnectionRepository appleConnectionRepository;

    @Mock
    private AppleConnectionService appleConnectionService;

    @Mock
    private AbmClient abmClient;

    @Mock
    private AESEncryptionService aesEncryptionService;

    @Mock
    private ApplicationEventPublisher applicationEventPublisher;

    @Mock
    private LoggingService loggingService;

    private AppleConnectionCheckServiceImpl service;

    @BeforeEach
    void setUp() {
        service = new AppleConnectionCheckServiceImpl(appleConnectionRepository, appleConnectionService, abmClient,
                aesEncryptionService, objectMapper, applicationEventPublisher, CLOCK, loggingService);
    }

    // A CONNECTED connection with a token and push certificate that end in 200 days.
    private AppleConnection aConnectedConnection() {
        return AppleConnection.builder()
                .id(connectionId)
                .organizationId(organizationId)
                .deviceCaNotAfter(NOW.plus(3650, ChronoUnit.DAYS))
                .profileSigningNotAfter(NOW.plus(1825, ChronoUnit.DAYS))
                .filevaultEscrowNotAfter(NOW.plus(3650, ChronoUnit.DAYS))
                .abmNotAfter(NOW.plus(1825, ChronoUnit.DAYS))
                .abmServerTokenEncrypted(STORED_TOKEN)
                .abmTokenNotAfter(NOW.plus(200, ChronoUnit.DAYS))
                .apnsCertificateNotAfter(NOW.plus(200, ChronoUnit.DAYS))
                .build();
    }

    private void storedRowIs(AppleConnection connection) {
        when(appleConnectionRepository.findById(connectionId)).thenReturn(Optional.of(connection));
    }

    // The locked read of recordCheckResult finds the given row and returns it as stored.
    private void resultStoredOn(AppleConnection stored, String accountCallError) {
        when(appleConnectionService.recordCheckResult(organizationId, connectionId, STORED_TOKEN, accountCallError))
                .thenReturn(Optional.of(stored));
    }

    // The stored token decrypts to the JSON the upload stored.
    private void storedTokenReads() {
        when(aesEncryptionService.decrypt(STORED_TOKEN))
                .thenReturn(objectMapper.writeValueAsString(AbmTestData.serverToken()));
    }

    private void appleAcceptsTheToken() {
        AbmSession session = new AbmSession(AbmTestData.serverToken(), AbmTestData.SESSION_VALUE);
        when(abmClient.openSession(any(AbmServerToken.class))).thenReturn(session);
    }

    @Nested
    @DisplayName("checkConnection")
    class CheckConnection {

        @Test
        @DisplayName("A token Apple accepts stores a clean result and publishes nothing")
        void appleAcceptsTheToken_storesCleanResult() {
            // Arrange: a healthy connection whose token Apple accepts.
            storedRowIs(aConnectedConnection());
            storedTokenReads();
            appleAcceptsTheToken();

            // Act: the daily check.
            service.checkConnection(connectionId);

            // Assert: Apple was asked with the stored token's values and the account was read.
            ArgumentCaptor<AbmServerToken> token = ArgumentCaptor.forClass(AbmServerToken.class);
            verify(abmClient).openSession(token.capture());
            assertThat(token.getValue().accessToken()).isEqualTo(AbmTestData.ACCESS_TOKEN);
            verify(abmClient).fetchAccount(any(AbmSession.class));
            // Assert: a clean result for the token used, and no ending credential.
            verify(appleConnectionService).recordCheckResult(organizationId, connectionId, STORED_TOKEN, null);
            verifyNoInteractions(applicationEventPublisher);
        }

        @Test
        @DisplayName("Apple's refusal is stored as Oba's error code")
        void appleRefusesTheToken_storesTheCode() {
            // Arrange: Apple refuses the session.
            storedRowIs(aConnectedConnection());
            storedTokenReads();
            when(abmClient.openSession(any(AbmServerToken.class)))
                    .thenThrow(new BadGatewayException(ExceptionDomainAppleError.UPS_APPLE_REFUSED));

            // Act: the daily check.
            service.checkConnection(connectionId);

            // Assert: APL_UPS_002 is stored for the token used.
            verify(appleConnectionService).recordCheckResult(organizationId, connectionId, STORED_TOKEN,
                    "APL_UPS_002");
        }

        @Test
        @DisplayName("A stored token that no longer reads is stored as APL_INT_001, without Apple being asked")
        void storedTokenUnreadable_storesInternalCode() {
            // Arrange: the stored value decrypts to something that is not the token's JSON.
            storedRowIs(aConnectedConnection());
            when(aesEncryptionService.decrypt(STORED_TOKEN)).thenReturn("{not json");

            // Act: the daily check.
            service.checkConnection(connectionId);

            // Assert: APL_INT_001 is stored and Apple was not asked.
            verify(appleConnectionService).recordCheckResult(organizationId, connectionId, STORED_TOKEN,
                    "APL_INT_001");
            verifyNoInteractions(abmClient);
        }

        @Test
        @DisplayName("A stored token that no longer decrypts is stored as APL_INT_001 and ending credentials are"
                + " still published")
        void storedTokenNotDecryptable_storesInternalCodeAndPublishes() {
            // Arrange: the token ends in 20 days and its stored value no longer decrypts.
            AppleConnection connection = aConnectedConnection();
            Instant ending = NOW.plus(20, ChronoUnit.DAYS);
            connection.setAbmTokenNotAfter(ending);
            storedRowIs(connection);
            when(aesEncryptionService.decrypt(STORED_TOKEN))
                    .thenThrow(new RuntimeException("plain-text-that-must-never-be-printed"));
            resultStoredOn(connection, "APL_INT_001");

            // Act: the daily check.
            service.checkConnection(connectionId);

            // Assert: APL_INT_001 is stored and Apple was not asked.
            verify(appleConnectionService).recordCheckResult(organizationId, connectionId, STORED_TOKEN,
                    "APL_INT_001");
            verifyNoInteractions(abmClient);
            // Assert: the ending token is still published.
            verify(applicationEventPublisher).publishEvent(new AppleCredentialEndingEvent(organizationId,
                    connectionId, AppleExpiringCredential.ABM_TOKEN, ending));
            // Assert: the failure is logged at ERROR with the exception's class, never its message.
            verify(loggingService).error(any(LogPrefix.class), eq(LogLayer.SERVICE),
                    eq(AppleConnectionCheckServiceLogConstant.STORED_TOKEN_UNREADABLE), eq(connectionId),
                    eq("RuntimeException"));
            for (Invocation invocation : mockingDetails(loggingService).getInvocations()) {
                for (Object argument : invocation.getArguments()) {
                    assertThat(String.valueOf(argument)).doesNotContain("plain-text-that-must-never-be-printed");
                }
            }
        }

        @Test
        @DisplayName("A credential renewed while Apple was asked is judged on the stored row and not published")
        void credentialRenewedDuringCheck_isNotPublished() {
            // Arrange: the read before the call holds a token ending in 20 days.
            AppleConnection connection = aConnectedConnection();
            connection.setAbmTokenNotAfter(NOW.plus(20, ChronoUnit.DAYS));
            storedRowIs(connection);
            storedTokenReads();
            appleAcceptsTheToken();
            // Arrange: the stored row holds the renewed token, ending in a year.
            AppleConnection renewed = aConnectedConnection();
            renewed.setAbmTokenNotAfter(NOW.plus(365, ChronoUnit.DAYS));
            resultStoredOn(renewed, null);

            // Act: the daily check.
            service.checkConnection(connectionId);

            // Assert: nothing is published.
            verifyNoInteractions(applicationEventPublisher);
        }

        @Test
        @DisplayName("An ended credential stores the result without asking Apple and is published")
        void credentialEnded_skipsAppleAndIsPublished() {
            // Arrange: the push certificate ended yesterday.
            AppleConnection connection = aConnectedConnection();
            Instant ended = NOW.minus(1, ChronoUnit.DAYS);
            connection.setApnsCertificateNotAfter(ended);
            storedRowIs(connection);
            resultStoredOn(connection, null);

            // Act: the daily check.
            service.checkConnection(connectionId);

            // Assert: Apple was not asked and the result was stored without an account error.
            verifyNoInteractions(abmClient, aesEncryptionService);
            verify(appleConnectionService).recordCheckResult(organizationId, connectionId, STORED_TOKEN, null);
            // Assert: exactly the push certificate is published, with its end.
            verify(applicationEventPublisher).publishEvent(new AppleCredentialEndingEvent(organizationId,
                    connectionId, AppleExpiringCredential.APNS_CERTIFICATE, ended));
            verify(applicationEventPublisher).publishEvent(any(Object.class));
        }

        @Test
        @DisplayName("A credential ending within 30 days is published after the result is stored")
        void credentialEndingSoon_isPublishedAfterStoring() {
            // Arrange: the token ends in 20 days, everything else much later.
            AppleConnection connection = aConnectedConnection();
            Instant ending = NOW.plus(20, ChronoUnit.DAYS);
            connection.setAbmTokenNotAfter(ending);
            storedRowIs(connection);
            storedTokenReads();
            appleAcceptsTheToken();
            resultStoredOn(connection, null);

            // Act: the daily check.
            service.checkConnection(connectionId);

            // Assert: the result is stored first, then the token is published.
            InOrder order = inOrder(appleConnectionService, applicationEventPublisher);
            order.verify(appleConnectionService).recordCheckResult(organizationId, connectionId, STORED_TOKEN, null);
            order.verify(applicationEventPublisher).publishEvent(new AppleCredentialEndingEvent(organizationId,
                    connectionId, AppleExpiringCredential.ABM_TOKEN, ending));
        }

        @Test
        @DisplayName("A connection without a token yet is not sent to Apple")
        void noTokenYet_skipsApple() {
            // Arrange: a new connection with only its generated pairs.
            AppleConnection connection = aConnectedConnection();
            connection.setAbmServerTokenEncrypted(null);
            connection.setApnsCertificateNotAfter(null);
            storedRowIs(connection);

            // Act: the daily check.
            service.checkConnection(connectionId);

            // Assert: no call to Apple, a clean result with no token.
            verifyNoInteractions(abmClient);
            verify(appleConnectionService).recordCheckResult(organizationId, connectionId, null, null);
        }

        @Test
        @DisplayName("A connection deleted since the run listed it is skipped")
        void connectionGone_isSkipped() {
            // Arrange: the row no longer exists.
            when(appleConnectionRepository.findById(connectionId)).thenReturn(Optional.empty());

            // Act: the daily check.
            service.checkConnection(connectionId);

            // Assert: nothing is called or stored.
            verifyNoInteractions(abmClient, applicationEventPublisher, appleConnectionService);
        }

        @Test
        @DisplayName("No log line names a value of the token")
        void check_logsNoTokenValue() {
            // Arrange: a healthy connection whose token Apple accepts.
            storedRowIs(aConnectedConnection());
            storedTokenReads();
            appleAcceptsTheToken();

            // Act: the daily check.
            service.checkConnection(connectionId);

            // Assert: no argument of any log call holds a value of the token or the session.
            for (Invocation invocation : mockingDetails(loggingService).getInvocations()) {
                for (Object argument : invocation.getArguments()) {
                    assertThat(String.valueOf(argument)).doesNotContain(AbmTestData.CONSUMER_KEY,
                            AbmTestData.CONSUMER_SECRET, AbmTestData.ACCESS_TOKEN, AbmTestData.ACCESS_SECRET,
                            AbmTestData.SESSION_VALUE);
                }
            }
        }
    }
}
