package com.korur.oba.connect.apple.service.impl;

// 1. Framework-level
import org.springframework.dao.DataIntegrityViolationException;

// 2. Third-party
import org.hibernate.exception.ConstraintViolationException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

// 3. Java SDK
import java.sql.SQLException;
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.connect.apple.constant.AppleAcmeConstant;
import com.korur.oba.connect.apple.dto.AppleAcmeAccountRegistration;
import com.korur.oba.connect.apple.dto.UlakAcmePrincipal;
import com.korur.oba.connect.apple.dto.request.AppleAcmeNewAccountRequest;
import com.korur.oba.connect.apple.entity.AppleAcmeAccount;
import com.korur.oba.connect.apple.exception.ExceptionDomainAppleError;
import com.korur.oba.connect.apple.fixture.AppleAcmeJwsTestData;
import com.korur.oba.connect.apple.helper.AppleAcmePayloadHelper;
import com.korur.oba.connect.apple.validator.AppleAcmeRequestValidator;
import com.korur.oba.connect.apple.repository.AppleAcmeAccountRepository;
import com.korur.oba.dojo.exception.internal.infrastructure.InternalServerErrorException;
import com.korur.oba.dojo.logging.service.LoggingService;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Purpose:
 * Reading the ACME accounts of a connection.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-20
 * @updated 2026-12-20
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("Apple ACME accounts")
class AppleAcmeAccountServiceImplUnitTest {

    private final UUID connectionId = UUID.randomUUID();
    private final UUID accountId = UUID.randomUUID();

    @Mock
    private AppleAcmeAccountRepository appleAcmeAccountRepository;

    @Mock
    private AppleAcmePayloadHelper appleAcmePayloadHelper;

    @Mock
    private AppleAcmeRequestValidator appleAcmeRequestValidator;

    private AppleAcmeAccountServiceImpl service;

    @BeforeEach
    void setUp() {
        service = new AppleAcmeAccountServiceImpl(appleAcmeAccountRepository, appleAcmePayloadHelper,
                appleAcmeRequestValidator, new LoggingService());
    }

    @Nested
    @DisplayName("Finding an account key")
    class FindAccountKey {

        @Test
        @DisplayName("An account of the connection hands out its public key")
        void accountOfConnection_returnsKey() {
            // Arrange
            AppleAcmeAccount account = AppleAcmeAccount.builder().publicJwk("{\"kty\":\"EC\"}").build();
            when(appleAcmeAccountRepository.findByIdAndConnectionId(accountId, connectionId))
                    .thenReturn(Optional.of(account));

            // Act
            Optional<String> key = service.findAccountKey(connectionId, accountId);

            // Assert
            assertThat(key).contains("{\"kty\":\"EC\"}");
        }

        @Test
        @DisplayName("An account of another connection is not found")
        void accountOfOtherConnection_isEmpty() {
            // Arrange
            when(appleAcmeAccountRepository.findByIdAndConnectionId(accountId, connectionId))
                    .thenReturn(Optional.empty());

            // Act
            Optional<String> key = service.findAccountKey(connectionId, accountId);

            // Assert
            assertThat(key).isEmpty();
        }
    }

    @Nested
    @DisplayName("Registering an account")
    class RegisterAccount {

        private final UUID organizationId = UUID.randomUUID();
        private final String publicKey = AppleAcmeJwsTestData.anEcKey().toPublicJWK().toJSONString();
        private final UlakAcmePrincipal principal =
                new UlakAcmePrincipal(organizationId, connectionId, null, publicKey, "{}");
        private final AppleAcmeNewAccountRequest request = new AppleAcmeNewAccountRequest(null);

        @Test
        @DisplayName("A new key is stored on the path connection and its organization")
        void newKey_isStored() {
            // Arrange
            when(appleAcmePayloadHelper.readPayload("{}", AppleAcmeNewAccountRequest.class)).thenReturn(request);
            when(appleAcmeAccountRepository.findByConnectionIdAndJwkThumbprint(eq(connectionId), anyString()))
                    .thenReturn(Optional.empty());
            when(appleAcmeAccountRepository.saveAndFlush(any(AppleAcmeAccount.class))).thenAnswer(invocation -> {
                AppleAcmeAccount saved = invocation.getArgument(0);
                saved.setId(accountId);
                return saved;
            });

            // Act
            AppleAcmeAccountRegistration registration = service.registerAccount(principal);

            // Assert
            assertThat(registration).isEqualTo(new AppleAcmeAccountRegistration(accountId, true));
            ArgumentCaptor<AppleAcmeAccount> captor = ArgumentCaptor.forClass(AppleAcmeAccount.class);
            verify(appleAcmeAccountRepository).saveAndFlush(captor.capture());
            assertThat(captor.getValue().getOrganizationId()).isEqualTo(organizationId);
            assertThat(captor.getValue().getConnectionId()).isEqualTo(connectionId);
            assertThat(captor.getValue().getPublicJwk()).isEqualTo(publicKey);
            assertThat(captor.getValue().getJwkThumbprint()).hasSize(43);
        }

