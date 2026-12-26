package com.korur.oba.connect.stalwart.client;

// 1. Framework-level
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.web.client.RestClient;

// 2. Third-party
import tools.jackson.databind.JsonNode;

// 3. Java SDK
import java.io.IOException;
import java.util.Map;

// 4. Internal
import com.korur.oba.connect.stalwart.config.StalwartConfig;
import com.korur.oba.connect.stalwart.dto.StalwartUserAccount;
import com.korur.oba.connect.stalwart.properties.StalwartProperties;
import com.korur.oba.dojo.exception.internal.infrastructure.BadGatewayException;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.support.StalwartServerStub;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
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

            // Act and Assert: the right one.
            assertThat(client.findDomainId("example.test")).isEqualTo("d2");
        }

        @Test
        @DisplayName("A domain the server does not have is a failure")
        void missingDomain_fails() {
            // Arrange: nothing is found.
            stalwart.answerMethod("x:Domain/query", "{\"ids\":[]}");
            stalwart.answerMethod("x:Domain/get", "{\"list\":[]}");

            // Act and Assert: an administrator has to add it first.
            assertThatThrownBy(() -> client.findDomainId("example.test")).isInstanceOf(BadGatewayException.class);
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
    @DisplayName("A key the server refuses")
    class RefusedKey {

        @ParameterizedTest(name = "status {0}")
        @ValueSource(ints = {401, 403})
        @DisplayName("Is a failure of Oba, not a reason for the user to sign in again")
        void refusedKey_isAFailure(int status) {
            // Arrange: the key was revoked, or may nothing.
            stalwart.failWith(status);

            // Act and Assert: the outbox tries again once the key is right.
            assertThatThrownBy(() -> client.readAccount("a1")).isInstanceOf(BadGatewayException.class);
            assertThatThrownBy(() -> client.findDomainId("example.test")).isInstanceOf(BadGatewayException.class);
        }

        @ParameterizedTest(name = "{0}")
        @ValueSource(strings = {"forbidden", "accountNotFound", "accountReadOnly"})
        @DisplayName("Without a permission it needs is a failure too, not a missing mailbox")
        void missingPermission_isAFailure(String error) {
            // Arrange: the key may not read accounts.
            stalwart.refuseMethod("x:Account/get", error);

            // Act and Assert: nobody takes the account for one that is gone.
            assertThatThrownBy(() -> client.readAccount("a1")).isInstanceOf(BadGatewayException.class);
        }
    }

    @Nested
    @DisplayName("Finding an account")
    class FindAccounts {

        private void answerAccount(String fields) {
            stalwart.answerMethod("x:Account/query", "{\"ids\":[\"a1\"]}");
            stalwart.answerMethod("x:Account/get", "{\"list\":[{\"id\":\"a1\",\"name\":\"ayla\"," + fields + "}]}");
        }

        @ParameterizedTest(name = "{0}: own={1}, blocked={2}")
        @CsvSource(delimiter = '|', quoteCharacter = '`', textBlock = """
                {"@type":"Merge","enabledPermissions":{"authenticate":true,"emailSend":true,"emailReceive":true}} \
                | true | false
                {"@type":"Merge","enabledPermissions":{"emailReceive":true,"emailSend":true}} | true | true
                {"@type":"Merge","enabledPermissions":{"authenticate":true,"emailSend":true,"emailReceive":true},\
                "disabledPermissions":{"authenticate":true}} | true | true
                {"@type":"Inherit"} | false | true
                """)
        @DisplayName("An account somebody can sign in to is open, and any other is blocked")
        void account_tellsItsAccess(String permissions, boolean hasOwnPermissions, boolean isBlocked) {
            // Act and Assert: the last one was made by the server at a sign-in.
            assertThat(read(permissions)).isEqualTo(new StalwartUserAccount("a1", "ayla", hasOwnPermissions,
                    isBlocked));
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
        @DisplayName("A group with the same address is never taken for a person")
        void group_isRefused() {
            // Arrange: info is a group.
            answerAccount("\"@type\":\"Group\"");

            // Act and Assert: a failure, so nobody gets or loses it.
            assertThatThrownBy(() -> client.findAccounts("d1", "ayla")).isInstanceOf(BadGatewayException.class);
        }
    }

    @Nested
    @DisplayName("Reading an account by its id")
    class ReadAccount {

        @Test
        @DisplayName("It is found whatever its address")
        void account_isRead() {
            // Arrange: the server knows it.
            stalwart.answerMethod("x:Account/get",
                    "{\"list\":[{\"id\":\"a1\",\"name\":\"ayla\",\"@type\":\"User\"}]}");

            // Act and Assert: without permissions of its own it is shut.
            assertThat(client.readAccount("a1")).contains(new StalwartUserAccount("a1", "ayla", false, true));
        }

        @Test
        @DisplayName("One that is gone is empty, not a failure")
        void goneAccount_isEmpty() {
            // Arrange: an administrator deleted it.
            stalwart.answerMethod("x:Account/get", "{\"list\":[],\"notFound\":[\"a1\"]}");

            // Act and Assert: there is nothing left to block.
            assertThat(client.readAccount("a1")).isEmpty();
        }
    }

    @Nested
    @DisplayName("Creating an account")
    class CreateAccount {

        @Test
        @DisplayName("It is shut, and has no password and the role of a user")
        void account_hasNoPassword() {
            // Arrange: the server takes it.
            stalwart.answerMethod("x:Account/set", "{\"created\":{\"account\":{\"id\":\"a1\"}}}");

            // Act: create it.
            assertThat(client.createAccount("d1", "ayla", "Ayla Demir"))
                    .isEqualTo(new StalwartUserAccount("a1", "ayla", true, true));

            // Assert: what was sent, with Oba's own key.
            JsonNode account = stalwart.callsOf("x:Account/set").getFirst().path("create").path("account");
            assertThat(account.path("name").asString()).isEqualTo("ayla");
            assertThat(account.path("credentials").toString()).isEqualTo("{}");
            assertThat(account.path("roles").path("@type").asString()).isEqualTo("User");
            assertThat(account.path("permissions").path("enabledPermissions").propertyNames())
                    .containsExactly("emailReceive");
            assertThat(account.path("permissions").path("disabledPermissions").propertyNames())
                    .containsExactlyInAnyOrder("authenticate", "emailSend");
            assertThat(stalwart.requests().getLast().authorization()).isEqualTo("Bearer API_key");
        }

        private void takeAddress(String variant, String accountId, String name) {
            // A sign-in was faster.
            stalwart.answerMethod("x:Account/set", "{\"notCreated\":{\"account\":{\"type\":\"primaryKeyViolation\","
                    + "\"objectId\":{\"object\":\"Account\",\"id\":\"a7\"}}}}");
            stalwart.answerMethod("x:Account/query", "{\"ids\":[\"a7\"]}");
            stalwart.answerMethod("x:Account/get", "{\"list\":[{\"id\":\"%s\",\"@type\":\"%s\",\"name\":\"%s\"}]}"
                    .formatted(accountId, variant, name));
        }

        @Test
        @DisplayName("One that is there already with this very address is the answer, and it is shut")
        void takenAddress_answersItsAccount() {
            // Arrange: made by the server.
            takeAddress("User", "a7", "ayla");

            // Act and Assert: the caller still has to open it.
            assertThat(client.createAccount("d1", "ayla", "Ayla"))
                    .isEqualTo(new StalwartUserAccount("a7", "ayla", false, true));
        }

        @ParameterizedTest(name = "{0} {1} {2}")
        @CsvSource({"User,a7,berk", "User,a8,ayla", "Group,a7,ayla"})
        @DisplayName("An alias, another account and a group are never the answer")
        void addressOfSomethingElse_fails(String variant, String accountId, String name) {
            // Arrange: the address belongs to something else.
            takeAddress(variant, accountId, name);

            // Act and Assert: an administrator has to look.
            assertThatThrownBy(() -> client.createAccount("d1", "ayla", "Ayla"))
                    .isInstanceOf(BadGatewayException.class);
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
    @DisplayName("Opening an account")
    class OpenAccount {

        @Test
        @DisplayName("The access and the name change together")
        void open_givesAccessAndName() {
            // Arrange: a shut account without a name.
            stalwart.answerMethod("x:Account/set", "{\"updated\":{\"a1\":null}}");

            // Act: open it.
            client.openAccount(new StalwartUserAccount("a1", "ayla", false, true), "Ayla Demir");

            // Assert: one change with both.
            JsonNode patch = stalwart.callsOf("x:Account/set").getFirst().path("update").path("a1");
            assertThat(patch.path("description").asString("")).isEqualTo("Ayla Demir");
            assertThat(patch.path("permissions").path("enabledPermissions").path("authenticate").asBoolean())
                    .isTrue();
        }

        @Test
        @DisplayName("A change that met another one is made again")
        void conflict_isMadeAgain() {
            // Arrange: the server did only the other one, once.
            stalwart.refuseMethod("x:Account/set", "serverUnavailable");
            stalwart.onCall("x:Account/set", () -> {
                if (stalwart.callsOf("x:Account/set").size() == 2) {
                    stalwart.answerMethod("x:Account/set", "{\"updated\":{\"a1\":null}}");
                }
            });

            // Act and Assert: it is done in the end.
            assertThatCode(() -> client.openAccount(new StalwartUserAccount("a1", "ayla", true, true), "Ayla"))
                    .doesNotThrowAnyException();
            assertThat(stalwart.callsOf("x:Account/set")).hasSizeBetween(2, 3);
        }

        @Test
        @DisplayName("A change that meets another one every time is a failure in the end")
        void endlessConflict_fails() {
            // Arrange: refused each time.
            stalwart.refuseMethod("x:Account/set", "serverUnavailable");

            // Act and Assert: retried later, by the outbox or the next request.
            assertThatThrownBy(() -> client.openAccount(new StalwartUserAccount("a1", "ayla", true, true), "Ayla"))
                    .isInstanceOf(BadGatewayException.class);
            assertThat(stalwart.callsOf("x:Account/set")).hasSize(6);
        }

        @Test
        @DisplayName("A refusal is a failure")
        void refusal_fails() {
            // Arrange: the key may not change accounts.
            stalwart.answerMethod("x:Account/set", "{\"notUpdated\":{\"a1\":{\"type\":\"forbidden\"}}}");

            // Act and Assert: retried later.
            assertThatThrownBy(() -> client.openAccount(new StalwartUserAccount("a1", "ayla", true, true), "Ayla"))
                    .isInstanceOf(BadGatewayException.class);
        }
    }

    @Nested
    @DisplayName("Changing the access of an account")
    class ChangeAccess {

        @BeforeEach
        void setUp() {
            stalwart.answerMethod("x:Account/set", "{\"updated\":{\"a1\":null}}");
        }

        private JsonNode patch() {
            return stalwart.callsOf("x:Account/set").getFirst().path("update").path("a1");
        }

        @Test
        @DisplayName("Blocking an account takes signing in and sending away, but not getting mail")
        void block_deniesSignInAndSending() {
            // Act: block an account with the rights of its role.
            client.changeAccess(new StalwartUserAccount("a1", "ayla", false, false), true);

            // Assert: two are denied, and mail that comes in is still kept.
            assertThat(patch().path("permissions").path("disabledPermissions").propertyNames())
                    .containsExactlyInAnyOrder("authenticate", "emailSend");
            assertThat(patch().path("permissions").path("enabledPermissions").propertyNames())
                    .containsExactly("emailReceive");
        }

        @ParameterizedTest(name = "blocked={0}")
        @CsvSource({"true,disabledPermissions,enabledPermissions", "false,enabledPermissions,disabledPermissions"})
        @DisplayName("Of an account with rights of its own only Oba's three change")
        void ownPermissions_stay(boolean isBlocked, String given, String taken) {
            // Act: an administrator gave this account more.
            client.changeAccess(new StalwartUserAccount("a1", "ayla", true, !isBlocked), isBlocked);

            // Assert: three entries in, three out, each by its path.
            assertThat(patch().propertyNames()).hasSize(6);
            assertThat(patch().path("permissions/" + given + "/authenticate").asBoolean()).isTrue();
            assertThat(patch().path("permissions/" + taken + "/authenticate").isNull()).isTrue();
            assertThat(patch().path("permissions/enabledPermissions/emailReceive").asBoolean()).isTrue();
        }

        @Test
        @DisplayName("Blocking never deletes anything")
        void block_destroysNothing() {
            // Act: block it.
            client.changeAccess(new StalwartUserAccount("a1", "ayla", false, false), true);

            // Assert: the mail stays.
            assertThat(stalwart.callsOf("x:Account/set")).noneMatch(call -> call.has("destroy"));
        }

        @Test
        @DisplayName("A refusal is a failure")
        void refusal_fails() {
            // Arrange: the key may not change accounts.
            stalwart.answerMethod("x:Account/set", "{\"notUpdated\":{\"a1\":{\"type\":\"forbidden\"}}}");

            // Act and Assert: retried later.
            assertThatThrownBy(() -> client.changeAccess(new StalwartUserAccount("a1", "ayla", true, false), true))
                    .isInstanceOf(BadGatewayException.class);
        }
    }
}
