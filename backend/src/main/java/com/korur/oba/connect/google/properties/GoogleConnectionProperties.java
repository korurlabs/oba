package com.korur.oba.connect.google.properties;

// 1. Framework-level
import org.springframework.boot.context.properties.ConfigurationProperties;

// 4. Internal
import com.korur.oba.connect.google.constant.GoogleConstant;

/**
 * Purpose:
 * Where the deployment's one Google connection signs in, and as which service account.
 *
 * Bigger picture:
 * Both values are blank by default, so the application starts without the connection. Neither is a secret, but
 * each identifies the Google project, so {@link #toString()} shows none of them.
 *
 * @docType STANDARD
 * @author oba-agent-1
 * @since 2026-12-30
 * @updated 2026-12-30
 * @param providerAudience the full name of the workload identity provider that trusts this server's issuer
 * @param serviceAccount   the address of the service account the connection acts as
 */
@ConfigurationProperties(prefix = GoogleConstant.PROPERTIES_PREFIX)
public record GoogleConnectionProperties(String providerAudience, String serviceAccount) {

    /**
     * Purpose:
     * Keeps the Google project out of every log line and debug view that prints the settings.
     *
     * @docType STANDARD
     * @author oba-agent-1
     * @since 2026-12-30
     * @updated 2026-12-30
     * @return one fixed text, whatever the values are
     */
    @Override
    public String toString() {
        return GoogleConstant.PROPERTIES_HIDDEN_TEXT;
    }
}
