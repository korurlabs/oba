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

        private static final String MERGE = "{\"@type\":\"Merge\",";

        private void answerAccount(String fields) {
            stalwart.answerMethod("x:Account/query", "{\"ids\":[\"a1\"]}");
            stalwart.answerMethod("x:Account/get", "{\"list\":[{\"id\":\"a1\",\"name\":\"ayla\"," + fields + "}]}");
        }

        @Test
        @DisplayName("An account somebody can sign in to is open, and any other is blocked")
        void account_tellsItsAccess() {
            // Arrange: open, denied, only getting mail, and made by the server at a sign-in.
            String granted = "\"enabledPermissions\":{\"emailReceive\":true,\"emailSend\":true,\"authenticate\":";

            // Act and Assert: each as it is.
            assertThat(read(MERGE + granted + "true}}"))
                    .isEqualTo(new StalwartUserAccount("a1", "ayla", true, false, false));
            assertThat(read(MERGE + granted + "true},\"disabledPermissions\":{\"authenticate\":true}}").isBlocked())
                    .isTrue();
            assertThat(read(MERGE + granted + "false}}").isBlocked()).isTrue();
            assertThat(read("{\"@type\":\"Inherit\"}"))
                    .isEqualTo(new StalwartUserAccount("a1", "ayla", false, true, false));
        }

        private StalwartUserAccount read(String permissions) {
            answerAccount("\"@type\":\"User\",\"permissions\":" + permissions);
            return client.findAccounts("d1", "ayla").getFirst();
        }

        @Test
        @DisplayName("Every spelling of the address is found, and no other name")
        void capitalLetters_areFoundToo() {
            // Arrange: a sign-in with a capital letter opened a second account.
            stalwart.answerMethod("x:Account/query", "{\"ids\":[\"a2\",\"a3\",\"a1\"]}");
            String own = "{\"id\":\"a1\",\"name\":\"ayla\",\"@type\":\"User\"}";
            stalwart.answerMethod("x:Account/get", "{\"list\":[" + own + "]}",
                    "{\"list\":[{\"id\":\"a2\",\"name\":\"Ayla\",\"@type\":\"User\"},"
                    + "{\"id\":\"a3\",\"name\":\"ayla.demir\",\"@type\":\"User\"},"
                    + own + "]}");

            // Act and Assert: the right one first.
            assertThat(client.findAccounts("d1", "ayla")).extracting(StalwartUserAccount::id)
                    .containsExactly("a1", "a2");
        }

        @Test
        @DisplayName("By its id an account is found whatever its address, until it is gone")
        void accountById_isRead() {
            // Arrange, Act and Assert: there, then gone.
            answerAccount("\"@type\":\"User\"");
            assertThat(client.readAccount("a1")).contains(new StalwartUserAccount("a1", "ayla", false, true, false));
            stalwart.answerMethod("x:Account/get", "{\"list\":[],\"notFound\":[\"a1\"]}");
            assertThat(client.readAccount("a1")).isEmpty();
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
        @DisplayName("It is open, and has no password and the role of a user")
        void account_hasNoPassword() {
            // Arrange: the server takes it.
            stalwart.answerMethod("x:Account/set", "{\"created\":{\"account\":{\"id\":\"a1\"}}}");

            // Act: create it.
            assertThat(client.createAccount("d1", "ayla", "Ayla Demir").id()).isEqualTo("a1");

            // Assert: what was sent, with Oba's own key.
            JsonNode account = stalwart.callsOf("x:Account/set").getFirst().path("create").path("account");
            assertThat(account.path("name").asString()).isEqualTo("ayla");
            assertThat(account.path("credentials").toString()).isEqualTo("{}");
            assertThat(account.path("roles").path("@type").asString()).isEqualTo("User");
            assertThat(account.path("permissions").path("enabledPermissions").propertyNames())
                    .containsExactlyInAnyOrder("authenticate", "emailReceive", "emailSend");
            assertThat(stalwart.requests().getLast().authorization()).isEqualTo("Bearer API_key");
        }

        @Test
        @DisplayName("One that is there already is the answer when it is a person's with this very address")
        void takenAddress_answersItsAccount() {
            // Arrange: a sign-in was faster.
            stalwart.answerMethod("x:Account/set", "{\"notCreated\":{\"account\":{\"type\":\"primaryKeyViolation\","
                    + "\"properties\":[\"email\"],\"objectId\":{\"object\":\"Account\",\"id\":\"a7\"}}}}");
            String account = "{\"list\":[{\"id\":\"a7\",\"@type\":\"%s\",\"name\":\"%s\",\"domainId\":\"%s\","
                    + "\"usedDiskQuota\":%d}]}";
            stalwart.answerMethod("x:Account/get", account.formatted("User", "ayla", "d1", 0),
                    account.formatted("User", "ayla", "d1", 900), account.formatted("User", "berk", "d1", 0),
                    account.formatted("User", "ayla", "d2", 0), account.formatted("Group", "ayla", "d1", 0));

            // Act and Assert: shut, empty or not; and never an alias, another domain or a group.
            assertThat(client.createAccount("d1", "ayla", "Ayla"))
                    .isEqualTo(new StalwartUserAccount("a7", "ayla", false, true, false));
            assertThat(client.createAccount("d1", "ayla", "Ayla").hasContent()).isTrue();
            for (int other = 0; other < 3; other++) {
                assertThatThrownBy(() -> client.createAccount("d1", "ayla", "Ayla"))
                        .isInstanceOf(BadGatewayException.class);
            }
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
        @DisplayName("Blocking takes signing in and sending away, but not getting mail; opening gives all")
        void access_isTakenAndGivenBack() {
            // Arrange: the server takes every change.
            stalwart.answerMethod("x:Account/set", "{\"updated\":{\"a1\":null}}");

            // Act: block an account of plain rights, block one with rights of its own, then open it.
            client.changeAccess(new StalwartUserAccount("a1", "ayla", false, false, false), true);
            client.changeAccess(new StalwartUserAccount("a1", "ayla", true, false, false), true);
            client.changeAccess(new StalwartUserAccount("a1", "ayla", true, true, false), false);

            // Assert: the whole object first, then only Oba's own entries; nothing is ever destroyed.
            JsonNode block = stalwart.callsOf("x:Account/set").getFirst().path("update").path("a1");
            assertThat(block.path("permissions").path("disabledPermissions").propertyNames())
                    .containsExactlyInAnyOrder("authenticate", "emailSend");
            assertThat(block.path("permissions").path("enabledPermissions").propertyNames())
                    .containsExactly("emailReceive");
            JsonNode blockOwn = stalwart.callsOf("x:Account/set").get(1).path("update").path("a1");
            assertThat(blockOwn.path("permissions/disabledPermissions/authenticate").asBoolean()).isTrue();
            assertThat(blockOwn.path("permissions/enabledPermissions/emailReceive").asBoolean()).isTrue();
            JsonNode open = stalwart.callsOf("x:Account/set").getLast().path("update").path("a1");
            assertThat(open.propertyNames()).hasSize(6);
            assertThat(open.path("permissions/enabledPermissions/authenticate").asBoolean()).isTrue();
            assertThat(open.path("permissions/disabledPermissions/authenticate").isNull()).isTrue();
            assertThat(stalwart.callsOf("x:Account/set")).noneMatch(call -> call.has("destroy"));
        }
    }
}
