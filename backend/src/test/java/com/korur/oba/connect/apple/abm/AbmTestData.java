package com.korur.oba.connect.apple.abm;

// 2. Third-party
import org.bouncycastle.cms.CMSAlgorithm;
import org.bouncycastle.cms.CMSEnvelopedData;
import org.bouncycastle.cms.CMSEnvelopedDataGenerator;
import org.bouncycastle.cms.CMSProcessableByteArray;
import org.bouncycastle.cms.jcajce.JceCMSContentEncryptorBuilder;
import org.bouncycastle.cms.jcajce.JceKeyTransRecipientInfoGenerator;
import org.bouncycastle.jce.provider.BouncyCastleProvider;

// 3. Java SDK
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.security.Provider;
import java.security.cert.X509Certificate;
import java.time.Instant;
import java.util.Base64;

// 4. Internal
import com.korur.oba.connect.apple.abm.dto.AbmServerToken;

/**
 * Server tokens built at test time the way Apple Business builds them, and the recorded answers of
 * Apple's device enrollment service under src/test/resources/ulak/abm. The token values are plain
 * words, so a test can assert that no message or log line quotes them.
 */
public final class AbmTestData {

    private AbmTestData() {
        throw new UnsupportedOperationException("Test data class should not be instantiated");
    }

    private static final Provider BOUNCY_CASTLE = new BouncyCastleProvider();

    public static final String CONSUMER_KEY = "consumer-key-that-must-never-be-printed";
    public static final String CONSUMER_SECRET = "consumer-secret-that-must-never-be-printed";
    public static final String ACCESS_TOKEN = "access-token-that-must-never-be-printed";
    public static final String ACCESS_SECRET = "access-secret-that-must-never-be-printed";
    public static final Instant ACCESS_TOKEN_EXPIRY = Instant.parse("2027-12-20T10:15:30Z");
    public static final String TOKEN_JSON = "{\"consumer_key\":\"" + CONSUMER_KEY + "\",\"consumer_secret\":\""
            + CONSUMER_SECRET + "\",\"access_token\":\"" + ACCESS_TOKEN + "\",\"access_secret\":\"" + ACCESS_SECRET
            + "\",\"access_token_expiry\":\"2027-12-20T10:15:30Z\"}";

    public static final String SESSION_JSON = "session.json";
    public static final String ACCOUNT_JSON = "account.json";
    public static final String DEVICES_FIRST_PAGE_JSON = "devices-first-page.json";
    public static final String DEVICES_SYNC_JSON = "devices-sync.json";
    public static final String PROFILE_DEFINED_JSON = "profile-defined.json";
    public static final String PROFILE_ASSIGNED_JSON = "profile-assigned.json";
    // The session value of the recorded session answer.
    public static final String SESSION_VALUE = "session-value-that-must-never-be-printed";

    public static AbmServerToken serverToken() {
        return new AbmServerToken(CONSUMER_KEY, CONSUMER_SECRET, ACCESS_TOKEN, ACCESS_SECRET, ACCESS_TOKEN_EXPIRY);
    }

    /**
     * The MIME text part Apple encrypts: headers, a blank line and the token's JSON.
     */
    public static byte[] tokenPart(String json) {
        String part = "Content-Type: text/plain;charset=UTF-8\r\nContent-Transfer-Encoding: 7bit\r\n\r\n" + json;
        return part.getBytes(StandardCharsets.UTF_8);
    }

    /**
     * The JSON as Apple writes it into the token part: cut into lines of 76 characters, so that line
     * breaks fall inside string values, and with the message marker lines around it when asked.
     */
    public static String appleWrapped(String json, String lineBreak, boolean withMarkers) {
        StringBuilder wrapped = new StringBuilder();
        if (withMarkers) {
            wrapped.append("-----BEGIN MESSAGE-----").append(lineBreak);
        }
        for (int start = 0; start < json.length(); start += 76) {
            wrapped.append(json, start, Math.min(start + 76, json.length())).append(lineBreak);
        }
        if (withMarkers) {
            wrapped.append("-----END MESSAGE-----").append(lineBreak);
        }
        return wrapped.toString();
    }

    /**
     * A CMS EnvelopedData of the content, encrypted to the certificate, as DER.
     */
    public static byte[] envelope(byte[] content, X509Certificate recipient) {
        try {
            CMSEnvelopedDataGenerator generator = new CMSEnvelopedDataGenerator();
            generator.addRecipientInfoGenerator(new JceKeyTransRecipientInfoGenerator(recipient)
                    .setProvider(BOUNCY_CASTLE));
            CMSEnvelopedData envelopedData = generator.generate(new CMSProcessableByteArray(content),
                    new JceCMSContentEncryptorBuilder(CMSAlgorithm.AES256_CBC).setProvider(BOUNCY_CASTLE).build());
            return envelopedData.getEncoded();
        } catch (Exception exception) {
            throw new IllegalStateException(exception);
        }
    }

    /**
     * The .p7m file as Apple Business gives it: S/MIME headers, a blank line and the envelope in base64
     * lines.
     */
    public static byte[] p7mFile(byte[] envelope) {
        String file = "Content-Type: application/pkcs7-mime; name=\"smime.p7m\"; smime-type=enveloped-data\r\n"
                + "Content-Transfer-Encoding: base64\r\n"
                + "Content-Disposition: attachment; filename=\"smime.p7m\"\r\n"
                + "Content-Description: S/MIME Encrypted Message\r\n\r\n"
                + Base64.getMimeEncoder().encodeToString(envelope) + "\r\n";
        return file.getBytes(StandardCharsets.US_ASCII);
    }

    /**
     * Reads a recorded answer of Apple's device enrollment service.
     */
    public static byte[] read(String name) {
        try (InputStream stream = AbmTestData.class.getResourceAsStream("/ulak/abm/" + name)) {
            return stream.readAllBytes();
        } catch (IOException exception) {
            throw new IllegalStateException(exception);
        }
    }
}
