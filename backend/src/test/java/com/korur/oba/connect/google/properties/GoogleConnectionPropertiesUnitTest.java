package com.korur.oba.connect.google.properties;

// 1. Framework-level
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

// 2. Third-party
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Purpose:
 * How the settings of the Google connection are read, and that printing them reveals nothing.
 *
 * @docType STANDARD
 * @author oba-agent-1
 * @since 2026-12-30
 * @updated 2026-12-31
 */
@DisplayName("The settings of the Google connection")
class GoogleConnectionPropertiesUnitTest {

    private static final String PROJECT_NUMBER = "123456789012";
    private static final String PROJECT_NAME = "example-project";
    private static final String PROVIDER_AUDIENCE = "//iam.googleapis.com/projects/" + PROJECT_NUMBER
            + "/locations/global/workloadIdentityPools/example-pool/providers/example-provider";
    private static final String SERVICE_ACCOUNT = "example-reader@" + PROJECT_NAME + ".iam.gserviceaccount.com";

    private static final String PROPERTY_ID = "987654321";

    // Binds through the annotation of the record, as the application does.
    private final ApplicationContextRunner contextRunner = new ApplicationContextRunner()
            .withUserConfiguration(PropertiesConfiguration.class);

    @EnableConfigurationProperties(GoogleConnectionProperties.class)
    static class PropertiesConfiguration {
    }

    @Nested
    @DisplayName("Reading the settings")
    class Binding {

        @Test
        @DisplayName("Both settings are read from oba.integrations.google")
        void bothSet_areRead() {
            // Arrange: the operator set both values.
            ApplicationContextRunner configuredServer = contextRunner.withPropertyValues(
                    "oba.integrations.google.provider-audience=" + PROVIDER_AUDIENCE,
                    "oba.integrations.google.service-account=" + SERVICE_ACCOUNT);

            // Act: the application starts.
            configuredServer.run(context -> {
                GoogleConnectionProperties properties = context.getBean(GoogleConnectionProperties.class);

                // Assert: each setting holds its own value.
                assertThat(properties.providerAudience()).isEqualTo(PROVIDER_AUDIENCE);
                assertThat(properties.serviceAccount()).isEqualTo(SERVICE_ACCOUNT);
            });
        }

        @Test
        @DisplayName("Blank settings stay blank, so a server without the connection starts")
        void bothBlank_stayBlank() {
            // Arrange: both values are blank, as without the environment variables.
            ApplicationContextRunner unconfiguredServer = contextRunner.withPropertyValues(
                    "oba.integrations.google.provider-audience=",
                    "oba.integrations.google.service-account=");

            // Act: the application starts.
            unconfiguredServer.run(context -> {
                GoogleConnectionProperties properties = context.getBean(GoogleConnectionProperties.class);

                // Assert: both settings are empty text.
                assertThat(properties.providerAudience()).isEmpty();
                assertThat(properties.serviceAccount()).isEmpty();
            });
        }
    }

    @Nested
    @DisplayName("Reading the Analytics property id")
    class BindingThePropertyId {

        @Test
        @DisplayName("The property id is read from oba.integrations.google")
        void set_isRead() {
            // Arrange: the operator set the property id.
            ApplicationContextRunner configuredServer = contextRunner.withPropertyValues(
                    "oba.integrations.google.analytics-property-id=" + PROPERTY_ID);

            // Act: the application starts.
            configuredServer.run(context -> {
                GoogleConnectionProperties properties = context.getBean(GoogleConnectionProperties.class);

                // Assert: the setting holds the value.
                assertThat(properties.analyticsPropertyId()).isEqualTo(PROPERTY_ID);
            });
        }

        @Test
        @DisplayName("A blank property id stays blank, so a server without the report starts")
        void blank_staysBlank() {
            // Arrange: the value is blank, as without the environment variable.
            ApplicationContextRunner unconfiguredServer = contextRunner.withPropertyValues(
                    "oba.integrations.google.analytics-property-id=");

            // Act: the application starts.
            unconfiguredServer.run(context -> {
                GoogleConnectionProperties properties = context.getBean(GoogleConnectionProperties.class);

                // Assert: the setting is empty text.
                assertThat(properties.analyticsPropertyId()).isEmpty();
            });
        }
    }

    @Nested
    @DisplayName("Printing the settings")
    class ToString {

        @Test
        @DisplayName("The text shows neither value, nor the number or name of the Google project")
        void bothSet_revealsNothing() {
            // Arrange: both values are set.
            GoogleConnectionProperties properties = new GoogleConnectionProperties(PROVIDER_AUDIENCE, SERVICE_ACCOUNT,
                    "");

            // Act: the settings are printed, as in a log line.
            String printedSettings = properties.toString();

            // Assert: the fixed text is printed and nothing identifies the project.
            assertThat(printedSettings).isEqualTo("GoogleConnectionProperties[values hidden]");
            assertThat(printedSettings).doesNotContain(SERVICE_ACCOUNT, PROVIDER_AUDIENCE, PROJECT_NUMBER,
                    PROJECT_NAME);
        }

        @Test
        @DisplayName("The text does not show the Analytics property id")
        void propertyIdSet_isNotShown() {
            // Arrange: all three values are set.
            GoogleConnectionProperties properties = new GoogleConnectionProperties(PROVIDER_AUDIENCE, SERVICE_ACCOUNT,
                    PROPERTY_ID);

            // Act: the settings are printed, as in a log line.
            String printedSettings = properties.toString();

            // Assert: the fixed text is printed, without the property id.
            assertThat(printedSettings).isEqualTo("GoogleConnectionProperties[values hidden]");
            assertThat(printedSettings).doesNotContain(PROPERTY_ID);
        }
    }
}
