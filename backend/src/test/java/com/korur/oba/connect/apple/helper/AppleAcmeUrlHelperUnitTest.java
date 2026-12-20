package com.korur.oba.connect.apple.helper;

// 2. Third-party
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

// 3. Java SDK
import java.net.URI;
import java.util.UUID;

// 4. Internal
import com.korur.oba.connect.apple.dto.response.AppleAcmeDirectoryResponse;
import com.korur.oba.connect.apple.properties.ApplePlatformSettings;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Purpose:
 * The public ACME URLs of a connection, which must start with the configured device origin.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-20
 * @updated 2026-12-20
 */
@DisplayName("Apple ACME URLs")
class AppleAcmeUrlHelperUnitTest {

    private static final String ORIGIN = "https://api.example.test";

    private final UUID connectionId = UUID.randomUUID();
    private final AppleAcmeUrlHelper helper = new AppleAcmeUrlHelper(
            new ApplePlatformSettings(null, null, URI.create(ORIGIN)));

    @Nested
    @DisplayName("Building a directory")
    class BuildDirectory {

        @Test
        @DisplayName("The directory names the connection's resources under the public origin")
        void directory_namesResourcesUnderOrigin() {
            // Act
            AppleAcmeDirectoryResponse directory = helper.buildDirectory(connectionId);

            // Assert
            String prefix = ORIGIN + "/ulak/acme/" + connectionId + "/";
            assertThat(directory.newNonce()).isEqualTo(prefix + "new-nonce");
            assertThat(directory.newAccount()).isEqualTo(prefix + "new-account");
            assertThat(directory.newOrder()).isEqualTo(prefix + "new-order");
        }
    }

    @Nested
    @DisplayName("Building a resource URL")
    class BuildUrl {

        @Test
        @DisplayName("An order URL ends with the order id")
        void orderUrl_endsWithId() {
            // Arrange
            UUID orderId = UUID.randomUUID();

            // Act
            String url = helper.buildUrl(connectionId, "order", orderId);

            // Assert
            assertThat(url).isEqualTo(ORIGIN + "/ulak/acme/" + connectionId + "/order/" + orderId);
        }
    }

    @Nested
    @DisplayName("Building the index link")
    class BuildIndexLink {

        @Test
        @DisplayName("The Link header points at the directory with rel index")
        void indexLink_pointsAtDirectory() {
            // Act
            String link = helper.buildIndexLink(connectionId);

            // Assert
            assertThat(link).isEqualTo("<" + ORIGIN + "/ulak/acme/" + connectionId + "/directory>;rel=\"index\"");
        }
    }

    @Nested
    @DisplayName("Comparing a signed url")
    class IsSameUrl {

        private final String expected = ORIGIN + "/ulak/acme/" + UUID.randomUUID() + "/new-order";

        @Test
        @DisplayName("The same URL matches")
        void sameUrl_matches() {
            // Act & Assert
            assertThat(helper.isSameUrl(expected, expected)).isTrue();
        }

        @Test
        @DisplayName("Scheme and host match without case")
        void schemeAndHostCase_ignored() {
            // Arrange
            String signed = expected.replace("https://api.example.test", "HTTPS://API.EXAMPLE.test");

            // Act & Assert
            assertThat(helper.isSameUrl(signed, expected)).isTrue();
        }

        @Test
        @DisplayName("The path compares with case")
        void pathCase_matters() {
            // Act & Assert
            assertThat(helper.isSameUrl(expected.replace("new-order", "NEW-ORDER"), expected)).isFalse();
        }

        @Test
        @DisplayName("Another host, port, a query or a fragment never matches")
        void otherParts_neverMatch() {
            // Act & Assert
            assertThat(helper.isSameUrl(expected.replace("api.example.test", "evil.test"), expected)).isFalse();
            assertThat(helper.isSameUrl(expected.replace("api.example.test", "api.example.test:8443"), expected))
                    .isFalse();
            assertThat(helper.isSameUrl(expected + "?a=b", expected)).isFalse();
            assertThat(helper.isSameUrl(expected + "#a", expected)).isFalse();
        }

        @Test
        @DisplayName("A missing or unparsable url never matches")
        void unreadableUrl_neverMatches() {
            // Act & Assert
            assertThat(helper.isSameUrl(null, expected)).isFalse();
            assertThat(helper.isSameUrl("https://api example", expected)).isFalse();
            assertThat(helper.isSameUrl("/ulak/acme/x/new-order", expected)).isFalse();
        }

        @Test
        @DisplayName("A percent-encoded variant of the decoded request path never matches")
        void encodedPath_neverMatches() {
            // Act & Assert
            assertThat(helper.isSameUrl(expected.replace("new-order", "new%2Dorder"), expected)).isFalse();
        }

        @Test
        @DisplayName("A decoded request path that is no valid URL matches nothing")
        void unparsableExpectedUrl_matchesNothing() {
            // Act & Assert
            assertThat(helper.isSameUrl(expected, expected.replace("new-order", "new order"))).isFalse();
        }
    }

    @Nested
    @DisplayName("Building a request URL")
    class BuildRequestUrl {

        @Test
        @DisplayName("The request path is put under the public origin")
        void requestPath_underOrigin() {
            // Act & Assert
            assertThat(helper.buildRequestUrl("/ulak/acme/x/new-order")).isEqualTo(ORIGIN + "/ulak/acme/x/new-order");
        }
    }
}
