package com.korur.oba.connect.stalwart.client;

// 1. Framework-level
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.web.client.RestClient;

// 2. Third-party
import tools.jackson.databind.JsonNode;

// 3. Java SDK
import java.io.IOException;
import java.util.List;
import java.util.Map;

// 4. Internal
import com.korur.oba.connect.stalwart.config.StalwartConfig;
import com.korur.oba.connect.stalwart.dto.StalwartUserAccount;
import com.korur.oba.connect.stalwart.properties.StalwartProperties;
import com.korur.oba.dojo.exception.internal.infrastructure.BadGatewayException;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.support.StalwartServerStub;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@DisplayName("Managing accounts on Stalwart")
class StalwartManagementClientUnitTest {

    private StalwartServerStub stalwart;
    private StalwartProperties properties;
    private StalwartManagementClient client;

    @BeforeEach
    void setUp() throws IOException {
        stalwart = new StalwartServerStub();
        stalwart.allow("API_key", Map.entry("admin", "oba@example.test"), Map.of());
        properties = new StalwartProperties();
        properties.setInternalUrl(stalwart.url());
        properties.setManagementApiKey("API_key");
        StalwartConfig config = new StalwartConfig(new LoggingService());
        client = config.stalwartManagementClient(config.stalwartJmapClient(RestClient.builder(), properties),
                properties);
    }

    @AfterEach
    void tearDown() {
        stalwart.close();
    }

    @Nested
    @DisplayName("Finding a domain")
    class FindDomainId {

        @Test
        @DisplayName("Only the exact name counts")
        void similarName_isNotTaken() {
            // Arrange: the filter also finds a longer name.
            stalwart.answerMethod("x:Domain/query", "{\"ids\":[\"d1\",\"d2\"]}");
            stalwart.answerMethod("x:Domain/get", "{\"list\":[{\"id\":\"d1\",\"name\":\"my-example.test\"},"
                    + "{\"id\":\"d2\",\"name\":\"example.test\"}]}");

            // Act and Assert: the right one, and a failure for one that is not there.
            assertThat(client.findDomainId("example.test")).isEqualTo("d2");
            assertThatThrownBy(() -> client.findDomainId("other.test")).isInstanceOf(BadGatewayException.class);
        }

        @Test
        @DisplayName("Without a management key nothing is sent")
        void noKey_sendsNothing() {
            // Arrange: only mail is on.
            properties.setManagementApiKey("");

            // Act and Assert: a failure that can be retried once the key is there.
            assertThatThrownBy(() -> client.findDomainId("example.test")).isInstanceOf(BadGatewayException.class);
            assertThat(stalwart.requests()).isEmpty();
        }
    }

    @Nested
    @DisplayName("Finding an account")
    class FindAccount {

        private void answerAccount(String fields) {
            stalwart.answerMethod("x:Account/query", "{\"ids\":[\"a1\"]}");
            stalwart.answerMethod("x:Account/get", "{\"list\":[{\"id\":\"a1\",\"name\":\"ayla\"," + fields + "}]}");
        }

        @Test
        @DisplayName("It tells whether the account is blocked")
        void account_tellsItsAccess() {
            // Arrange and act: an open account, then a blocked one.
            answerAccount("\"@type\":\"User\",\"permissions\":{\"@type\":\"Inherit\"}");
            List<StalwartUserAccount> open = client.findAccounts("d1", "ayla");
            answerAccount("\"@type\":\"User\",\"permissions\":{\"@type\":\"Merge\","
                    + "\"disabledPermissions\":{\"authenticate\":true}}");
            List<StalwartUserAccount> blocked = client.findAccounts("d1", "Ayla");

            // Assert: each as it is.
            assertThat(open).containsExactly(new StalwartUserAccount("a1", "ayla", false, false));
            assertThat(blocked).containsExactly(new StalwartUserAccount("a1", "ayla", true, true));
            assertThat(client.findAccounts("d1", "berk")).isEmpty();
        }

        @Test
        @DisplayName("Every spelling of the address is found, and no other name")
        void capitalLetters_areFoundToo() {
            // Arrange: a sign-in with a capital letter opened a second account.
            stalwart.answerMethod("x:Account/query", "{\"ids\":[\"a2\",\"a3\",\"a1\"]}");
            stalwart.answerMethod("x:Account/get", "{\"list\":[{\"id\":\"a2\",\"name\":\"Ayla\",\"@type\":\"User\"},"
                    + "{\"id\":\"a3\",\"name\":\"ayla.demir\",\"@type\":\"User\"},"
                    + "{\"id\":\"a1\",\"name\":\"ayla\",\"@type\":\"User\"}]}");

            // Act and Assert: the right one first.
            assertThat(client.findAccounts("d1", "ayla")).extracting(StalwartUserAccount::id)
                    .containsExactly("a1", "a2");
        }

