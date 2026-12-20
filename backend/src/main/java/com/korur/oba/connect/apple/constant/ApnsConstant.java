package com.korur.oba.connect.apple.constant;

// 3. Java SDK
import java.util.List;

/**
 * Names, sizes and formats of an Apple connection's push (APNs) credentials: the vendor-signed request the
 * admin uploads at identity.apple.com and the push certificate Apple issues for it.
 * Kept final with a private constructor to prevent instantiation or extension.
 */
public final class ApnsConstant {

    private ApnsConstant() {
        throw new UnsupportedOperationException("Constant class should not be instantiated");
    }

    // ── Push key ────────────────────────────────────────────────────────────
    // Apple issues MDM push certificates for RSA 2048 keys; a new pair is made for every request.
    public static final String KEY_ALGORITHM = "RSA";
    public static final int KEY_SIZE = 2048;
    public static final String CSR_COMMON_NAME = "Ulak MDM Push";

    // ── Vendor-signed request ───────────────────────────────────────────────
    // The plist Apple's push certificate portal reads: the CSR as base64 DER, the vendor certificate with
    // Apple's intermediate and root as concatenated PEM, and the base64 SHA-256 RSA signature of the CSR
    // DER by the vendor key. The uploaded file is the base64 of the whole XML plist.
    public static final String PLIST_KEY_CSR = "PushCertRequestCSR";
    public static final String PLIST_KEY_CERTIFICATE_CHAIN = "PushCertCertificateChain";
    public static final String PLIST_KEY_SIGNATURE = "PushCertSignature";
    public static final String PLIST_HEADER = "<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n"
            + "<!DOCTYPE plist PUBLIC \"-//Apple//DTD PLIST 1.0//EN\" "
            + "\"http://www.apple.com/DTDs/PropertyList-1.0.dtd\">\n"
            + "<plist version=\"1.0\">\n<dict>\n";
    public static final String PLIST_ENTRY = "\t<key>%s</key>\n\t<string>%s</string>\n";
    public static final String PLIST_FOOTER = "</dict>\n</plist>\n";
    public static final String REQUEST_FILE_NAME = "ulak-apns-request.txt";

    // Apple's public intermediates that issue MDM vendor certificates, and the roots above them, bundled so
    // a request never depends on downloading them; the one that issued the vendor certificate is chosen.
    public static final List<String> APPLE_CA_RESOURCES = List.of(
            "apple/ca/apple-wwdr-ca-g3.cer",
            "apple/ca/apple-wwdr-ca-g4.cer",
            "apple/ca/apple-wwdr-ca-g5.cer",
            "apple/ca/apple-wwdr-ca-g6.cer",
            "apple/ca/apple-root-ca.cer",
            "apple/ca/apple-root-ca-g3.cer");
    public static final String CERTIFICATE_TYPE = "X.509";
    public static final String APPLE_CA_UNREADABLE = "The bundled Apple certificate %s could not be read";

    // ── Push certificate ────────────────────────────────────────────────────
    // An MDM push certificate names its topic in the subject UID; nothing else may be used as a topic.
    public static final String TOPIC_PREFIX = "com.apple.mgmt.";
    // Maximum size of the uploaded push certificate PEM; Apple's is about 2 KB, the rest is headroom for a
    // PEM that carries its chain.
    public static final long CERTIFICATE_UPLOAD_MAX_BYTES = 64L * 1024;
    public static final String PART_FILE = "file";
    public static final String FILE_REQUIRED_MESSAGE = "The file part must be a non-empty push certificate PEM";
    public static final String FIELD_LIMIT_BYTES = "limitBytes";

    // ── Labels ──────────────────────────────────────────────────────────────
    // Names of the push credentials in log lines and refusals; never their values.
    public static final String CERTIFICATE_LABEL = "APNs certificate";
    public static final String PENDING_PRIVATE_KEY_LABEL = "pending APNs private key";
}
