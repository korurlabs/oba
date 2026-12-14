package com.korur.oba.connect.alertmanager.validator;

// 1. Framework-level
import org.junit.jupiter.api.Test;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Configuration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

// 3. Java SDK
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.connect.alertmanager.config.AlertmanagerConfig;
import com.korur.oba.connect.alertmanager.constant.AlertmanagerConstant;
import com.korur.oba.connect.alertmanager.dto.AlertmanagerPrincipal;
import com.korur.oba.connect.alertmanager.enums.AlertmanagerSender;
import com.korur.oba.connect.alertmanager.properties.AlertmanagerProperties;

class AlertmanagerTokenValidatorUnitTest {

    private static final String TOKEN = "s3cret-token-value";
    private static final String EXTERNAL_TOKEN = "external-s3cret-token-value";
    private static final String EXTERNAL_SYSTEM = "fepatex";

    private final UUID organizationId = UUID.randomUUID();

    @Configuration
    @EnableConfigurationProperties
    static class BindingConfiguration {
    }

    private AlertmanagerPrincipal inCluster() {
        return new AlertmanagerPrincipal(organizationId, AlertmanagerSender.IN_CLUSTER, null);
    }

    private AlertmanagerPrincipal external() {
        return new AlertmanagerPrincipal(organizationId, AlertmanagerSender.EXTERNAL, EXTERNAL_SYSTEM);
    }

    private AlertmanagerTokenValidator validator(String configured, String configuredExternal) {
        AlertmanagerProperties properties = new AlertmanagerProperties();
        properties.setToken(configured);
        properties.setExternalToken(configuredExternal);
        properties.setExternalSystem(EXTERNAL_SYSTEM);
        properties.setOrganizationId(organizationId);
        return new AlertmanagerTokenValidator(properties);
    }

    private AlertmanagerTokenValidator validator(String configured) {
        AlertmanagerProperties properties = new AlertmanagerProperties();
        properties.setToken(configured);
        properties.setOrganizationId(organizationId);
        return new AlertmanagerTokenValidator(properties);
    }

    @Test
    void resolvePrincipal_rightToken_returnsBoundOrganization() {
        assertThat(validator(TOKEN).resolvePrincipal("Bearer " + TOKEN)).contains(inCluster());
    }

    @Test
    void resolvePrincipal_wrongToken_returnsEmpty() {
        assertThat(validator(TOKEN).resolvePrincipal("Bearer other-token")).isEmpty();
    }

    @Test
    void resolvePrincipal_nullHeader_returnsEmpty() {
        assertThat(validator(TOKEN).resolvePrincipal(null)).isEmpty();
    }

    @Test
    void resolvePrincipal_blankHeader_returnsEmpty() {
        assertThat(validator(TOKEN).resolvePrincipal("  ")).isEmpty();
    }

    @Test
    void resolvePrincipal_basicScheme_returnsEmpty() {
        assertThat(validator(TOKEN).resolvePrincipal("Basic " + TOKEN)).isEmpty();
    }

    @Test
    void resolvePrincipal_bearerWithExtraSpace_returnsEmpty() {
        assertThat(validator(TOKEN).resolvePrincipal("Bearer  " + TOKEN)).isEmpty();
    }

    @Test
    void resolvePrincipal_blankConfiguredToken_returnsEmpty() {
        assertThat(validator("").resolvePrincipal("Bearer ")).isEmpty();
        assertThat(validator("   ").resolvePrincipal("Bearer    ")).isEmpty();
    }

    @Test
    void resolvePrincipal_nullConfiguredToken_returnsEmpty() {
        Optional<AlertmanagerPrincipal> result = validator(null).resolvePrincipal("Bearer " + TOKEN);

        assertThat(result).isEmpty();
    }

    @Test
    void resolvePrincipal_externalToken_returnsBoundOrganizationAsExternal() {
        assertThat(validator(TOKEN, EXTERNAL_TOKEN).resolvePrincipal("Bearer " + EXTERNAL_TOKEN))
                .contains(external());
    }

    @Test
    void resolvePrincipal_inClusterTokenWithExternalConfigured_returnsInCluster() {
        assertThat(validator(TOKEN, EXTERNAL_TOKEN).resolvePrincipal("Bearer " + TOKEN)).contains(inCluster());
    }

    @Test
    void resolvePrincipal_onlyExternalConfigured_matchesExternalOnly() {
        AlertmanagerTokenValidator validator = validator(null, EXTERNAL_TOKEN);

        assertThat(validator.resolvePrincipal("Bearer " + EXTERNAL_TOKEN)).contains(external());
        assertThat(validator.resolvePrincipal("Bearer " + TOKEN)).isEmpty();
    }

    @Test
    void resolvePrincipal_wrongTokenWithBothConfigured_returnsEmpty() {
        assertThat(validator(TOKEN, EXTERNAL_TOKEN).resolvePrincipal("Bearer other-token")).isEmpty();
    }

