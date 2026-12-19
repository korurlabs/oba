package com.korur.oba.connect.apple.properties;

// 1. Framework-level
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

// 3. Java SDK
import java.util.UUID;

class ApplePropertiesUnitTest {

    private static AppleProperties enrollmentReady(UUID organizationId) {
        AppleProperties properties = new AppleProperties();
        properties.setOrganizationId(organizationId);
        properties.setAcmeBaseUrl("https://api.example.com");
        properties.setDeviceCaCertificate("device-ca");
        properties.setProfileSigningCertificate("profile-signing");
        properties.setApnsCertificate("apns");
        return properties;
    }

    @Nested
    @DisplayName("Telling whether Ulak can enroll Macs")
    class IsConfigured {

        @Test
        @DisplayName("The organization, ACME origin, device CA, profile signer and APNs together make it configured")
        void everyEnrollmentValueSet_isConfigured() {
            // Arrange
            AppleProperties properties = enrollmentReady(UUID.randomUUID());

            // Act
            boolean configured = properties.isConfigured();

            // Assert
            assertThat(configured).isTrue();
        }

        @Test
        @DisplayName("Only the certificates that exist today, without APNs or an organization, is not configured")
        void apnsAndOrganizationMissing_isNotConfigured() {
            // Arrange
            AppleProperties properties = enrollmentReady(null);
            properties.setApnsCertificate("");

            // Act
            boolean configured = properties.isConfigured();

            // Assert
            assertThat(configured).isFalse();
        }
    }

    @Nested
    @DisplayName("Telling whether an organization may use the credentials")
    class IsEnabledFor {

        @Test
        @DisplayName("Only the configured organization may use them")
        void otherOrganization_isNotEnabled() {
            // Arrange
            UUID organizationId = UUID.randomUUID();
            AppleProperties properties = enrollmentReady(organizationId);

            // Act
            boolean own = properties.isEnabledFor(organizationId);
            boolean other = properties.isEnabledFor(UUID.randomUUID());

            // Assert
            assertThat(own).isTrue();
            assertThat(other).isFalse();
        }
    }
}
