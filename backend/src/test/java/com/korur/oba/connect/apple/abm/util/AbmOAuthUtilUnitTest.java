package com.korur.oba.connect.apple.abm.util;

// 1. Framework-level
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

// 3. Java SDK
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

// 4. Internal
import com.korur.oba.connect.apple.abm.AbmTestData;

/**
 * Pins the OAuth 1.0a header of Apple's session call against a signature computed here by hand from
 * RFC 5849, so a change to the signing that Apple would refuse fails the build.
 */
@DisplayName("Signing the ABM session call")
class AbmOAuthUtilUnitTest {

    private static final String URL = "https://mdmenrollment.apple.com/session";

    @Nested
    @DisplayName("Building the Authorization header")
    class BuildAuthorizationHeader {

        @Test
        @DisplayName("The header carries every OAuth parameter and the HMAC-SHA1 signature of both secrets")
        void header_isSignedAsRfc5849Requires() throws Exception {
            // Arrange: the base string and key as RFC 5849 builds them for these values.
            String baseString = "GET&https%3A%2F%2Fmdmenrollment.apple.com%2Fsession&"
                    + "oauth_consumer_key%3D" + AbmTestData.CONSUMER_KEY
                    + "%26oauth_nonce%3Dnonce1%26oauth_signature_method%3DHMAC-SHA1"
                    + "%26oauth_timestamp%3D1797000000%26oauth_token%3D" + AbmTestData.ACCESS_TOKEN
                    + "%26oauth_version%3D1.0";
            Mac mac = Mac.getInstance("HmacSHA1");
            mac.init(new SecretKeySpec((AbmTestData.CONSUMER_SECRET + "&" + AbmTestData.ACCESS_SECRET)
                    .getBytes(StandardCharsets.UTF_8), "HmacSHA1"));
            String expectedSignature = AbmOAuthUtil.encode(Base64.getEncoder()
                    .encodeToString(mac.doFinal(baseString.getBytes(StandardCharsets.UTF_8))));

            // Act: sign the session call.
            String header = AbmOAuthUtil.buildAuthorizationHeader(AbmTestData.serverToken(), URL, 1797000000L,
                    "nonce1");

            // Assert: realm first, every parameter quoted, the expected signature, and no secret.
            assertThat(header).startsWith("OAuth realm=\"ADM\", ")
                    .contains("oauth_consumer_key=\"" + AbmTestData.CONSUMER_KEY + "\"")
                    .contains("oauth_token=\"" + AbmTestData.ACCESS_TOKEN + "\"")
                    .contains("oauth_signature_method=\"HMAC-SHA1\"", "oauth_timestamp=\"1797000000\"",
                            "oauth_nonce=\"nonce1\"", "oauth_version=\"1.0\"")
                    .contains("oauth_signature=\"" + expectedSignature + "\"")
                    .doesNotContain(AbmTestData.CONSUMER_SECRET, AbmTestData.ACCESS_SECRET);
        }
    }

    @Nested
    @DisplayName("Percent-encoding a value")
    class Encode {

        @Test
        @DisplayName("Only RFC 3986 unreserved characters stay; a space is %20")
        void reservedCharacters_areEncoded() {
            // Act
            String encoded = AbmOAuthUtil.encode("a b*c~d+e/f=");

            // Assert
            assertThat(encoded).isEqualTo("a%20b%2Ac~d%2Be%2Ff%3D");
        }
    }
}