        @Test
        @DisplayName("A known key answers its existing account and stores nothing")
        void knownKey_answersExisting() {
            // Arrange
            AppleAcmeAccount existing = AppleAcmeAccount.builder().id(accountId).build();
            when(appleAcmePayloadHelper.readPayload("{}", AppleAcmeNewAccountRequest.class)).thenReturn(request);
            when(appleAcmeAccountRepository.findByConnectionIdAndJwkThumbprint(eq(connectionId), anyString()))
                    .thenReturn(Optional.of(existing));

            // Act
            AppleAcmeAccountRegistration registration = service.registerAccount(principal);

            // Assert
            assertThat(registration).isEqualTo(new AppleAcmeAccountRegistration(accountId, false));
            verify(appleAcmeAccountRepository, never()).saveAndFlush(any());
            verify(appleAcmeRequestValidator).ensureAccountMayBeCreated(connectionId, request, Optional.of(existing));
        }

        @Test
        @DisplayName("An account key that does not read is a server fault with an internal code, and nothing is stored")
        void unreadableKey_failsInternally() {
            // Arrange
            UlakAcmePrincipal unreadable = new UlakAcmePrincipal(organizationId, connectionId, null, "not-a-jwk", "{}");
            when(appleAcmePayloadHelper.readPayload("{}", AppleAcmeNewAccountRequest.class)).thenReturn(request);

            // Act
            InternalServerErrorException failure = assertThrows(InternalServerErrorException.class,
                    () -> service.registerAccount(unreadable));

            // Assert
            assertThat(failure.getErrorCode())
                    .isEqualTo(ExceptionDomainAppleError.INT_APPLE_ACME_ACCOUNT_KEY_UNREADABLE.getCode());
            verify(appleAcmeAccountRepository, never()).saveAndFlush(any());
        }

        @Test
        @DisplayName("A concurrent request that stored the same key first answers its account with 200")
        void raceOnSameKey_answersWinner() {
            // Arrange
            AppleAcmeAccount winner = AppleAcmeAccount.builder().id(accountId).build();
            when(appleAcmePayloadHelper.readPayload("{}", AppleAcmeNewAccountRequest.class)).thenReturn(request);
            when(appleAcmeAccountRepository.findByConnectionIdAndJwkThumbprint(eq(connectionId), anyString()))
                    .thenReturn(Optional.empty())
                    .thenReturn(Optional.of(winner));
            when(appleAcmeAccountRepository.saveAndFlush(any(AppleAcmeAccount.class)))
                    .thenThrow(violationOf(AppleAcmeConstant.ACCOUNT_KEY_UNIQUE_CONSTRAINT));

            // Act
            AppleAcmeAccountRegistration registration = service.registerAccount(principal);

            // Assert
            assertThat(registration).isEqualTo(new AppleAcmeAccountRegistration(accountId, false));
        }

        @Test
        @DisplayName("Any other integrity failure is not taken for a lost race")
        void otherViolation_propagates() {
            // Arrange
            when(appleAcmePayloadHelper.readPayload("{}", AppleAcmeNewAccountRequest.class)).thenReturn(request);
            when(appleAcmeAccountRepository.findByConnectionIdAndJwkThumbprint(eq(connectionId), anyString()))
                    .thenReturn(Optional.empty());
            when(appleAcmeAccountRepository.saveAndFlush(any(AppleAcmeAccount.class)))
                    .thenThrow(violationOf("apple_acme_accounts_organization_id_fk"));

            // Act and Assert
            assertThatThrownBy(() -> service.registerAccount(principal))
                    .isInstanceOf(DataIntegrityViolationException.class);
        }

        private DataIntegrityViolationException violationOf(String constraint) {
            return new DataIntegrityViolationException("duplicate",
                    new ConstraintViolationException("duplicate", new SQLException("duplicate"), constraint));
        }
    }
}
