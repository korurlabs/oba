package com.korur.oba.shrine.device.mapper;

// 1. Framework-level
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

// 3. Java SDK
import java.util.List;
import java.util.Map;
import java.util.UUID;

// 4. Internal
import com.korur.oba.shrine.device.dto.DevicePackageDefinition;
import com.korur.oba.shrine.device.dto.request.DevicePackageUpdateRequest;
import com.korur.oba.shrine.device.dto.response.DevicePackageResponse;
import com.korur.oba.shrine.device.entity.DevicePackage;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Purpose:
 * How the registration of a required app becomes a stored package, and how a package reaches the admin API and
 * the audit log.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-22
 * @updated 2026-12-22
 */
@DisplayName("Device package mapping")
class DevicePackageMapperUnitTest {

    private static final String SHA256 = "d".repeat(64);
    private static final String PACKAGE_URL = "https://downloads.example.com/KorurLogin.pkg";

    private final DevicePackageMapper mapper = new DevicePackageMapper();

    private static DevicePackage aStoredPackage() {
        DevicePackage stored = DevicePackage.builder()
                .identifier("com.korur.login")
                .displayName("Korur Login")
                .bundleVersion("5.2409.1")
                .packageUrl(PACKAGE_URL)
                .packageSha256(SHA256)
                .packageSizeBytes(1000L)
                .manifestPlist("<plist/>")
                .required(true)
                .build();
        stored.setId(UUID.randomUUID());
        return stored;
    }

    @Nested
    @DisplayName("Mapping the registration of a required app to the package it stores")
    class ToDefinition {

        @Test
        @DisplayName("The package takes every field of the registration")
        void registration_isMappedFieldByField() {
            // Arrange: a registration of one file.
            DevicePackageUpdateRequest request = DevicePackageUpdateRequest.builder()
                    .identifier("com.korur.login")
                    .displayName("Korur Login")
                    .bundleVersion("5.2409.1")
                    .packageUrl(PACKAGE_URL)
                    .packageSha256(SHA256)
                    .packageSizeBytes(1000L)
                    .build();

            // Act: the registration is mapped.
            DevicePackageDefinition definition = mapper.toDefinition(request);

            // Assert: the app and the file are the registered ones.
            assertThat(definition.identifier()).isEqualTo("com.korur.login");
            assertThat(definition.displayName()).isEqualTo("Korur Login");
            assertThat(definition.bundleVersion()).isEqualTo("5.2409.1");
            assertThat(definition.packageUrl()).isEqualTo(PACKAGE_URL);
            assertThat(definition.packageSha256()).isEqualTo(SHA256);
            assertThat(definition.packageSizeBytes()).isEqualTo(1000L);
        }
    }

    @Nested
    @DisplayName("Mapping a package to the admin API")
    class ToResponse {

        @Test
        @DisplayName("Every field of the package is answered")
        void package_isAnsweredFieldByField() {
            // Arrange: a stored package.
            DevicePackage stored = aStoredPackage();

            // Act: the package is mapped.
            DevicePackageResponse response = mapper.toResponse(stored);

            // Assert: the response repeats the stored package.
            assertThat(response.id()).isEqualTo(stored.getId());
            assertThat(response.identifier()).isEqualTo("com.korur.login");
            assertThat(response.displayName()).isEqualTo("Korur Login");
            assertThat(response.bundleVersion()).isEqualTo("5.2409.1");
            assertThat(response.packageUrl()).isEqualTo(PACKAGE_URL);
            assertThat(response.packageSha256()).isEqualTo(SHA256);
            assertThat(response.packageSizeBytes()).isEqualTo(1000L);
        }
    }

    @Nested
    @DisplayName("Mapping a package to its audit values")
    class ToAuditValues {

        @Test
        @DisplayName("The audit values name the app, the file and the requirement in order, without the manifest")
        void auditValues_nameTheAppAndTheFile() {
            // Act: the stored package is mapped to audit values.
            Map<String, Object> values = mapper.toAuditValues(aStoredPackage());

            // Assert: the six fields in order, and no manifest.
            assertThat(List.copyOf(values.keySet())).containsExactly("identifier", "bundleVersion", "packageUrl",
                    "packageSha256", "packageSizeBytes", "required");
            assertThat(values.get("required")).isEqualTo(true);
            assertThat(values.get("packageSha256")).isEqualTo(SHA256);
            assertThat(values.get("packageSizeBytes")).isEqualTo(1000L);
        }
    }
}
