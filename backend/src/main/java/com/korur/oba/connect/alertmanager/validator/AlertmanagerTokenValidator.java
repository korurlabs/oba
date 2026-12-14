package com.korur.oba.connect.alertmanager.validator;

// 1. Framework-level
import org.springframework.stereotype.Component;

// 2. Third-party

// 3. Java SDK
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Locale;
import java.util.Optional;

// 4. Internal
import com.korur.oba.connect.alertmanager.constant.AlertmanagerConstant;
import com.korur.oba.connect.alertmanager.dto.AlertmanagerPrincipal;
import com.korur.oba.connect.alertmanager.enums.AlertmanagerSender;
import com.korur.oba.connect.alertmanager.properties.AlertmanagerProperties;

/**
 * Checks the static bearer token Alertmanager sends with every webhook call and
 * names the organization bound to it. The webhook has no JWT, so this token is
 * the only proof of the caller. Two tokens may be configured, the in-cluster
 * Alertmanager's and an external one's, both bound to the one organization; the
 * external one also carries the one system its alerts are filed under.
 * The presented token is compared with each configured token in constant time,
 * and always with both, so the response time reveals nothing about either; a
 * token that is not configured matches nothing, so a deployment without the
 * secret exposes nothing.
 */
@Component
public class AlertmanagerTokenValidator {

    private final AlertmanagerProperties alertmanagerProperties;

    /**
     * Refuses at startup a token without an organization, whose alerts would land
     * in no known organization, an external token equal to the in-cluster one,
     * which could not be revoked alone, and an external token without its system,
     * whose sender could otherwise file alerts on any board of the organization. Failing here keeps the previous pods
     * serving instead of refusing every notification later.
     *
     * @param alertmanagerProperties the webhook configuration
     * @throws IllegalStateException if a token is set and the organization is not,
     *                               both tokens are set and equal, or the external
     *                               token is set and its system is not
     */
    public AlertmanagerTokenValidator(AlertmanagerProperties alertmanagerProperties) {
        String token = alertmanagerProperties.getToken();
        String externalToken = alertmanagerProperties.getExternalToken();
        if ((isTokenConfigured(token) || isTokenConfigured(externalToken))
                && alertmanagerProperties.getOrganizationId() == null) {
            throw new IllegalStateException(AlertmanagerConstant.TOKEN_WITHOUT_ORGANIZATION);
        }
        if (isTokenConfigured(token) && isTokenConfigured(externalToken) && token.equals(externalToken)) {
            throw new IllegalStateException(AlertmanagerConstant.EXTERNAL_TOKEN_EQUALS_TOKEN);
        }
        if (isTokenConfigured(externalToken) && !isTokenConfigured(alertmanagerProperties.getExternalSystem())) {
            throw new IllegalStateException(AlertmanagerConstant.EXTERNAL_TOKEN_WITHOUT_SYSTEM);
        }
        this.alertmanagerProperties = alertmanagerProperties;
    }

    /**
     * Returns the caller named by the bearer token in the Authorization header:
     * the organization bound to the tokens and which token matched.
     *
     * @param authorizationHeader the raw Authorization header, nullable
     * @return empty when the header is missing, the scheme is not Bearer or the
     *         token matches no configured token; the caller otherwise
     */
    public Optional<AlertmanagerPrincipal> resolvePrincipal(String authorizationHeader) {
        if (authorizationHeader == null || !authorizationHeader.startsWith(AlertmanagerConstant.BEARER_PREFIX)) {
            return Optional.empty();
        }

        byte[] presentedToken = authorizationHeader.substring(AlertmanagerConstant.BEARER_PREFIX.length())
                .getBytes(StandardCharsets.UTF_8);
        boolean inCluster = matches(presentedToken, alertmanagerProperties.getToken());
        boolean external = matches(presentedToken, alertmanagerProperties.getExternalToken());

        if (inCluster) {
            return Optional.of(new AlertmanagerPrincipal(
                    alertmanagerProperties.getOrganizationId(), AlertmanagerSender.IN_CLUSTER, null));
        }
        if (external) {
            return Optional.of(new AlertmanagerPrincipal(
                    alertmanagerProperties.getOrganizationId(), AlertmanagerSender.EXTERNAL,
                    alertmanagerProperties.getExternalSystem().trim().toLowerCase(Locale.ROOT)));
        }
        return Optional.empty();
    }

    private static boolean matches(byte[] presentedToken, String configuredToken) {
        if (!isTokenConfigured(configuredToken)) {
            return false;
        }
        return MessageDigest.isEqual(presentedToken, configuredToken.getBytes(StandardCharsets.UTF_8));
    }

    private static boolean isTokenConfigured(String token) {
        return token != null && !token.isBlank();
    }
}
