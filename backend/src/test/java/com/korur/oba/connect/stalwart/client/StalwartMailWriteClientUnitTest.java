package com.korur.oba.connect.stalwart.client;

// 1. Framework-level
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.web.client.RestClient;

// 3. Java SDK
import java.io.IOException;
import java.util.Map;

// 4. Internal
import com.korur.oba.connect.stalwart.config.StalwartConfig;
import com.korur.oba.connect.stalwart.dto.StalwartNewFolder;
import com.korur.oba.connect.stalwart.properties.StalwartProperties;
import com.korur.oba.dojo.exception.internal.infrastructure.BadGatewayException;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.support.StalwartServerStub;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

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
        @DisplayName("A folder that is gone is told as well")
        void goneFolder_isNotFound() {
            // Arrange: the folder was deleted since.
            stalwart.answerMethod("Email/set", "{\"notUpdated\":{\"m1\":{\"type\":\"invalidProperties\","
                    + "\"properties\":[\"mailboxIds\"]}}}");

            // Act and Assert: not found.
            assertThat(client.updateEmail(TOKEN, ACCOUNT, "m1", Map.of("mailboxIds", Map.of("f9", true)))).isFalse();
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

        @Test
        @DisplayName("An answer that does not name the mail is a failure")
        void unconfirmedChange_throwsBadGateway() {
            // Arrange: neither made nor refused.
            stalwart.answerMethod("Email/set", "{}");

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
            assertThat(client.createFolder(TOKEN, ACCOUNT, "archive", "Archive"))
                    .isEqualTo(new StalwartNewFolder("f9", null));
        }

        @ParameterizedTest(name = "{0}")
        @CsvSource(delimiter = '|', nullValues = "none", value = {
                "a folder of that name | {\"type\":\"alreadyExists\",\"existingId\":\"f3\"} | f3",
                "a folder with that role | {\"type\":\"invalidProperties\",\"properties\":[\"role\"]} | none"})
        @DisplayName("What stands in the way of a new folder is told, and is no failure")
        void takenFolder_isTold(String what, String refusal, String sameNameId) {
            // Arrange: the server has such a folder.
            stalwart.answerMethod("Mailbox/set", "{\"notCreated\":{\"folder\":" + refusal + "}}");

            // Act and Assert: no new folder, and which one has the name.
            assertThat(client.createFolder(TOKEN, ACCOUNT, "archive", "Archive"))
                    .isEqualTo(new StalwartNewFolder(null, sameNameId));
        }

        @Test
        @DisplayName("A folder the server refuses for another reason is a failure")
        void refusedFolder_throwsBadGateway() {
            // Arrange: the server does not create it.
            stalwart.answerMethod("Mailbox/set", "{\"notCreated\":{\"folder\":{\"type\":\"overQuota\"}}}");

            // Act and Assert: no mail goes to a folder that is not there.
            assertThatThrownBy(() -> client.createFolder(TOKEN, ACCOUNT, "archive", "Archive"))
                    .isInstanceOf(BadGatewayException.class);
        }

        @Test
        @DisplayName("An answer that does not name the folder is a failure")
        void unconfirmedFolder_throwsBadGateway() {
            // Arrange: neither made nor refused.
            stalwart.answerMethod("Mailbox/set", "{}");

            // Act and Assert: never taken for a success.
            assertThatThrownBy(() -> client.createFolder(TOKEN, ACCOUNT, "archive", "Archive"))
                    .isInstanceOf(BadGatewayException.class);
        }
    }

    @Nested
    @DisplayName("Giving a folder a role")
    class AssignRole {

        @Test
        @DisplayName("Only the role of the folder changes")
        void role_isSet() {
            // Arrange: the server takes it.
            stalwart.answerMethod("Mailbox/set", "{\"updated\":{\"f3\":null}}");

            // Act: make it the archive.
            client.assignRole(TOKEN, ACCOUNT, "f3", "archive");

            // Assert: nothing else is sent.
            assertThat(stalwart.callsOf("Mailbox/set").getFirst().path("update").toString())
                    .isEqualTo("{\"f3\":{\"role\":\"archive\"}}");
        }

        @Test
        @DisplayName("A role the server refuses is a failure")
        void refusedRole_throwsBadGateway() {
            // Arrange: the server does not take it.
            stalwart.answerMethod("Mailbox/set", "{\"notUpdated\":{\"f3\":{\"type\":\"forbidden\"}}}");

            // Act and Assert: never taken for a success.
            assertThatThrownBy(() -> client.assignRole(TOKEN, ACCOUNT, "f3", "archive"))
                    .isInstanceOf(BadGatewayException.class);
        }

        @Test
        @DisplayName("An answer that does not name the folder the role was for is a failure")
        void unconfirmedRole_throwsBadGateway() {
            // Arrange: neither made nor refused.
            stalwart.answerMethod("Mailbox/set", "{}");

            // Act and Assert: never taken for a success.
            assertThatThrownBy(() -> client.assignRole(TOKEN, ACCOUNT, "f3", "archive"))
                    .isInstanceOf(BadGatewayException.class);
        }
    }
}
