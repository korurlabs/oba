package com.korur.oba.connect.github.properties;

// 1. Framework-level
import org.springframework.util.StringUtils;

// 2. Third-party
import lombok.Getter;
import lombok.Setter;

// 3. Java SDK

// 4. Internal

/**
 * Configuration of the approvals GitHub App, bound from the prefix
 * "oba.integrations.github-approvals".
 *
 * This App only posts the "Kazan human approval" check run, which a ruleset requires and pins to
 * the App, so whoever holds its key can satisfy that check. It is therefore a separate App with
 * Checks write and Metadata read only, and its key is never the key of the App that reads pull
 * requests. Every key defaults to empty: while any is blank no approval is accepted.
 */
@Getter
@Setter
public class GithubApprovalsProperties implements GithubAppCredentials {

    // The approvals App's ID, the issuer of its JWT.
    private String appId;

    // The installation on the repositories whose pull requests Kazan approves.
    private String installationId;

    // Base64 of the approvals App's PKCS#8 PEM private key. Never logged; class has no toString on purpose.
    private String privateKey;

    /**
     * Tells whether every key is set.
     *
     * @return true when the approvals App can authenticate
     */
    @Override
    public boolean isConfigured() {
        return StringUtils.hasText(appId)
                && StringUtils.hasText(installationId)
                && StringUtils.hasText(privateKey);
    }
}
