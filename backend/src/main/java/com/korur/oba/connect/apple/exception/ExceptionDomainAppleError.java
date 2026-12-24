package com.korur.oba.connect.apple.exception;

// 4. Internal
import com.korur.oba.dojo.exception.enums.ExceptionCategory;
import com.korur.oba.dojo.exception.enums.ExceptionDomainError;

/**
 * Domain-specific error codes for the Apple connect domain (APL).
 *
 * The not found and state codes answer the administrator's requests on the organization's one
 * connection. The API codes answer an administrator who uploaded a key or certificate Ulak cannot use, so the
 * upload can be fixed, and a Mac whose ACME request is too large to be checked. The internal codes mark
 * a stored or generated credential that no longer reads, which only a server fault explains. The state code
 * marks a connection that cannot push yet. The upstream codes mark a call to Apple that failed, or a push
 * Apple refused or did not take. No code names the value, and the log line before each refusal names which
 * credential was read.
 */
public enum ExceptionDomainAppleError implements ExceptionDomainError {

    // ── Not found (APL_NOT) ─────────────────────────────────────────────────
    NOT_APPLE_CONNECTION_FOUND("APL_NOT_001", "Apple connection not found.", ExceptionCategory.NOT),
    NOT_APPLE_ACME_ORDER_FOUND("APL_NOT_002", "ACME order not found.", ExceptionCategory.NOT),

    // ── State (APL_STA) ─────────────────────────────────────────────────────
    STA_APPLE_CONNECTION_EXISTS("APL_STA_001",
            "This organization already has an Apple connection.", ExceptionCategory.STA),
    STA_APPLE_CONNECTION_IN_USE("APL_STA_002",
            "Macs of this organization are still enrolled, so the Apple connection cannot be deleted.",
            ExceptionCategory.STA),
    STA_APPLE_MDM_VENDOR_NOT_CONFIGURED("APL_STA_003",
            "The Admin app has no MDM vendor certificate yet, so no push certificate request can be signed.",
            ExceptionCategory.STA),
    STA_APPLE_APNS_REQUEST_MISSING("APL_STA_004",
            "No push certificate request is waiting. Download a new request, upload it at Apple, then upload its "
                    + "certificate.", ExceptionCategory.STA),
    STA_APPLE_ACME_NOT_CONFIGURED("APL_STA_006",
            "The Admin app has no public device address yet, so no enrollment profile can be made.", ExceptionCategory.STA),
    STA_APPLE_APNS_TOPIC_MISSING("APL_STA_007",
            "The Apple connection has no push certificate yet, so no enrollment profile can be made.",
            ExceptionCategory.STA),
    // The expired codes are stored as the connection's last error by the daily check; each names the
    // credential, so the admin knows which renewal brings the connection back.
    STA_APPLE_APNS_CERTIFICATE_EXPIRED("APL_STA_008",
            "The push certificate has expired. Renew it at Apple and upload it again.", ExceptionCategory.STA),
    STA_APPLE_ABM_TOKEN_EXPIRED("APL_STA_009",
            "The Apple Business server token has expired. Download a new one in Apple Business and upload it.",
            ExceptionCategory.STA),
    STA_APPLE_ABM_CERTIFICATE_EXPIRED("APL_STA_010",
            "The certificate Apple Business encrypts the server token to has expired.", ExceptionCategory.STA),
    STA_APPLE_DEVICE_CA_EXPIRED("APL_STA_011",
            "The device CA certificate has expired.", ExceptionCategory.STA),
    STA_APPLE_PROFILE_SIGNER_EXPIRED("APL_STA_012",
            "The profile signing certificate has expired.", ExceptionCategory.STA),
    STA_APPLE_FILEVAULT_ESCROW_EXPIRED("APL_STA_013",
            "The FileVault escrow certificate has expired.", ExceptionCategory.STA),

