package com.korur.oba.connect.apple.validator;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.when;

// 3. Java SDK
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.connect.apple.entity.AppleConnection;
import com.korur.oba.connect.apple.exception.ExceptionDomainAppleError;
import com.korur.oba.connect.apple.repository.AppleConnectionRepository;
import com.korur.oba.dojo.exception.internal.business.NotFoundException;
import com.korur.oba.dojo.logging.service.LoggingService;

/**
 * Purpose:
 * Pins that another organization's Apple connection reads as missing.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-20
 * @updated 2026-12-20
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("Checking the rules of an Apple connection")
class AppleConnectionValidatorUnitTest {

    private final UUID organizationId = UUID.randomUUID();
    private final UUID connectionId = UUID.randomUUID();

    @Mock
    private AppleConnectionRepository appleConnectionRepository;

    @Mock
    private LoggingService loggingService;

    private AppleConnectionValidator validator;

    @BeforeEach
    void setUp() {
        validator = new AppleConnectionValidator(appleConnectionRepository, loggingService);
    }

    private AppleConnection aConnection() {
        return AppleConnection.builder().id(connectionId).organizationId(organizationId).build();
    }

    @Nested
    @DisplayName("ensureConnectionExists")
    class EnsureConnectionExists {

        @Test
        @DisplayName("The organization's connection is returned")
        void connectionOfTheOrganization_isReturned() {
            // Arrange: the organization has the connection.
            AppleConnection connection = aConnection();
            when(appleConnectionRepository.findByIdAndOrganizationId(connectionId, organizationId))
                    .thenReturn(Optional.of(connection));

            // Act: the connection is checked.
            AppleConnection found = validator.ensureConnectionExists(organizationId, connectionId);

            // Assert: it is the stored connection.
            assertThat(found).isSameAs(connection);
        }

        @Test
        @DisplayName("A connection of another organization is refused as not found")
        void connectionOfAnotherOrganization_isNotFound() {
            // Arrange: the organization has no connection with the id.
            when(appleConnectionRepository.findByIdAndOrganizationId(connectionId, organizationId))
                    .thenReturn(Optional.empty());

            // Act and Assert: the check answers APL_NOT_001.
            assertThatThrownBy(() -> validator.ensureConnectionExists(organizationId, connectionId))
                    .isInstanceOf(NotFoundException.class)
                    .hasFieldOrPropertyWithValue("errorCode",
                            ExceptionDomainAppleError.NOT_APPLE_CONNECTION_FOUND.getCode());
        }
    }
}
