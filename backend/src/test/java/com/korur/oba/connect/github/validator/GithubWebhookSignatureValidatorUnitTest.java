package com.korur.oba.connect.github.validator;

// 1. Framework-level
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;

// 2. Third-party

// 3. Java SDK
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.connect.github.mock_data.GithubWebhookMocks;
import com.korur.oba.connect.github.properties.GithubProperties;

class GithubWebhookSignatureValidatorUnitTest {

    private final UUID organizationId = UUID.randomUUID();

    private GithubWebhookSignatureValidator validator(String secret) {
        return new GithubWebhookSignatureValidator(GithubWebhookMocks.webhookProperties(secret, organizationId));
    }

    @Test
    void resolveOrganizationId_gitHubDocumentationExample_returnsConfiguredOrganization() {
        // Arrange
        GithubWebhookSignatureValidator validator = validator(GithubWebhookMocks.DOC_SECRET);

        // Act
        Optional<UUID> result = validator.resolveOrganizationId(GithubWebhookMocks.DOC_SIGNATURE,
                GithubWebhookMocks.bytes(GithubWebhookMocks.DOC_PAYLOAD));

        // Assert
        assertThat(result).contains(organizationId);
    }

    @Test
    void resolveOrganizationId_upperCaseHexDigest_returnsConfiguredOrganization() {
        GithubWebhookSignatureValidator validator = validator(GithubWebhookMocks.DOC_SECRET);
        String upperCase = "sha256=" + GithubWebhookMocks.DOC_SIGNATURE.substring("sha256=".length()).toUpperCase();

        Optional<UUID> result = validator.resolveOrganizationId(upperCase,
                GithubWebhookMocks.bytes(GithubWebhookMocks.DOC_PAYLOAD));

        assertThat(result).contains(organizationId);
    }

    @Test
    void resolveOrganizationId_bodyChangedAfterSigning_returnsEmpty() {
        GithubWebhookSignatureValidator validator = validator(GithubWebhookMocks.DOC_SECRET);

        Optional<UUID> result = validator.resolveOrganizationId(GithubWebhookMocks.DOC_SIGNATURE,
                GithubWebhookMocks.bytes(GithubWebhookMocks.DOC_PAYLOAD + " "));

        assertThat(result).isEmpty();
    }

    @Test
    void resolveOrganizationId_otherSecret_returnsEmpty() {
        GithubWebhookSignatureValidator validator = validator("another secret");

        Optional<UUID> result = validator.resolveOrganizationId(GithubWebhookMocks.DOC_SIGNATURE,
                GithubWebhookMocks.bytes(GithubWebhookMocks.DOC_PAYLOAD));

        assertThat(result).isEmpty();
    }

    @Test
    void resolveOrganizationId_malformedOrMissingHeader_returnsEmpty() {
        GithubWebhookSignatureValidator validator = validator(GithubWebhookMocks.DOC_SECRET);
        byte[] body = GithubWebhookMocks.bytes(GithubWebhookMocks.DOC_PAYLOAD);
        String digest = GithubWebhookMocks.DOC_SIGNATURE.substring("sha256=".length());

        assertThat(validator.resolveOrganizationId(null, body)).isEmpty();
        assertThat(validator.resolveOrganizationId(digest, body)).isEmpty();
        assertThat(validator.resolveOrganizationId("sha1=" + digest, body)).isEmpty();
        assertThat(validator.resolveOrganizationId(GithubWebhookMocks.DOC_SIGNATURE + "00", body)).isEmpty();
        assertThat(validator.resolveOrganizationId("sha256=" + "z".repeat(64), body)).isEmpty();
    }

    @Test
    void resolveOrganizationId_noSecretConfigured_returnsEmptyEvenForMatchingDigestOfEmptySecret() {
        GithubProperties properties = GithubWebhookMocks.webhookProperties(null, organizationId);
        GithubWebhookSignatureValidator validator = new GithubWebhookSignatureValidator(properties);
        byte[] body = GithubWebhookMocks.bytes(GithubWebhookMocks.DOC_PAYLOAD);

        Optional<UUID> result = validator.resolveOrganizationId(GithubWebhookMocks.sign("x", body), body);

        assertThat(validator.isConfigured()).isFalse();
        assertThat(result).isEmpty();
    }

    @Test
    void constructor_secretWithoutOrganization_throwsIllegalState() {
        GithubProperties properties = GithubWebhookMocks.webhookProperties(GithubWebhookMocks.SECRET, null);

        assertThrows(IllegalStateException.class, () -> new GithubWebhookSignatureValidator(properties));
    }

    @Test
    void constructor_secretWithoutInstallation_throwsIllegalState() {
        GithubProperties properties = GithubWebhookMocks.webhookProperties(GithubWebhookMocks.SECRET, organizationId);
        properties.setInstallationId(" ");

        assertThrows(IllegalStateException.class, () -> new GithubWebhookSignatureValidator(properties));
    }

    @Test
    void constructor_nothingConfigured_startsWithWebhookOff() {
        GithubWebhookSignatureValidator validator = new GithubWebhookSignatureValidator(new GithubProperties());

        assertThat(validator.isConfigured()).isFalse();
    }
}
