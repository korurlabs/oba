package com.korur.oba.connect.apple.properties;

// 1. Framework-level
import org.springframework.util.StringUtils;

// 2. Third-party
import lombok.Getter;
import lombok.Setter;

// 3. Java SDK
import java.util.UUID;

// 4. Internal

/**
 * The Apple and device credentials of Ulak as configured, bound from the prefix "oba.integrations.apple".
 *
 * Every key defaults to empty so the application starts without Mac management. Each certificate and key is
 * a raw PEM or the base64 of one; they are read and checked once at startup by
 * {@link com.korur.oba.connect.apple.helper.AppleCredentialProvider}, which is what other code uses.
 * One set of Apple credentials serves exactly one organization, so the organization is configuration, not data.
 * The class has no toString on purpose: most fields are private keys.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-20
 * @updated 2026-12-20
 */
@Getter
@Setter
public class AppleProperties {

    // The only organization whose Macs Ulak manages.
    private UUID organizationId;

    // The public https origin Macs reach the ACME endpoints at, compared with the url of every ACME request.
    private String acmeBaseUrl;

    // The MDM push certificate Apple issued, its private key and its topic. Never logged.
    private String apnsCertificate;
    private String apnsPrivateKey;
    private String apnsTopic;

    // Base64 of the S/MIME server token downloaded from Apple Business Manager and the key that decrypts it.
    private String abmServerToken;
    private String abmTokenKey;

    // Signs configuration profiles. Never logged.
    private String profileSigningCertificate;
    private String profileSigningKey;

    // Issues the device identity certificates Macs authenticate with. Never logged.
    private String deviceCaCertificate;
    private String deviceCaKey;

    // Macs encrypt their FileVault recovery key to this certificate; only its key decrypts it. Never logged.
    private String filevaultEscrowCertificate;
    private String filevaultEscrowKey;

    /**
     * Tells whether Ulak can enroll and manage Macs: an organization and the ACME address are named, and the
     * device CA, the profile signer and the APNs identity are set. Whether each set value is valid is checked
     * at startup, which refuses to start otherwise.
     *
     * @return true when every credential enrollment needs is set
     */
    public boolean isConfigured() {
        return organizationId != null
                && StringUtils.hasText(acmeBaseUrl)
                && StringUtils.hasText(deviceCaCertificate)
                && StringUtils.hasText(profileSigningCertificate)
                && StringUtils.hasText(apnsCertificate);
    }

    /**
     * Tells whether the given organization's Macs are managed with these credentials.
     *
     * @param candidateOrganizationId the organization of the request
     * @return true when Ulak is configured for exactly this organization
     */
    public boolean isEnabledFor(UUID candidateOrganizationId) {
        return isConfigured() && organizationId.equals(candidateOrganizationId);
    }
}
