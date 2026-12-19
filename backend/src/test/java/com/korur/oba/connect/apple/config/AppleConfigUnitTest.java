package com.korur.oba.connect.apple.config;

// 1. Framework-level
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Configuration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

// 3. Java SDK
import java.time.Instant;
import java.util.UUID;

// 4. Internal
import com.korur.oba.connect.apple.fixture.AppleCredentialTestData;
import com.korur.oba.connect.apple.fixture.AppleCredentialTestData.Credential;
import com.korur.oba.connect.apple.helper.AppleCredentialProvider;
import com.korur.oba.connect.apple.properties.AppleProperties;
import com.korur.oba.dojo.logging.service.LoggingService;

class AppleConfigUnitTest {

    @Configuration
    @EnableConfigurationProperties
    static class BindingConfiguration {
    }

    // The same bindings as application.properties, with the environment keys absent.
    private static final String[] BINDINGS_WITHOUT_ENVIRONMENT = {
            "oba.integrations.apple.organization-id=${ULAK_ORGANIZATION_ID:}",
            "oba.integrations.apple.acme-base-url=${ULAK_ACME_BASE_URL:}",
            "oba.integrations.apple.apns-certificate=${ULAK_APNS_CERTIFICATE:}",
            "oba.integrations.apple.apns-private-key=${ULAK_APNS_PRIVATE_KEY:}",
            "oba.integrations.apple.apns-topic=${ULAK_APNS_TOPIC:}",
            "oba.integrations.apple.abm-server-token=${ULAK_ABM_SERVER_TOKEN:}",
            "oba.integrations.apple.abm-token-key=${ULAK_ABM_TOKEN_KEY:}",
            "oba.integrations.apple.profile-signing-certificate=${ULAK_PROFILE_SIGNING_CERTIFICATE:}",
            "oba.integrations.apple.profile-signing-key=${ULAK_PROFILE_SIGNING_KEY:}",
            "oba.integrations.apple.device-ca-certificate=${ULAK_DEVICE_CA_CERTIFICATE:}",
            "oba.integrations.apple.device-ca-key=${ULAK_DEVICE_CA_KEY:}",
            "oba.integrations.apple.filevault-escrow-certificate=${ULAK_FILEVAULT_ESCROW_CERTIFICATE:}",
            "oba.integrations.apple.filevault-escrow-key=${ULAK_FILEVAULT_ESCROW_KEY:}"
    };

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withUserConfiguration(BindingConfiguration.class, AppleConfig.class, AppleCredentialProvider.class)
            .withBean(LoggingService.class, () -> mock(LoggingService.class));

    @Nested
    @DisplayName("Binding the Apple properties")
    class Binding {

        @Test
        @DisplayName("Without any ULAK value the context starts with every capability off")
        void noEnvironment_contextStartsAllOff() {
            // Arrange and Act
            runner.withPropertyValues(BINDINGS_WITHOUT_ENVIRONMENT).run(context -> {
                // Assert
                assertThat(context).hasNotFailed();
                AppleCredentialProvider provider = context.getBean(AppleCredentialProvider.class);
                assertThat(provider.isDeviceCaConfigured()).isFalse();
                assertThat(provider.isApnsConfigured()).isFalse();
                assertThat(provider.getCertificateExpiries()).isEmpty();
                assertThat(context.getBean(AppleProperties.class).isConfigured()).isFalse();
            });
        }

        @Test
        @DisplayName("The kebab-case keys bind to the credentials, which load at startup")
        void boundValues_loadAtStartup() {
            // Arrange
            Credential deviceCa = AppleCredentialTestData.ecP384("Ulak Device CA",
                    Instant.now().plusSeconds(86_400));
            UUID organizationId = UUID.randomUUID();

            // Act
            runner.withPropertyValues(
                    "oba.integrations.apple.organization-id=" + organizationId,
                    "oba.integrations.apple.device-ca-certificate=" + deviceCa.certificateBase64(),
                    "oba.integrations.apple.device-ca-key=" + deviceCa.pkcs8KeyBase64()).run(context -> {
                // Assert
                AppleCredentialProvider provider = context.getBean(AppleCredentialProvider.class);
                assertThat(provider.isDeviceCaConfigured()).isTrue();
                assertThat(provider.getOrganizationId()).isEqualTo(organizationId);
            });
        }

        @Test
        @DisplayName("A half-set group fails the context with the missing key's name")
        void halfSetGroup_contextFailsNamingKey() {
            // Arrange
            Credential signer = AppleCredentialTestData.rsa("Ulak Profile Signing",
                    Instant.now().plusSeconds(86_400));

            // Act
            runner.withPropertyValues(
                    "oba.integrations.apple.profile-signing-certificate=" + signer.certificateBase64()).run(context -> {
                // Assert
                assertThat(context).hasFailed();
                assertThat(context.getStartupFailure()).rootCause()
                        .hasMessageContaining("ULAK_PROFILE_SIGNING_KEY is not set");
            });
        }
    }
}
