package com.korur.oba.connect.github.validator;

// 1. Framework-level
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

// 2. Third-party

// 3. Java SDK
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.Optional;
import java.util.UUID;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

// 4. Internal
import com.korur.oba.connect.github.constant.GithubConstant;
import com.korur.oba.connect.github.properties.GithubProperties;

/**
 * Checks the X-Hub-Signature-256 header GitHub sends with every webhook delivery and names the
 * organization the installation serves. The webhook has no JWT, so this signature is the only proof
 * that GitHub sent the body: it is the HMAC-SHA256 hex digest of the raw body under the webhook
 * secret, as https://docs.github.com/en/webhooks/using-webhooks/validating-webhook-deliveries
 * describes. The digests are compared in constant time so the response time reveals nothing about
 * the expected one, and while the webhook is not configured nothing matches, so a deployment without
 * the secret exposes nothing.
 */
@Component
public class GithubWebhookSignatureValidator {

    private final GithubProperties githubProperties;

    /**
     * Refuses a webhook secret without an installation and an organization at startup: its
     * deliveries would report on no known installation for no known organization, and failing here
     * keeps the previous pods serving instead of refusing every delivery later.
     *
     * @param githubProperties the GitHub App configuration
     * @throws IllegalStateException if the webhook secret is set and the installation or the
     *                               organization is not
     */
    public GithubWebhookSignatureValidator(GithubProperties githubProperties) {
        if (StringUtils.hasText(githubProperties.getWebhookSecret()) && !githubProperties.isWebhookConfigured()) {
            throw new IllegalStateException(GithubConstant.WEBHOOK_SECRET_WITHOUT_INSTALLATION);
        }
        this.githubProperties = githubProperties;
    }

    /**
     * Tells whether webhook deliveries are accepted at all.
     *
     * @return true when the webhook secret, the installation and the organization are set
     */
    public boolean isConfigured() {
        return githubProperties.isWebhookConfigured();
    }

    /**
     * Returns the organization the installation serves when the signature matches the body.
     *
     * @param signatureHeader the raw X-Hub-Signature-256 header, nullable
     * @param body            the raw body exactly as received
     * @return empty when the webhook is not configured, the header is missing or malformed, or the
     *         digest differs; the configured organization otherwise
     */
    public Optional<UUID> resolveOrganizationId(String signatureHeader, byte[] body) {
        if (!isConfigured() || !isWellFormed(signatureHeader) || body == null) {
            return Optional.empty();
        }
        byte[] presented = HexFormat.of().parseHex(signatureHeader.substring(GithubConstant.SIGNATURE_PREFIX.length()));
        boolean matches = MessageDigest.isEqual(presented, expectedDigest(body));
        return matches ? Optional.of(githubProperties.getOrganizationId()) : Optional.empty();
    }

    /**
     * Tells whether the header has the form "sha256=" followed by 64 hex digits, so a request that
     * cannot match is refused before its body is read.
     *
     * @param signatureHeader the raw X-Hub-Signature-256 header, nullable
     * @return true when the header can hold a SHA-256 digest
     */
    public boolean isWellFormed(String signatureHeader) {
        return signatureHeader != null && GithubConstant.SIGNATURE_PATTERN.matcher(signatureHeader).matches();
    }

    private byte[] expectedDigest(byte[] body) {
        try {
            Mac mac = Mac.getInstance(GithubConstant.HMAC_ALGORITHM);
            mac.init(new SecretKeySpec(githubProperties.getWebhookSecret().getBytes(StandardCharsets.UTF_8),
                    GithubConstant.HMAC_ALGORITHM));
            return mac.doFinal(body);
        } catch (GeneralSecurityException exception) {
            // Every Java runtime ships HmacSHA256, so this is a broken runtime, not a bad delivery.
            throw new IllegalStateException(GithubConstant.HMAC_UNAVAILABLE, exception);
        }
    }
}
