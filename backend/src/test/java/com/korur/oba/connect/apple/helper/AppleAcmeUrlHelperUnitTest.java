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
}
