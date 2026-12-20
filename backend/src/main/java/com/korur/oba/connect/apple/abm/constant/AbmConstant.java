package com.korur.oba.connect.apple.abm.constant;

// 3. Java SDK
import java.time.Duration;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Addresses, headers and limits of Apple's device enrollment service (Apple Business Manager's
 * device assignment API), and the shape of the server token Apple Business gives.
 * Kept final with a private constructor to prevent instantiation or extension.
 */
public final class AbmConstant {

    private AbmConstant() {
        throw new UnsupportedOperationException("Constant class should not be instantiated");
    }

    // ── Service ─────────────────────────────────────────────────────────────
    public static final String BASE_URL = "https://mdmenrollment.apple.com";
    public static final String SESSION_PATH = "/session";
    public static final String ACCOUNT_PATH = "/account";
    public static final String FETCH_DEVICES_PATH = "/server/devices";
    public static final String SYNC_DEVICES_PATH = "/devices/sync";
    public static final String PROFILE_PATH = "/profile";
    public static final String PROFILE_DEVICES_PATH = "/profile/devices";
    // Device list reads take a cursor; Apple answers 400 with one of these words for a cursor it no longer
    // accepts, and the list must then be read again from the start.
    public static final Set<String> DEVICE_LIST_PATHS = Set.of(FETCH_DEVICES_PATH, SYNC_DEVICES_PATH);
    public static final List<String> CURSOR_REFUSALS = List.of("EXPIRED_CURSOR", "INVALID_CURSOR");

    // ── Enrollment profile ──────────────────────────────────────────────────
    // The name Setup Assistant shows for the organization's management.
    public static final String PROFILE_NAME = "Ulak";
    // Setup Assistant posts the Mac's signed MachineInfo here; the connection id is how it reaches its
    // organization.
    public static final String ENROLL_URL_FORMAT = "%s/ulak/mdm/%s/enroll";

    // ── Headers ─────────────────────────────────────────────────────────────
    public static final String SESSION_HEADER = "X-ADM-Auth-Session";
    public static final String PROTOCOL_VERSION_HEADER = "X-Server-Protocol-Version";
    // Version 3 answers every call Ulak makes; later versions add per-device throttling of profile
    // assignment, which Ulak would then have to retry device by device.
    public static final String PROTOCOL_VERSION = "3";
    // Apple refuses a call without a User-Agent.
    public static final String USER_AGENT = "Ulak-MDM/1.0";
    public static final String CONTENT_TYPE_JSON = "application/json;charset=UTF8";

    // ── OAuth 1.0a of the session call ──────────────────────────────────────
    public static final String OAUTH_REALM = "ADM";
    public static final String OAUTH_SIGNATURE_METHOD = "HMAC-SHA1";
    public static final String OAUTH_VERSION = "1.0";
    public static final String HMAC_ALGORITHM = "HmacSHA1";
    public static final int OAUTH_NONCE_BYTES = 16;

    // ── Limits ──────────────────────────────────────────────────────────────
    public static final Duration CONNECT_TIMEOUT = Duration.ofSeconds(10);
    public static final Duration READ_TIMEOUT = Duration.ofSeconds(30);
    // A page of 1000 devices is far below this; anything larger is not an answer Apple publishes.
    public static final int MAX_ANSWER_BYTES = 4 * 1024 * 1024;
    // Apple's largest page; fewer calls for the same list.
    public static final int DEVICE_PAGE_LIMIT = 1000;
    // Too many requests and service unavailable: Apple did not process the call and asks to come back.
    public static final Set<Integer> RETRIED_STATUSES = Set.of(429, 503);
    // Attempts of one call answered 429 or 503, the first included.
    public static final int MAX_ATTEMPTS = 3;
    public static final Duration FIRST_BACKOFF = Duration.ofSeconds(1);
    // A wait Apple asks for beyond this keeps a request thread too long, so the call fails instead.
    public static final Duration MAX_RETRY_AFTER = Duration.ofSeconds(10);

    // ── Server token ────────────────────────────────────────────────────────
    public static final String SERVER_TOKEN_LABEL = "ABM server token";
    // Names of the connection's ABM pair in refusals of a stored value, as the key generator names them.
    public static final String TOKEN_PRIVATE_KEY_LABEL = "Apple Business token private key";
    public static final String TOKEN_CERTIFICATE_LABEL = "Apple Business token certificate";
    // Maximum size of the uploaded .p7m; Apple Business gives about 5 KB, the rest is headroom for a
    // file a mail client or browser re-wrapped. The file is read whole into memory, so the limit stays small.
    public static final long SERVER_TOKEN_UPLOAD_MAX_BYTES = 64L * 1024;
    public static final String PART_FILE = "file";
    public static final String FILE_REQUIRED_MESSAGE = "The file part must be the non-empty .p7m server token";
    public static final String FIELD_LIMIT_BYTES = "limitBytes";
    // The file holds MIME headers, a blank line and the base64 of the CMS envelope; the decrypted
    // envelope holds the same, around the token's JSON.
    public static final Pattern MIME_HEADER_END = Pattern.compile("\\r?\\n\\r?\\n");
    public static final String MIME_HEADER_MARKER = "Content-Type:";
    public static final Pattern WHITESPACE = Pattern.compile("\\s");
    // Apple's decrypted token part holds the JSON between these marker lines, wrapped at 76 characters.
    public static final String MESSAGE_BEGIN_MARKER = "-----BEGIN MESSAGE-----";
    public static final String MESSAGE_END_MARKER = "-----END MESSAGE-----";
    public static final Pattern LINE_BREAK = Pattern.compile("\\r?\\n|\\r");
}
