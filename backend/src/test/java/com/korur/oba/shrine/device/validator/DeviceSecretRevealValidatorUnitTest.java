package com.korur.oba.shrine.device.validator;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

// 2. Third-party

// 3. Java SDK
import java.util.List;
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.connect.apple.exception.ExceptionDomainAppleError;
import com.korur.oba.dojo.exception.internal.business.NotFoundException;
import com.korur.oba.dojo.exception.internal.business.TooManyRequestsException;
import com.korur.oba.dojo.exception.internal.infrastructure.InternalServerErrorException;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.device.entity.DeviceFileVaultKey;
import com.korur.oba.shrine.device.exception.ExceptionDomainDeviceError;
import com.korur.oba.shrine.device.repository.DeviceFileVaultKeyRepository;

/**
 * The rules of a secret reveal: the organization's hourly budget of five, an escrowed key and a
 * well-formed opened key.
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
            when(deviceFileVaultKeyRepository.findDevicesWithUsableKey(organizationId, List.of(deviceId)))
                    .thenReturn(List.of(deviceId));

            // Act
            DeviceFileVaultKey found = validator.ensureFileVaultKeyEscrowed(organizationId, deviceId);

            // Assert
            assertThat(found).isSameAs(key);
        }

        @Test
        @DisplayName("A current key escrowed before the Mac enrolled anew answers 404 DEV_NOT_003")
        void keyFromBeforeFreshEnrollment_answersNotFound() {
            // Arrange: the Mac has a current key, but it predates the Mac's latest enrollment chain.
            when(deviceFileVaultKeyRepository.findByDeviceIdAndOrganizationIdAndSupersededAtIsNull(deviceId,
                    organizationId)).thenReturn(Optional.of(DeviceFileVaultKey.builder().deviceId(deviceId).build()));
            when(deviceFileVaultKeyRepository.findDevicesWithUsableKey(organizationId, List.of(deviceId)))
                    .thenReturn(List.of());

            // Act and Assert: the old key is not revealed, since it may not unlock the disk any more.
            assertThatThrownBy(() -> validator.ensureFileVaultKeyEscrowed(organizationId, deviceId))
                    .isInstanceOf(NotFoundException.class)
                    .hasFieldOrPropertyWithValue("errorCode",
                            ExceptionDomainDeviceError.NOT_FILEVAULT_KEY_FOUND.getCode());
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

    @Nested
    @DisplayName("ensureRecoveryKeyFormat")
    class EnsureRecoveryKeyFormat {

        private final UUID fileVaultKeyId = UUID.randomUUID();

        @Test
        @DisplayName("Six hyphenated groups of four letters and digits pass")
        void wellFormedKey_passes() {
            // Act and Assert
            assertThatCode(() -> validator.ensureRecoveryKeyFormat("AB12-CD34-EF56-GH78-IJ90-KL12", deviceId,
                    fileVaultKeyId)).doesNotThrowAnyException();
        }

        @ParameterizedTest(name = "{0}")
        @ValueSource(strings = {"ab12-cd34-ef56-gh78-ij90-kl12", "AB12CD34EF56GH78IJ90KL12", "AB12-CD34-EF56-GH78-IJ90",
                "AB12-CD34-EF56-GH78-IJ90-KL12-MN34", "AB12-CD34-EF56-GH78-IJ90-KL1!", " AB12-CD34-EF56-GH78-IJ90-KL12",
                "<plist version=\"1.0\"></plist>", ""})
        @DisplayName("Text other than a recovery key answers 500 APL_INT_001, logged with ids only")
        void malformedKey_answersInternalError(String openedText) {
            // Act and Assert
            assertThatThrownBy(() -> validator.ensureRecoveryKeyFormat(openedText, deviceId, fileVaultKeyId))
                    .isInstanceOf(InternalServerErrorException.class)
                    .hasFieldOrPropertyWithValue("errorCode",
                            ExceptionDomainAppleError.INT_APPLE_STORED_CREDENTIAL_UNREADABLE.getCode());
            verify(loggingService).error(any(), any(), any(String.class), eq(deviceId), eq(fileVaultKeyId));
        }
    }
}
