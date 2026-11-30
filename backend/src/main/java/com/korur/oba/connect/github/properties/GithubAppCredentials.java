package com.korur.oba.connect.github.properties;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK

// 4. Internal

/**
 * What a GitHub App needs to authenticate as one of its installations: the App's ID, the
 * installation and the App's private key. Two Apps implement it: the App that reads pull requests
 * ({@link GithubProperties}) and the App that only posts the human approval check
 * ({@link GithubApprovalsProperties}), so one token provider serves both without either seeing the
 * other's key.
 */
public interface GithubAppCredentials {

    /**
     * Returns the App's ID, the issuer of its JWT.
     *
     * @return the App ID
     */
    String getAppId();

    /**
     * Returns the installation whose tokens are fetched.
     *
     * @return the installation ID
     */
    String getInstallationId();

    /**
     * Returns the base64 of the App's PKCS#8 PEM private key, or the PEM itself. Never logged.
     *
     * @return the private key
     */
    String getPrivateKey();

    /**
     * Tells whether the App can authenticate.
     *
     * @return true when every key the App needs is set
     */
    boolean isConfigured();
}
