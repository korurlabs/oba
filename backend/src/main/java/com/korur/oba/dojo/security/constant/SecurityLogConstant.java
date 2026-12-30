package com.korur.oba.dojo.security.constant;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK

// 4. Internal

/**
 * Log messages of the current-user resolution, the RequiredUserAccess check, the API token filter and
 * the Skills machine token filter. They carry token ids, never a token.
 *
 * Kept final with a private constructor to prevent instantiation or extension.
 */
public final class SecurityLogConstant {

    private SecurityLogConstant() {
    }

    // --- Current user ---
    public static final String NO_JWT_AUTHENTICATION = "No JWT authentication in the security context";
    public static final String JWT_SUBJECT_MISSING = "The JWT has no sub claim";
    public static final String RESOLVED_CURRENT_USER = "Resolved current user {} for keycloakId {}";
    public static final String RESOLVED_API_TOKEN_USER = "Resolved current user {} for {} token {}";
    public static final String API_TOKEN_USER_NOT_FOUND = "No user {} for {} token {}";

    // --- RequiredUserAccess check ---
    public static final String ACCESS_DENIED_UNANNOTATED =
            "RequiredUserAccess check failed: handler {} on path {} declares no RequiredUserAccess and the path is not listed";
    public static final String USER_ROLE_DENIED =
            "RequiredUserAccess check failed: user {} has role {}, {} is required on path {}";
    public static final String ROLE_CHECK_PASSED = "RequiredUserAccess check passed: user {} has role {}, {} is required";
    public static final String ACCESS_DENIED_UNANNOTATED_FOR_TOKEN =
            "RequiredUserAccess check failed: handler {} on {} {} declares no RequiredUserAccess and is not exempt for {} tokens";
    public static final String ACCESS_DENIED_AUTHENTICATION_UNSUPPORTED =
            "RequiredUserAccess check failed: handler {} on path {} was reached with an unsupported authentication {}";

    // --- API token filter ---
    public static final String API_TOKEN_MISSING = "Reserved token path {} {} called without a token of an accepted kind";
    public static final String API_TOKEN_ON_FOREIGN_PATH = "{} token refused on {} {}: the path is reserved for {} tokens";
    public static final String API_TOKEN_OUTSIDE_RESERVED_PATHS = "{} token refused on {} {}: outside the paths of its kind";
    public static final String API_TOKEN_REFUSED = "{} token refused on {} {}: {}";
    public static final String API_TOKEN_ON_REFUSED_PATH = "{} token {} of user {} refused on {} {}: the path is refused to its kind with {}";
    public static final String API_TOKEN_AUTHENTICATED = "{} token {} of user {} authenticated on {} {}";
    public static final String API_TOKEN_BODY_TOO_LARGE = "Body of {} {} with token {} exceeds {} bytes";
    public static final String API_TOKEN_RATE_LIMITED = "{} token {} of user {} refused on {} {}: more than {} requests in a minute";
    public static final String API_TOKEN_ERROR_WRITE_FAILED = "Could not write the error response of {} {}";

    // --- Skills machine token kind ---
    public static final String MACHINE_NOT_ACTIVE = "SKILLS_MACHINE token {} refused: machine {} of organization {} is not ACTIVE";

    // --- Alertmanager webhook filter: one line per call with the method, the URI, the remote address and
    // the outcome, which names the external token when that one matched; the bearer token is never part
    // of it ---
    public static final String WEBHOOK_AUTHENTICATION = "Alertmanager webhook {} {} from {}: {}";
    public static final String OUTCOME_AUTHENTICATED = "AUTHENTICATED";
    public static final String OUTCOME_AUTHENTICATED_EXTERNAL = "AUTHENTICATED_EXTERNAL";
    public static final String OUTCOME_REJECTED = "REJECTED";

    // --- GitHub webhook filter: one line per delivery with the method, the URI, the remote address, the
    // delivery id and the outcome; neither the secret nor the signature is part of it ---
    public static final String GITHUB_WEBHOOK_AUTHENTICATION = "GitHub webhook {} {} from {}, delivery {}: {}";
    public static final String OUTCOME_NOT_CONFIGURED = "REJECTED_NOT_CONFIGURED";
    public static final String OUTCOME_SIGNATURE_MISSING = "REJECTED_SIGNATURE_MISSING";
    public static final String OUTCOME_BODY_TOO_LARGE = "REJECTED_BODY_TOO_LARGE";
    public static final String OUTCOME_SIGNATURE_MISMATCH = "REJECTED_SIGNATURE_MISMATCH";