    @Test
    void resolvePrincipal_blankExternalToken_matchesNothingForIt() {
        assertThat(validator(TOKEN, "  ").resolvePrincipal("Bearer   ")).isEmpty();
    }

    @Test
    void constructor_externalTokenWithoutOrganization_throwsIllegalState() {
        AlertmanagerProperties properties = new AlertmanagerProperties();
        properties.setExternalToken(EXTERNAL_TOKEN);

        assertThatThrownBy(() -> new AlertmanagerTokenValidator(properties))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage(AlertmanagerConstant.TOKEN_WITHOUT_ORGANIZATION);
    }

    @Test
    void constructor_externalTokenWithoutSystem_throwsIllegalState() {
        AlertmanagerProperties properties = new AlertmanagerProperties();
        properties.setExternalToken(EXTERNAL_TOKEN);
        properties.setExternalSystem("  ");
        properties.setOrganizationId(organizationId);

        assertThatThrownBy(() -> new AlertmanagerTokenValidator(properties))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage(AlertmanagerConstant.EXTERNAL_TOKEN_WITHOUT_SYSTEM);
    }

    @Test
    void resolvePrincipal_externalToken_pinsNormalizedSystem() {
        AlertmanagerProperties properties = new AlertmanagerProperties();
        properties.setExternalToken(EXTERNAL_TOKEN);
        properties.setExternalSystem(" FePatex ");
        properties.setOrganizationId(organizationId);

        assertThat(new AlertmanagerTokenValidator(properties).resolvePrincipal("Bearer " + EXTERNAL_TOKEN))
                .contains(external());
    }

    @Test
    void constructor_externalTokenEqualsToken_throwsIllegalState() {
        assertThatThrownBy(() -> validator(TOKEN, TOKEN))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage(AlertmanagerConstant.EXTERNAL_TOKEN_EQUALS_TOKEN);
    }

    @Test
    void constructor_tokenWithoutOrganization_throwsIllegalState() {
        AlertmanagerProperties properties = new AlertmanagerProperties();
        properties.setToken(TOKEN);

        assertThatThrownBy(() -> new AlertmanagerTokenValidator(properties))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage(AlertmanagerConstant.TOKEN_WITHOUT_ORGANIZATION);
    }

    @Test
    void constructor_noTokenAndNoOrganization_startsWithoutIntegration() {
        AlertmanagerProperties properties = new AlertmanagerProperties();

        AlertmanagerTokenValidator validator = new AlertmanagerTokenValidator(properties);

        assertThat(validator.resolvePrincipal("Bearer anything")).isEmpty();
    }

    @Test
    void context_tokenWithoutOrganization_failsToStart() {
        new ApplicationContextRunner()
                .withUserConfiguration(BindingConfiguration.class, AlertmanagerConfig.class,
                        AlertmanagerTokenValidator.class)
                .withPropertyValues("oba.integrations.alertmanager.token=" + TOKEN,
                        "oba.integrations.alertmanager.organization-id=")
                .run(context -> {
                    assertThat(context).hasFailed();
                    assertThat(context.getStartupFailure()).rootCause()
                            .isInstanceOf(IllegalStateException.class)
                            .hasMessage(AlertmanagerConstant.TOKEN_WITHOUT_ORGANIZATION);
                });
    }

    @Test
    void context_tokenWithOrganization_startsAndBindsOrganization() {
        new ApplicationContextRunner()
                .withUserConfiguration(BindingConfiguration.class, AlertmanagerConfig.class,
                        AlertmanagerTokenValidator.class)
                .withPropertyValues("oba.integrations.alertmanager.token=" + TOKEN,
                        "oba.integrations.alertmanager.organization-id=" + organizationId)
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    assertThat(context.getBean(AlertmanagerTokenValidator.class)
                            .resolvePrincipal("Bearer " + TOKEN)).contains(inCluster());
                });
    }

    @Test
    void context_externalTokenWithOrganization_startsAndBindsOrganization() {
        new ApplicationContextRunner()
                .withUserConfiguration(BindingConfiguration.class, AlertmanagerConfig.class,
                        AlertmanagerTokenValidator.class)
                .withPropertyValues("oba.integrations.alertmanager.token=" + TOKEN,
                        "oba.integrations.alertmanager.external-token=" + EXTERNAL_TOKEN,
                        "oba.integrations.alertmanager.external-system=" + EXTERNAL_SYSTEM,
                        "oba.integrations.alertmanager.organization-id=" + organizationId)
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    assertThat(context.getBean(AlertmanagerTokenValidator.class)
                            .resolvePrincipal("Bearer " + EXTERNAL_TOKEN)).contains(external());
                });
    }

    @Test
    void context_noTokenAndNoOrganization_starts() {
        new ApplicationContextRunner()
                .withUserConfiguration(BindingConfiguration.class, AlertmanagerConfig.class,
                        AlertmanagerTokenValidator.class)
                .withPropertyValues("oba.integrations.alertmanager.token=",
                        "oba.integrations.alertmanager.organization-id=")
                .run(context -> assertThat(context).hasNotFailed());
    }
}