    // ── API (APL_API) ───────────────────────────────────────────────────────
    API_APPLE_PRIVATE_KEY_UNREADABLE("APL_API_001",
            "The private key could not be read. Upload an unencrypted PEM in PKCS#8, PKCS#1 or SEC1, raw or base64.",
            ExceptionCategory.API),
    API_APPLE_CERTIFICATE_UNREADABLE("APL_API_002",
            "The certificate could not be read. Upload an X.509 certificate PEM, raw or base64.",
            ExceptionCategory.API),
    API_APPLE_KEY_ALGORITHM_UNSUPPORTED("APL_API_003",
            "The private key is neither an RSA nor an EC key.", ExceptionCategory.API),
    API_APPLE_KEY_CERTIFICATE_MISMATCH("APL_API_004",
            "The private key does not belong to the certificate.", ExceptionCategory.API),
    API_APPLE_ABM_SERVER_TOKEN_UNREADABLE("APL_API_005",
            "The server token could not be read. Upload the .p7m file Apple Business gave for this connection's "
                    + "certificate, as downloaded.",
            ExceptionCategory.API),
    API_APPLE_APNS_TOPIC_CHANGED("APL_API_006",
            "The push certificate is for another topic than this connection's. Renew the certificate with the "
                    + "Apple Account that created the first one.", ExceptionCategory.API),
    API_APPLE_APNS_TOPIC_MISSING("APL_API_007",
            "The certificate is not an MDM push certificate: its subject has no com.apple.mgmt. topic.",
            ExceptionCategory.API),
    API_APPLE_ACME_BODY_TOO_LARGE("APL_API_008",
            "The ACME request body is larger than the limit.", ExceptionCategory.API),
    API_APPLE_ACME_PAYLOAD_MALFORMED("APL_API_009",
            "The ACME request payload could not be read.", ExceptionCategory.API),
    API_APPLE_ACME_ACCOUNT_MISSING("APL_API_010",
            "No ACME account exists for this key.", ExceptionCategory.API),
    API_APPLE_ACME_IDENTIFIER_REJECTED("APL_API_011",
            "The order must name one permanent-identifier with a live ClientIdentifier.", ExceptionCategory.API),
    API_APPLE_ACME_ATTESTATION_REFUSED("APL_API_012",
            "The device attestation does not verify for this order.", ExceptionCategory.API),
    API_APPLE_ACME_ORDER_EXPIRED("APL_API_013", "The ACME order has expired.", ExceptionCategory.API),
    API_APPLE_ACME_CSR_REFUSED("APL_API_014",
            "The certificate request is unreadable, unsigned or not for the attested key.", ExceptionCategory.API),
    API_APPLE_ACME_ORDER_NOT_READY("APL_API_015",
            "The ACME order is not ready to be finalized.", ExceptionCategory.API),
    API_APPLE_ACME_POST_AS_GET_PAYLOAD("APL_API_018",
            "A POST-as-GET request must have an empty payload.", ExceptionCategory.API),
    // Answered with 413: a Mac's message is refused above its limit before the signature is checked.
    API_APPLE_MDM_BODY_TOO_LARGE("APL_API_016", "The device message is larger than allowed.",
            ExceptionCategory.API),
    // A Mac's message is an XML property list; anything else, or one with its own entity declarations, is refused.
    API_APPLE_MDM_MESSAGE_UNREADABLE("APL_API_017", "The device message could not be read.",
            ExceptionCategory.API),

    // ── State (APL_STA) ─────────────────────────────────────────────────────
    STA_APPLE_APNS_CERTIFICATE_MISSING("APL_STA_005",
            "The Apple connection has no push certificate yet, so no Mac can be woken.", ExceptionCategory.STA),

    // ── Upstream (APL_UPS) ──────────────────────────────────────────────────
    UPS_APPLE_UNREACHABLE("APL_UPS_001", "Apple could not be reached.", ExceptionCategory.UPS),
    UPS_APPLE_REFUSED("APL_UPS_002", "Apple refused the request.", ExceptionCategory.UPS),
    UPS_APPLE_ANSWER_UNREADABLE("APL_UPS_003", "Apple's answer could not be read.", ExceptionCategory.UPS),
    UPS_APPLE_APNS_CERTIFICATE_REJECTED("APL_UPS_004",
            "Apple refused the push certificate of the Apple connection. Renew it under Integrations > Apple.",
            ExceptionCategory.UPS),
    UPS_APPLE_APNS_UNAVAILABLE("APL_UPS_005",
            "Apple's push service could not be reached or was busy.", ExceptionCategory.UPS),
    UPS_APPLE_APNS_PUSH_REFUSED("APL_UPS_006", "Apple refused the push.", ExceptionCategory.UPS),
    UPS_APPLE_ABM_CURSOR_EXPIRED("APL_UPS_007",
            "Apple no longer accepts the device list position, so the list is read again from the start.",
            ExceptionCategory.UPS),
    UPS_APPLE_ABM_PROFILE_NOT_ASSIGNED("APL_UPS_008",
            "Apple did not assign the enrollment profile to this Mac. Check that the Mac is assigned to this "
                    + "connection's MDM server in Apple Business.", ExceptionCategory.UPS),

    // ── Internal (APL_INT) ──────────────────────────────────────────────────
    INT_APPLE_STORED_CREDENTIAL_UNREADABLE("APL_INT_001",
            "A stored Apple credential could not be read.", ExceptionCategory.INT),
    INT_APPLE_STORED_KEY_CERTIFICATE_MISMATCH("APL_INT_002",
            "A stored Apple private key does not belong to its certificate.", ExceptionCategory.INT),
    INT_APPLE_KEY_GENERATION_FAILED("APL_INT_003",
            "The key pairs of the Apple connection could not be generated.", ExceptionCategory.INT),
    INT_APPLE_APNS_REQUEST_FAILED("APL_INT_004",
            "The push certificate request could not be created.", ExceptionCategory.INT),
    INT_APPLE_PROFILE_SIGNING_FAILED("APL_INT_005",
            "A configuration profile could not be signed.", ExceptionCategory.INT),
    INT_APPLE_ACME_ISSUANCE_FAILED("APL_INT_006",
            "The Mac identity certificate could not be issued.", ExceptionCategory.INT),
    INT_APPLE_ACME_ACCOUNT_KEY_UNREADABLE("APL_INT_007",
            "A verified ACME account key could not be read.", ExceptionCategory.INT);

    private final String code;
    private final String message;
    private final ExceptionCategory category;

    ExceptionDomainAppleError(String code, String message, ExceptionCategory category) {
        this.code = code;
        this.message = message;
        this.category = category;
    }

    @Override
    public String getCode() {
        return code;
    }

    @Override
    public String getMessage() {
        return message;
    }

    @Override
    public ExceptionCategory getCategory() {
        return category;
    }
}
