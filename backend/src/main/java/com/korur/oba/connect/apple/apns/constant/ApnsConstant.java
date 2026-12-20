package com.korur.oba.connect.apple.apns.constant;

// 3. Java SDK
import java.time.Duration;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Endpoint, headers, answers and limits of the MDM pushes Ulak sends to Apple's push service.
 * Kept final with a private constructor to prevent instantiation or extension.
 */
public final class ApnsConstant {

    private ApnsConstant() {
        throw new UnsupportedOperationException("Constant class should not be instantiated");
    }

    // ── Request ─────────────────────────────────────────────────────────────
    // MDM push certificates are production certificates: Apple has no sandbox for MDM.
    public static final String DEVICE_URL_PREFIX = "https://api.push.apple.com:443/3/device/";
    public static final String HEADER_TOPIC = "apns-topic";
    // Apple requires the mdm push type, with the topic of the push certificate, for a push that tells a
    // managed device to contact its MDM server.
    public static final String HEADER_PUSH_TYPE = "apns-push-type";
    public static final String PUSH_TYPE_MDM = "mdm";
    // 10 delivers at once; a queued lock or erase must not wait for the Mac's power schedule.
    public static final String HEADER_PRIORITY = "apns-priority";
    public static final String PRIORITY_IMMEDIATE = "10";
    public static final String PAYLOAD_MAGIC_FIELD = "mdm";
    public static final Duration CONNECT_TIMEOUT = Duration.ofSeconds(10);
    public static final Duration REQUEST_TIMEOUT = Duration.ofSeconds(15);

    // ── Busy or failing service ─────────────────────────────────────────────
    // Apple asks providers to retry these later; the client answers UNAVAILABLE and the outbox waits.
    public static final int STATUS_TOO_MANY_REQUESTS = 429;
    public static final int STATUS_FIRST_SERVER_ERROR = 500;

    // ── Answers ─────────────────────────────────────────────────────────────
    public static final int STATUS_OK = 200;
    public static final int STATUS_BAD_REQUEST = 400;
    public static final int STATUS_FORBIDDEN = 403;
    // The token is no longer active for the topic.
    public static final int STATUS_UNREGISTERED = 410;
    public static final Pattern REASON = Pattern.compile("\"reason\"\\s*:\\s*\"([A-Za-z]+)\"");
    // 400 reasons that mean the device token itself can never be delivered to.
    public static final Set<String> TOKEN_REJECTED_REASONS = Set.of("BadDeviceToken", "DeviceTokenNotForTopic");
    // 403 reasons that mean Apple refuses the client certificate: expired, revoked or of another
    // environment.
    public static final Set<String> CERTIFICATE_REJECTED_REASONS =
            Set.of("BadCertificate", "BadCertificateEnvironment", "Forbidden");

    // ── Device token ────────────────────────────────────────────────────────
    // APNs addresses a device by its token in hex; a token kept as the base64 the Mac sent is converted.
    public static final Pattern HEX_TOKEN = Pattern.compile("^[0-9a-fA-F]{16,400}$");
    // Logs show only this many characters of a token, enough to tell two Macs apart.
    public static final int TOKEN_LOG_PREFIX_LENGTH = 6;
    public static final String TOKEN_LOG_ELLIPSIS = "...";

    // ── TLS ─────────────────────────────────────────────────────────────────
    public static final String KEY_STORE_TYPE = "PKCS12";
    public static final String KEY_ENTRY_ALIAS = "apns";
    public static final String TLS_PROTOCOL = "TLS";
    public static final String FINGERPRINT_ALGORITHM = "SHA-256";
    // A connection that pushed nothing for this long loses its client; the next push builds a new one.
    public static final Duration CLIENT_IDLE_EVICTION = Duration.ofHours(1);

    // ── Stored credentials ──────────────────────────────────────────────────
    public static final String CERTIFICATE_LABEL = "APNs certificate";
    public static final String PRIVATE_KEY_LABEL = "APNs private key";
}
