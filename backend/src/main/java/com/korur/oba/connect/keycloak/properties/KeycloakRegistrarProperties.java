package com.korur.oba.connect.keycloak.properties;

// 1. Framework-level
import org.springframework.util.StringUtils;

// 2. Third-party
import lombok.Getter;
import lombok.Setter;

// 3. Java SDK
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

// 4. Internal
import com.korur.oba.connect.keycloak.constant.KeycloakConstant;

/**
 * Purpose:
 * The service account that asks a Keycloak realm for the registration tokens of Macs, bound from the prefix
 * "oba.integrations.korur-login".
 *
 * Bigger picture:
 * Every value defaults to empty, so the application starts without the Korur login. The service account belongs
 * to one realm, so its secret is sent to that realm only and never to an address an organization typed in. A
 * registration token makes a Mac trusted in that realm, so only the organizations named here may ask for one:
 * an owner of any other organization on the same server must not register Macs at it.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-22
 * @updated 2026-12-24
 */
@Getter
@Setter
public class KeycloakRegistrarProperties {

    // The realm's issuer address, such as https://auth.example.com/realms/staff, without a trailing slash.
    private String issuer;

    // The client whose service account holds the realm role platform-sso-registrar.
    private String clientId;

    // The secret of that client. Never logged; the class has no toString on purpose.
    private String clientSecret;

    // The organizations whose Macs may be registered at the realm.
    private Set<UUID> organizationIds = new HashSet<>();

    /**
     * Purpose:
     * Names the settings that are missing or invalid.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-24
     * @return the environment variables an operator must set or correct; empty when tokens can be requested
     */
    public List<String> findMissingKeys() {
        List<String> missingKeys = new ArrayList<>();
        // The realm's address is where the secret and every token request go.
        if (!isIssuerUsable()) {
            missingKeys.add(KeycloakConstant.ISSUER_KEY);
        }
        // The client id names the service account at the realm.
        if (!StringUtils.hasText(clientId)) {
            missingKeys.add(KeycloakConstant.CLIENT_ID_KEY);
        }
        // Without the secret the service account cannot sign in.
        if (!StringUtils.hasText(clientSecret)) {
            missingKeys.add(KeycloakConstant.CLIENT_SECRET_KEY);
        }
        // Without a named organization no Mac may be registered, so tokens would be refused anyway.
        if (organizationIds.isEmpty()) {
            missingKeys.add(KeycloakConstant.ORGANIZATION_IDS_KEY);
        }
        return missingKeys;
    }

    /**
     * Purpose:
     * Tells whether nothing is set, which is a server without the Korur login rather than a mistake.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-24
     * @return true when every setting is empty
     */
    public boolean isUnused() {
        return hasNoSettingAtAll();
    }

    /**
     * Purpose:
     * Tells whether the service account may register the Macs of an organization at an issuer.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-24
     * @param organizationId the organization that manages the Macs
     * @param issuerAddress  the issuer the organization signs in at
     * @return true when the organization is named here and the issuer is the service account's own realm
     */
    public boolean serves(UUID organizationId, String issuerAddress) {
        return isNamedOrganizationAtOwnIssuer(organizationId, issuerAddress);
    }

    /**
     * Tells whether the issuer is an HTTPS address without a trailing slash.
     */
    private boolean isIssuerUsable() {
        // A missing issuer has no address to send the secret to.
        if (!StringUtils.hasText(issuer)) {
            return false;
        }
        // The secret travels to this address, so only HTTPS is accepted; a trailing slash would double up.
        return issuer.startsWith(KeycloakConstant.HTTPS_PREFIX) && !issuer.endsWith(KeycloakConstant.PATH_SEPARATOR);
    }

    /**
     * Tells whether the operator left every setting empty.
     */
    private boolean hasNoSettingAtAll() {
        // Any one setting means the operator meant to turn the login on.
        if (StringUtils.hasText(issuer) || StringUtils.hasText(clientId) || StringUtils.hasText(clientSecret)) {
            return false;
        }
        return organizationIds.isEmpty();
    }

    /**
     * Tells whether the organization is named here and signs in at the service account's own realm.
     */
    private boolean isNamedOrganizationAtOwnIssuer(UUID organizationId, String issuerAddress) {
        // Only the organizations the operator named may have Macs registered.
        if (!organizationIds.contains(organizationId)) {
            return false;
        }
        // An unset issuer binds as blank text, and blank text serves no one.
        if (!StringUtils.hasText(issuer)) {
            return false;
        }
        // The account's own issuer is compared exactly.
        return issuer.equals(issuerAddress);
    }
}
