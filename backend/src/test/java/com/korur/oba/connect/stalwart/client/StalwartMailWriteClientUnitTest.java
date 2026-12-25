package com.korur.oba.connect.stalwart.client;

// 1. Framework-level
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.web.client.RestClient;

// 2. Third-party
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

// 3. Java SDK
import java.io.IOException;
import java.util.Map;

// 4. Internal
import com.korur.oba.connect.stalwart.config.StalwartConfig;
import com.korur.oba.support.StalwartServerStub;
import com.korur.oba.connect.stalwart.properties.StalwartProperties;
import com.korur.oba.dojo.exception.internal.infrastructure.BadGatewayException;
import com.korur.oba.dojo.logging.service.LoggingService;

/**
 * Unit tests for {@link StalwartMailWriteClient}.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-25
 * @updated 2026-12-25
 */
@DisplayName("Changing mail on the mail server")
class StalwartMailWriteClientUnitTest {

    private static final String TOKEN = "token-of-ayla";
    private static final String ACCOUNT = "acc-ayla";

    private StalwartServerStub stalwart;
    private StalwartMailWriteClient client;

    @BeforeEach
    void setUp() throws IOException {
        stalwart = new StalwartServerStub();
        stalwart.allow(TOKEN, Map.entry(ACCOUNT, "ayla@example.test"), Map.of());
        StalwartProperties properties = new StalwartProperties();
        properties.setInternalUrl(stalwart.url());
        StalwartConfig config = new StalwartConfig(new LoggingService());
        client = config.stalwartMailWriteClient(config.stalwartJmapClient(RestClient.builder(), properties));
    }

    @AfterEach
    void tearDown() {
        stalwart.close();
    }

    @Nested
    @DisplayName("Changing a mail")
    class UpdateEmail {

        @Test
        @DisplayName("A mail the server changed was found")
        void changedMail_isFound() {
            // Arrange: the server takes the change.
            stalwart.answerMethod("Email/set", "{\"updated\":{\"m1\":null}}");

            // Act and Assert: found.
            assertThat(client.updateEmail(TOKEN, ACCOUNT, "m1", Map.of("keywords/$seen", true))).isTrue();
        }

        @Test
        @DisplayName("A mail that is gone is told, and is no failure")
        void goneMail_isNotFound() {
            // Arrange: the server has no such mail.
            stalwart.answerMethod("Email/set", "{\"notUpdated\":{\"m1\":{\"type\":\"notFound\"}}}");

            // Act and Assert: not found.
            assertThat(client.updateEmail(TOKEN, ACCOUNT, "m1", Map.of("keywords/$seen", true))).isFalse();
        }

        @Test
        @DisplayName("Any other refusal is a failure of the mail server")
        void refusedChange_throwsBadGateway() {
            // Arrange: the server does not take the change.
            stalwart.answerMethod("Email/set", "{\"notUpdated\":{\"m1\":{\"type\":\"invalidPatch\"}}}");

            // Act and Assert: never taken for a success.
            assertThatThrownBy(() -> client.updateEmail(TOKEN, ACCOUNT, "m1", Map.of("keywords/$seen", true)))
                    .isInstanceOf(BadGatewayException.class);
        }
    }

    @Nested
    @DisplayName("Creating a folder")
    class CreateFolder {

        @Test
        @DisplayName("The new folder is known by the id the server gave it")
        void newFolder_answersItsId() {
            // Arrange: the server creates it.
            stalwart.answerMethod("Mailbox/set", "{\"created\":{\"folder\":{\"id\":\"f9\"}}}");

            // Act and Assert: its id.
            assertThat(client.createFolder(TOKEN, ACCOUNT, "archive", "Archive")).isEqualTo("f9");
        }

        @Test
        @DisplayName("A folder the server refuses is a failure")
        void refusedFolder_throwsBadGateway() {
            // Arrange: the server does not create it.
            stalwart.answerMethod("Mailbox/set", "{\"notCreated\":{\"folder\":{\"type\":\"overQuota\"}}}");

            // Act and Assert: no mail goes to a folder that is not there.
            assertThatThrownBy(() -> client.createFolder(TOKEN, ACCOUNT, "archive", "Archive"))
                    .isInstanceOf(BadGatewayException.class);
        }
    }
}
