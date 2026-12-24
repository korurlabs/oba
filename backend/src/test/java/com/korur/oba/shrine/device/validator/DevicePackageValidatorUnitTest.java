package com.korur.oba.shrine.device.validator;

// 1. Framework-level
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
import com.korur.oba.dojo.exception.internal.business.NotFoundException;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.device.entity.DevicePackage;
import com.korur.oba.shrine.device.exception.ExceptionDomainDeviceError;
import com.korur.oba.shrine.device.repository.DevicePackageRepository;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.when;

/**
 * Purpose:
 * The rule of installing a device package: only a package of the organization can be installed.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-22
 * @updated 2026-12-22
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("Device package rules")
class DevicePackageValidatorUnitTest {

    private static final UUID ORGANIZATION_ID = UUID.randomUUID();
    private static final UUID PACKAGE_ID = UUID.randomUUID();

    @Mock
    private DevicePackageRepository devicePackageRepository;

    @Mock
    private LoggingService loggingService;

    private DevicePackageValidator validator;

    @BeforeEach
    void setUp() {
        validator = new DevicePackageValidator(devicePackageRepository, loggingService);
    }

    @Nested
    @DisplayName("Checking that the organization has the package")
    class EnsurePackageExists {

        @Test
        @DisplayName("A package of the organization is returned")
        void packageOfTheOrganization_isReturned() {
            // Arrange: the organization has the package.
            DevicePackage stored = DevicePackage.builder().organizationId(ORGANIZATION_ID).build();
            when(devicePackageRepository.findByIdAndOrganizationId(PACKAGE_ID, ORGANIZATION_ID))
                    .thenReturn(Optional.of(stored));

            // Act: the package is checked.
            DevicePackage checked = validator.ensurePackageExists(ORGANIZATION_ID, PACKAGE_ID);

            // Assert: the stored package comes back.
            assertThat(checked).isSameAs(stored);
        }

        @Test
        @DisplayName("A package the organization does not have, including another organization's, is refused with DEV_NOT_006")
        void missingPackage_isRefused() {
            // Arrange: the scoped lookup finds nothing, as for another organization's package.
            when(devicePackageRepository.findByIdAndOrganizationId(PACKAGE_ID, ORGANIZATION_ID))
                    .thenReturn(Optional.empty());

            // Act and Assert: the check refuses with 404 and the package code.
            assertThatThrownBy(() -> validator.ensurePackageExists(ORGANIZATION_ID, PACKAGE_ID))
                    .isInstanceOf(NotFoundException.class)
                    .hasFieldOrPropertyWithValue("errorCode",
                            ExceptionDomainDeviceError.NOT_DEVICE_PACKAGE_FOUND.getCode());
        }
    }

    @Nested
    @DisplayName("Checking that the organization requires the app")
    class EnsureRequiredPackageExistsForUpdate {

        @Test
        @DisplayName("A required app of the organization is returned locked")
        void requiredApp_isReturned() {
            // Arrange: the organization requires the app.
            DevicePackage stored = DevicePackage.builder().organizationId(ORGANIZATION_ID).required(true).build();
            when(devicePackageRepository.findRequiredForUpdate(PACKAGE_ID, ORGANIZATION_ID))
                    .thenReturn(Optional.of(stored));

            // Act: the app is checked.
            DevicePackage checked = validator.ensureRequiredPackageExistsForUpdate(ORGANIZATION_ID, PACKAGE_ID);

            // Assert: the stored package comes back.
            assertThat(checked).isSameAs(stored);
        }

        @Test
        @DisplayName("Another organization's app and one no longer required are refused with DEV_NOT_006")
        void appNotRequired_isRefused() {
            // Arrange: the scoped lookup finds nothing.
            when(devicePackageRepository.findRequiredForUpdate(PACKAGE_ID, ORGANIZATION_ID))
                    .thenReturn(Optional.empty());

            // Act and Assert: the check refuses with 404 and the package code.
            assertThatThrownBy(() -> validator.ensureRequiredPackageExistsForUpdate(ORGANIZATION_ID, PACKAGE_ID))
                    .isInstanceOf(NotFoundException.class)
                    .hasFieldOrPropertyWithValue("errorCode",
                            ExceptionDomainDeviceError.NOT_DEVICE_PACKAGE_FOUND.getCode());
        }
    }
}