    // --- Ulak ACME filters: one line per request with the method, the URI and the outcome; neither the JWS
    // nor its payload is part of it ---
    public static final String ULAK_ACME_AUTHENTICATION = "Ulak ACME {} {}: {}";
    public static final String OUTCOME_CONNECTION_UNKNOWN = "REJECTED_CONNECTION_UNKNOWN";
    public static final String OUTCOME_JWS_REFUSED = "REJECTED_JWS";
    public static final String ULAK_ACME_BODY_TOO_LARGE = "Ulak ACME {} {}: body above {} bytes, declared {}";

    // --- Euro Office editor filter: one line per request with the method, the URI, the remote address and
    // the outcome; neither the secret nor the token is part of it ---
    public static final String EURO_OFFICE_AUTHENTICATION = "Euro Office request {} {} from {}: {}";
    public static final String OUTCOME_TOKEN_MISSING = "REJECTED_TOKEN_MISSING";
    public static final String OUTCOME_TOKEN_REFUSED = "REJECTED_TOKEN_REFUSED";
    public static final String OUTCOME_PAYLOAD_MISSING = "REJECTED_PAYLOAD_MISSING";
    public static final String OUTCOME_PATH_MISMATCH = "REJECTED_PATH_MISMATCH";

    // --- LiveKit webhook filter: one line per webhook with the method, the URI, the remote address and the
    // outcome; neither the secret, the token nor the body is part of it ---
    public static final String LIVEKIT_WEBHOOK_AUTHENTICATION = "LiveKit webhook {} {} from {}: {}";

    // --- Ulak MDM signature filter: one line per request with the method, the URI and the outcome; neither
    // the body nor the signature is part of it ---
    public static final String ULAK_MDM_AUTHENTICATION = "Ulak MDM request {} {}: {}";
    public static final String ULAK_MDM_BODY_TOO_LARGE = "Body of Ulak MDM request {} {} refused: declared {} bytes, limit {} bytes";
    public static final String ULAK_MDM_ERROR_WRITE_FAILED = "Writing the refusal of Ulak MDM request {} {} failed";
    public static final String OUTCOME_SIGNATURE_REFUSED = "REJECTED_SIGNATURE_REFUSED";

    // --- Ulak Cloudflare posture filter: one info or warn line per request with the method, the URI and the
    // outcome, and observe lines for its steps; neither the Access token nor the caller's organization is part
    // of any ---
    public static final String CLOUDFLARE_POSTURE_AUTHENTICATION = "Cloudflare posture request {} {}: {}";
    public static final String CLOUDFLARE_POSTURE_CHECKING = "Checking Cloudflare posture request {} {}";
    public static final String CLOUDFLARE_POSTURE_CHECKED = "Checked Cloudflare posture request {} {}, passing it on";
    public static final String CLOUDFLARE_ACCESS_TOKEN_READING = "Reading the Access token of a Cloudflare posture request";
    public static final String CLOUDFLARE_ACCESS_TOKEN_READ = "Read the Access token of a Cloudflare posture request, usable: {}";
    public static final String CLOUDFLARE_POSTURE_CALLER_FINDING = "Finding the trusted caller of a Cloudflare posture request";
    public static final String CLOUDFLARE_POSTURE_CALLER_FOUND = "Found the trusted caller of a Cloudflare posture request: {}";
    public static final String CLOUDFLARE_POSTURE_CALLER_AUTHENTICATING =
            "Authenticating the caller of a Cloudflare posture request";

    // --- Multipart size filter: method, path, declared length and limit; nothing of the body ---
    public static final String MULTIPART_TOO_LARGE = "Multipart body of {} {} refused: declared {} bytes, limit {} bytes";
    public static final String MULTIPART_COUNTED_TOO_LARGE = "Multipart body of {} {} refused: counted {} bytes, limit {} bytes";
    public static final String MULTIPART_PART_DELETE_FAILED = "Deleting a part of a refused multipart body failed: {} {}";
    public static final String MULTIPART_ERROR_WRITE_FAILED = "Writing the multipart size refusal failed: {} {}";
}
