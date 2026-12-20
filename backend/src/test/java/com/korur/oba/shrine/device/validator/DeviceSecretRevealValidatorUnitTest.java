package com.korur.oba.shrine.device.validator;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.when;

// 2. Third-party

// 3. Java SDK
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.dojo.exception.internal.business.NotFoundException;
import com.korur.oba.dojo.exception.internal.business.TooManyRequestsException;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.device.entity.DeviceFileVaultKey;
import com.korur.oba.shrine.device.exception.ExceptionDomainDeviceError;
import com.korur.oba.shrine.device.repository.DeviceFileVaultKeyRepository;

/**
 * The rules of a secret reveal: the organization's hourly budget of five and an escrowed key.
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("Secret reveal rules")
class DeviceSecretRevealValidatorUnitTest {

    private final UUID organizationId = UUID.randomUUID();
    private final UUID deviceId = UUID.randomUUID();

    @Mock
    private DeviceFileVaultKeyRepository deviceFileVaultKeyRepository;
    @Mock
    private LoggingService loggingService;

    private DeviceSecretRevealValidator validator;

    @BeforeEach
    void setUp() {
        validator = new DeviceSecretRevealValidator(deviceFileVaultKeyRepository, loggingService);
    }

    @Nested
    @DisplayName("ensureRevealBudgetLeft")
    class EnsureRevealBudgetLeft {

        @Test
        @DisplayName("Four reveals in the hour leave room for a fifth")
        void fourReveals_passes() {
            // Act and Assert
            assertThatCode(() -> validator.ensureRevealBudgetLeft(4)).doesNotThrowAnyException();
        }

        @Test
        @DisplayName("Five reveals in the hour refuse a sixth with 429")
        void fiveReveals_answersTooManyRequests() {
            // Act and Assert
            assertThatThrownBy(() -> validator.ensureRevealBudgetLeft(5)).isInstanceOf(TooManyRequestsException.class);
        }
    }

    @Nested
    @DisplayName("ensureFileVaultKeyEscrowed")
    class EnsureFileVaultKeyEscrowed {

        @Test
        @DisplayName("The device's current key is returned")
        void currentKey_isReturned() {
            // Arrange
            DeviceFileVaultKey key = DeviceFileVaultKey.builder().deviceId(deviceId).build();
            when(deviceFileVaultKeyRepository.findByDeviceIdAndOrganizationIdAndSupersededAtIsNull(deviceId,
                    organizationId)).thenReturn(Optional.of(key));

            // Act
            DeviceFileVaultKey found = validator.ensureFileVaultKeyEscrowed(organizationId, deviceId);

            // Assert
            assertThat(found).isSameAs(key);
        }

        @Test
        @DisplayName("A device without a current key answers 404 DEV_NOT_003")
        void noKey_answersNotFound() {
            // Arrange
            when(deviceFileVaultKeyRepository.findByDeviceIdAndOrganizationIdAndSupersededAtIsNull(deviceId,
                    organizationId)).thenReturn(Optional.empty());

            // Act and Assert
            assertThatThrownBy(() -> validator.ensureFileVaultKeyEscrowed(organizationId, deviceId))
                    .isInstanceOf(NotFoundException.class)
                    .hasFieldOrPropertyWithValue("errorCode",
                            ExceptionDomainDeviceError.NOT_FILEVAULT_KEY_FOUND.getCode());
        }
    }
}
