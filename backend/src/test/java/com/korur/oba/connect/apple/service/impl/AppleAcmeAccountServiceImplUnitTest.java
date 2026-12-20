package com.korur.oba.connect.apple.service.impl;

// 2. Third-party
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

// 3. Java SDK
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.connect.apple.entity.AppleAcmeAccount;
import com.korur.oba.connect.apple.repository.AppleAcmeAccountRepository;
import com.korur.oba.dojo.logging.service.LoggingService;

import static org.assertj.core.api.Assertions.assertThat;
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

    private AppleAcmeAccountServiceImpl service;

    @BeforeEach
    void setUp() {
        service = new AppleAcmeAccountServiceImpl(appleAcmeAccountRepository, new LoggingService());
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
}