        @Test
        @DisplayName("By its id an account is found whatever its address, until it is gone")
        void accountById_isRead() {
            // Arrange, Act and Assert: there, then gone.
            answerAccount("\"@type\":\"User\"");
            assertThat(client.readAccount("a1")).contains(new StalwartUserAccount("a1", "ayla", false, false));
            stalwart.answerMethod("x:Account/get", "{\"list\":[],\"notFound\":[\"a1\"]}");
            assertThat(client.readAccount("a1")).isEmpty();
        }

        @Test
        @DisplayName("Another address is given to the same account, unless somebody has it")
        void rename_changesTheName() {
            // Arrange: taken, then refused.
            stalwart.answerMethod("x:Account/set", "{\"updated\":{\"a1\":null}}",
                    "{\"notUpdated\":{\"a1\":{\"type\":\"primaryKeyViolation\"}}}");

            // Act and Assert: only the name is sent.
            client.renameAccount("a1", "ayla.demir");
            assertThat(stalwart.callsOf("x:Account/set").getFirst().path("update").path("a1").toString())
                    .isEqualTo("{\"name\":\"ayla.demir\"}");
            assertThatThrownBy(() -> client.renameAccount("a1", "berk")).isInstanceOf(BadGatewayException.class);
        }

        @Test
        @DisplayName("A group with the same address is never taken for a person")
        void group_isRefused() {
            // Arrange: info is a group.
            answerAccount("\"@type\":\"Group\"");

            // Act and Assert: a failure, so nobody gets or loses it.
            assertThatThrownBy(() -> client.findAccounts("d1", "ayla")).isInstanceOf(BadGatewayException.class);
        }
    }

    @Nested
    @DisplayName("Creating an account")
    class CreateAccount {

        @Test
        @DisplayName("It has no password and the rights of a user")
        void account_hasNoPassword() {
            // Arrange: the server takes it.
            stalwart.answerMethod("x:Account/set", "{\"created\":{\"account\":{\"id\":\"a1\"}}}");

            // Act: create it.
            assertThat(client.createAccount("d1", "ayla", "Ayla Demir")).isEqualTo("a1");

            // Assert: what was sent, with Oba's own key.
            JsonNode account = stalwart.callsOf("x:Account/set").getFirst().path("create").path("account");
            assertThat(account.path("name").asString()).isEqualTo("ayla");
            assertThat(account.path("credentials").toString()).isEqualTo("{}");
            assertThat(account.path("roles").path("@type").asString()).isEqualTo("User");
            assertThat(stalwart.requests().getLast().authorization()).isEqualTo("Bearer API_key");
        }

        @Test
        @DisplayName("A refusal is a failure")
        void refusal_fails() {
            // Arrange: the key may not create accounts.
            stalwart.answerMethod("x:Account/set", "{\"notCreated\":{\"account\":{\"type\":\"forbidden\"}}}");

            // Act and Assert: retried later.
            assertThatThrownBy(() -> client.createAccount("d1", "ayla", "Ayla"))
                    .isInstanceOf(BadGatewayException.class);
        }
    }

    @Nested
    @DisplayName("Changing the access of an account")
    class ChangeAccess {

        @Test
        @DisplayName("Blocking takes sign-in, receiving and sending away, and opening gives them back")
        void access_isTakenAndGivenBack() {
            // Arrange: the server takes every change.
            stalwart.answerMethod("x:Account/set", "{\"updated\":{\"a1\":null}}");

            // Act: block an account of plain rights, then open it.
            client.changeAccess(new StalwartUserAccount("a1", "ayla", false, false), true);
            client.changeAccess(new StalwartUserAccount("a1", "ayla", true, true), false);

            // Assert: the whole object first, then only Oba's three entries; nothing is ever destroyed.
            JsonNode block = stalwart.callsOf("x:Account/set").getFirst().path("update").path("a1");
            assertThat(block.path("permissions").path("disabledPermissions").propertyNames())
                    .containsExactlyInAnyOrder("authenticate", "emailReceive", "emailSend");
            JsonNode open = stalwart.callsOf("x:Account/set").getLast().path("update").path("a1");
            assertThat(open.propertyNames()).hasSize(3);
            assertThat(open.path("permissions/disabledPermissions/authenticate").isNull()).isTrue();
            assertThat(stalwart.callsOf("x:Account/set")).noneMatch(call -> call.has("destroy"));
        }
    }
}
