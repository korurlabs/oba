package com.korur.oba.connect.apple.constant.validator;

/**
 * Log message constants for the ACME order checks. They name ids and counts, never a ClientIdentifier.
 * Kept final with a private constructor to prevent instantiation or extension.
 */
public final class AppleAcmeOrderValidatorLogConstant {

    private AppleAcmeOrderValidatorLogConstant() {
        throw new UnsupportedOperationException("Constant class should not be instantiated");
    }

    public static final String IDENTIFIERS_REFUSED = "Refused ACME order identifiers of account {}: count={}";
    public static final String REQUEST_NOT_LIVE = "Refused an ACME order of account {}: no live enrollment request";
    public static final String ORDER_NOT_FOUND = "ACME order {} not found for account {}";
    public static final String POST_AS_GET_PAYLOAD_REFUSED =
            "Refused a POST-as-GET of ACME {} for account {}: the payload is not empty";
    public static final String ORDER_EXPIRED = "Refused ACME order {}: expired";
    public static final String CSR_MISSING = "Certificate request of ACME order {} refused: missing";
    public static final String CSR_SIGNATURE_INVALID = "Certificate request of ACME order {} refused: bad signature";
    public static final String CSR_KEY_NOT_ATTESTED =
            "Certificate request of ACME order {} refused: not for the attested key";
    public static final String ATTESTATION_MISMATCH =
            "Refused the attestation of ACME order {}: fresh={}, serialMatches={}, udidPresent={}";
    public static final String ORDER_NOT_READY = "ACME order {} cannot be finalized: status={}";
    public static final String CERTIFICATE_NOT_ISSUED = "ACME order {} has no certificate: status={}";
}
