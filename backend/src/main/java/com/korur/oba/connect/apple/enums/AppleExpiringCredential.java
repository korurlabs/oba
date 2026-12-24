package com.korur.oba.connect.apple.enums;

// 4. Internal
import com.korur.oba.connect.apple.exception.ExceptionDomainAppleError;

/**
 * Purpose:
 * The credentials of an Apple connection that end on a date: the two the admin brings from Apple and
 * the four key pairs Ulak generated with the connection.
 *
 * Bigger picture:
 * The daily check compares each one's end with the current time. An ended credential sets the connection
 * FAILING with its own error code, and one that ends within the alert lead opens a ticket whose incident
 * key carries the credential's short name, so each credential of a connection has at most one open
 * ticket. The ticket text says what stops working and what to do.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-20
 * @updated 2026-12-20
 */
public enum AppleExpiringCredential {

    APNS_CERTIFICATE("apns", "Apple push certificate", ExceptionDomainAppleError.STA_APPLE_APNS_CERTIFICATE_EXPIRED,
            "Without it the Admin app cannot wake any Mac, so no command reaches the Macs.",
            "Renew it in the Admin app under Integrations > Apple: download a new push request, renew the "
                    + "certificate at identity.apple.com with the same Apple Account and upload it."),

    ABM_TOKEN("abm-token", "Apple Business server token", ExceptionDomainAppleError.STA_APPLE_ABM_TOKEN_EXPIRED,
            "Without it the Admin app cannot read which Macs Apple Business assigned to it, so no new Mac enrolls.",
            "Download a new server token for the MDM server in Apple Business and upload it in the Admin app "
                    + "under Integrations > Apple."),

    ABM_CERTIFICATE("abm-cert", "Apple Business token certificate",
            ExceptionDomainAppleError.STA_APPLE_ABM_CERTIFICATE_EXPIRED,
            "Apple Business encrypts the server token to this certificate, so no new server token can be read.",
            "The Admin app does not roll this certificate over by itself yet; plan its rollover with the "
                    + "maintainers of the app."),

    DEVICE_CA("device-ca", "Device CA", ExceptionDomainAppleError.STA_APPLE_DEVICE_CA_EXPIRED,
            "Every Mac's identity is issued by this CA, so no Mac can enroll or renew its identity.",
            "The Admin app does not roll this CA over by itself yet; plan its rollover with the maintainers of "
                    + "the app."),

    PROFILE_SIGNER("profile", "Profile signing certificate",
            ExceptionDomainAppleError.STA_APPLE_PROFILE_SIGNER_EXPIRED,
            "Every profile the Admin app sends is signed with it, so Macs refuse new profiles.",
            "The Admin app does not roll this certificate over by itself yet; plan its rollover with the "
                    + "maintainers of the app."),

    FILEVAULT_ESCROW("escrow", "FileVault escrow certificate",
            ExceptionDomainAppleError.STA_APPLE_FILEVAULT_ESCROW_EXPIRED,
            "Macs encrypt their FileVault recovery keys to it, so new recovery keys may no longer be escrowed.",
            "The Admin app does not roll this certificate over by itself yet; plan its rollover with the "
                    + "maintainers of the app.");

    private final String incidentKeyName;
    private final String displayName;
    private final ExceptionDomainAppleError expiredError;
    private final String consequence;
    private final String action;

    AppleExpiringCredential(String incidentKeyName, String displayName, ExceptionDomainAppleError expiredError,
                            String consequence, String action) {
        this.incidentKeyName = incidentKeyName;
        this.displayName = displayName;
        this.expiredError = expiredError;
        this.consequence = consequence;
        this.action = action;
    }

    /**
     * @return the short name in the incident key; at most 9 characters, so the key fits its column
     */
    public String getIncidentKeyName() {
        return incidentKeyName;
    }

    /**
     * @return the name an admin knows the credential by
     */
    public String getDisplayName() {
        return displayName;
    }

    /**
     * @return the error stored as the connection's last error once the credential has ended
     */
    public ExceptionDomainAppleError getExpiredError() {
        return expiredError;
    }

    /**
     * @return what stops working when the credential ends
     */
    public String getConsequence() {
        return consequence;
    }

    /**
     * @return what the admin does before it ends
     */
    public String getAction() {
        return action;
    }
}
