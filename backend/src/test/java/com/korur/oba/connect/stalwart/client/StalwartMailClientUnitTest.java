package com.korur.oba.connect.stalwart.client;

// 1. Framework-level
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.web.client.RestClient;

// 2. Third-party
import org.mockito.Mockito;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

// 3. Java SDK
import java.io.IOException;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;

// 4. Internal
import com.korur.oba.connect.stalwart.config.StalwartConfig;
import com.korur.oba.connect.stalwart.dto.StalwartEmail;
import com.korur.oba.connect.stalwart.dto.StalwartEmailAddress;
import com.korur.oba.connect.stalwart.dto.StalwartEmailFilter;
import com.korur.oba.connect.stalwart.dto.StalwartMailbox;
import com.korur.oba.connect.stalwart.exception.ExceptionDomainStalwartError;
import com.korur.oba.connect.stalwart.properties.StalwartProperties;
import com.korur.oba.dojo.exception.internal.business.NotFoundException;
import com.korur.oba.dojo.exception.internal.infrastructure.BadGatewayException;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.support.StalwartServerStub;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;

@DisplayName("Reading mail on Stalwart")
class StalwartMailClientUnitTest {

    private static final String TOKEN = "token-of-ayla";
    private static final String ACCOUNT = "acc-ayla";

    private final LoggingService loggingService = mock(LoggingService.class);
    private StalwartServerStub stalwart;
    private StalwartMailClient client;

    @BeforeEach
    void setUp() throws IOException {
        stalwart = new StalwartServerStub();
        stalwart.allow(TOKEN, Map.entry(ACCOUNT, "ayla@example.test"), Map.of());
        StalwartProperties properties = new StalwartProperties();
        properties.setInternalUrl(stalwart.url());
        StalwartConfig config = new StalwartConfig(loggingService);
        client = config.stalwartMailClient(config.stalwartJmapClient(RestClient.builder(), properties),
                JsonMapper.builder().build());
    }

    @AfterEach
    void tearDown() {
        stalwart.close();
    }

    @Nested
    @DisplayName("Listing the folders of a mailbox")
    class ListMailboxes {

        @Test
        @DisplayName("Each folder comes with its role and its numbers, a folder of the user's own without a role")
        void twoFolders_listsBoth() {
            // Arrange: an inbox, and a folder the user made.
            stalwart.answerMethod("Mailbox/get", "{\"list\":[{\"id\":\"f1\",\"role\":\"inbox\",\"totalEmails\":9,"
                    + "\"unreadEmails\":4},{\"id\":\"f2\",\"role\":null,\"totalEmails\":1,\"unreadEmails\":0}]}");

            // Act: list them.
            List<StalwartMailbox> folders = client.listMailboxes(TOKEN, ACCOUNT);

            // Assert: both, as the server gave them.
            assertThat(folders).containsExactly(new StalwartMailbox("f1", "inbox", 9, 4),
                    new StalwartMailbox("f2", null, 1, 0));
        }

        @Test
        @DisplayName("A folder with a word for the number of its mails is a failure of the mail server")
        void folderWithoutANumber_throwsBadGateway() {
            // Arrange: a word stands where the number of mails should be.
            stalwart.answerMethod("Mailbox/get",
                    "{\"list\":[{\"id\":\"f1\",\"role\":\"inbox\",\"totalEmails\":\"many\",\"unreadEmails\":0}]}");

            // Act and Assert: the caller may try again later.
            assertThatThrownBy(() -> client.listMailboxes(TOKEN, ACCOUNT)).isInstanceOf(BadGatewayException.class);
        }

        @ParameterizedTest(name = "{0}")
        @ValueSource(strings = {"\"totalEmails\":null,\"unreadEmails\":0", "\"unreadEmails\":0"})
        @DisplayName("A number the server leaves out is 0, its default")
        void folderWithoutNumbers_countsNothing(String numbers) {
            // Arrange: the server says null, or leaves the number out.
            stalwart.answerMethod("Mailbox/get", "{\"list\":[{\"id\":\"f1\",\"role\":\"inbox\"," + numbers + "}]}");

            // Act and Assert: a folder without mails.
            assertThat(client.listMailboxes(TOKEN, ACCOUNT))
                    .containsExactly(new StalwartMailbox("f1", "inbox", 0, 0));
        }
    }

    @Nested
    @DisplayName("Listing the mails of a folder")
    class ListEmails {

        @Test
        @DisplayName("The mails keep the order of the query, whatever order they are read in")
        void mailsReadInAnotherOrder_keepsNewestFirst() {
            // Arrange: the query finds m2 before m1, and the read returns them the other way round.
            stalwart.answerMethod("Email/query", "{\"ids\":[\"m2\",\"m1\"]}");
            stalwart.answerMethod("Email/get", "{\"list\":[{\"id\":\"m1\"},{\"id\":\"m2\",\"subject\":\"Offer\","
                    + "\"receivedAt\":\"2026-12-24T09:00:00Z\",\"from\":[{\"name\":null,\"email\":\"a@b.test\"}]}]}");

            // Act: list the inbox.
            List<StalwartEmail> emails = client.listEmails(TOKEN, ACCOUNT,
                    new StalwartEmailFilter("f1", " ", false, false), null, 50);

            // Assert: newest first, with what the server said and nothing missing.
            assertThat(emails).extracting(StalwartEmail::id).containsExactly("m2", "m1");
            assertThat(emails.getFirst().receivedAt()).isEqualTo(Instant.parse("2026-12-24T09:00:00Z"));
            assertThat(emails.getFirst().from()).containsExactly(new StalwartEmailAddress(null, "a@b.test"));
            assertThat(emails.getLast().to()).isEmpty();
        }

        @Test
        @DisplayName("A search looks for its words within the folder only")
        void search_staysWithinTheFolder() {
            // Arrange: nothing matches.
            stalwart.answerMethod("Email/query", "{\"ids\":[]}");
            stalwart.answerMethod("Email/get", "{\"list\":[]}");

            // Act: search the folder.
            List<StalwartEmail> emails = client.listEmails(TOKEN, ACCOUNT,
                    new StalwartEmailFilter("f1", " offer ", false, false), null, 50);

            // Assert: both conditions were asked, and no mail text was.
            JsonNode query = stalwart.callsOf("Email/query").getFirst();
            assertThat(emails).isEmpty();
            assertThat(query.path("filter").toString())
                    .contains("\"inMailbox\":\"f1\"", "\"text\":\"offer\"", "\"operator\":\"AND\"");
            assertThat(query.path("limit").asInt()).isEqualTo(50);
            assertThat(stalwart.callsOf("Email/get").getFirst().path("properties").toString())
                    .doesNotContain("bodyValues");
        }

        @Test
        @DisplayName("Unread mail is asked for by the mark that read mail has")
        void unreadOnly_leavesReadMailOut() {
            // Arrange: nothing matches.
            stalwart.answerMethod("Email/query", "{\"ids\":[]}");
            stalwart.answerMethod("Email/get", "{\"list\":[]}");

            // Act: list the unread mail of the folder.
            client.listEmails(TOKEN, ACCOUNT, new StalwartEmailFilter("f1", null, true, false), null, 50);

            // Assert: both conditions were asked.
            assertThat(stalwart.callsOf("Email/query").getFirst().path("filter").toString())
                    .contains("\"inMailbox\":\"f1\"", "\"notKeyword\":\"$seen\"");
        }

        @Test
        @DisplayName("Drafts are left out by the mark they keep in every folder")
        void withoutDrafts_leavesDraftsOut() {
            // Arrange: nothing matches.
            stalwart.answerMethod("Email/query", "{\"ids\":[]}");
            stalwart.answerMethod("Email/get", "{\"list\":[]}");

            // Act: list the folder.
            client.listEmails(TOKEN, ACCOUNT, new StalwartEmailFilter("f1", null, false, true), null, 50);

            // Assert: both conditions were asked.
            assertThat(stalwart.callsOf("Email/query").getFirst().path("filter").toString())
                    .contains("\"inMailbox\":\"f1\"", "\"notKeyword\":\"$draft\"");
        }

        @Test
        @DisplayName("A list of all mail does not ask for a mark")
        void allMail_isNotFilteredByMark() {
            // Arrange: nothing matches.
            stalwart.answerMethod("Email/query", "{\"ids\":[]}");
            stalwart.answerMethod("Email/get", "{\"list\":[]}");

            // Act: list the folder.
            client.listEmails(TOKEN, ACCOUNT, new StalwartEmailFilter("f1", null, false, false), null, 50);

            // Assert: read mail is in it.
            assertThat(stalwart.callsOf("Email/query").getFirst().path("filter").toString())
                    .doesNotContain("notKeyword");
        }

        @Test
        @DisplayName("The next page is counted from the last mail seen")
        void nextPage_goesOnAfterTheLastMail() {
            // Arrange: nothing older.
            stalwart.answerMethod("Email/query", "{\"ids\":[]}");
            stalwart.answerMethod("Email/get", "{\"list\":[]}");

            // Act: go on after m1.
            client.listEmails(TOKEN, ACCOUNT, new StalwartEmailFilter("f1", null, false, false), "m1", 50);

            // Assert: asked from that mail on, not by a number.
            JsonNode query = stalwart.callsOf("Email/query").getFirst();
            assertThat(query.path("anchor").asString()).isEqualTo("m1");
            assertThat(query.path("anchorOffset").asInt()).isEqualTo(1);
        }

        @Test
        @DisplayName("A list that no longer has the mail to go on after is told apart from a missing mailbox")
        void lastMailGone_throwsNotFound() {
            // Arrange: the mail was moved elsewhere meanwhile.
            stalwart.refuseMethod("Email/query", "anchorNotFound");

            // Act and Assert: the caller can start again with the newest mails.
            assertThatThrownBy(() -> client.listEmails(TOKEN, ACCOUNT,
                    new StalwartEmailFilter("f1", null, false, false), "m1", 50))
                    .isInstanceOf(NotFoundException.class)
                    .hasMessage(ExceptionDomainStalwartError.NOT_PAGE_START_FOUND.getMessage());
        }
    }

    @Nested
    @DisplayName("Reading one mail")
    class FindEmail {

        @Test
        @DisplayName("A part without a size is refused, or a mail of any length would pass the limit")
        void partWithoutSize_throwsBadGateway() {
            // Arrange: the server leaves the size out.
            stalwart.answerMethod("Email/get", "{\"list\":[{\"id\":\"m1\",\"textBody\":[{\"partId\":\"1\","
                    + "\"blobId\":\"b1\",\"type\":\"text/plain\"}]}]}");

            // Act and Assert: a failure of the mail server, not a part of 0 bytes.
            assertThatThrownBy(() -> client.findEmail(TOKEN, ACCOUNT, "m1")).isInstanceOf(BadGatewayException.class);
        }

        @Test
        @DisplayName("The mail comes with the parts of its text and their sizes, and never with the text")
        void existingMail_isReadWithoutItsText() {
            // Arrange: a mail sent by a system.
            stalwart.answerMethod("Email/get", "{\"list\":[{\"id\":\"m1\",\"textBody\":[{\"partId\":\"1\","
                    + "\"blobId\":\"b1\",\"size\":9,\"type\":\"text/plain\"}],"
                    + "\"header:Auto-Submitted:asText\":\"auto-generated\"}]}");

            // Act: read it.
            Optional<StalwartEmail> email = client.findEmail(TOKEN, ACCOUNT, "m1");

            // Assert: its marks and the size of its part, and no text was asked for.
            assertThat(email).isPresent();
            assertThat(email.get().textBody().getFirst().size()).isEqualTo(9);
            assertThat(email.get().autoSubmitted()).isEqualTo("auto-generated");
            JsonNode call = stalwart.callsOf("Email/get").getFirst();
            assertThat(call.has("fetchTextBodyValues")).isFalse();
            assertThat(call.has("fetchHTMLBodyValues")).isFalse();
            assertThat(call.path("properties").toString()).doesNotContain("bodyValues");
        }

        @Test
        @DisplayName("A date that is none is a failure of the mail server, and the log does not quote it")
        void wrongDate_throwsBadGatewayAndIsNotLogged() {
            // Arrange: a word of the mail stands where its date should be.
            stalwart.answerMethod("Email/get", "{\"list\":[{\"id\":\"m1\",\"receivedAt\":\"secret subject\"}]}");

            // Act and Assert: the caller may try again later.
            assertThatThrownBy(() -> client.findEmail(TOKEN, ACCOUNT, "m1")).isInstanceOf(BadGatewayException.class);

            // Assert: the failure was logged, without the word.
            assertThat(Mockito.mockingDetails(loggingService).getInvocations()).isNotEmpty()
                    .allSatisfy(invocation -> assertThat(List.of(invocation.getArguments()).toString())
                            .doesNotContain("secret subject"));
        }

        @Test
        @DisplayName("A mail the mailbox does not have is not found")
        void unknownMail_isEmpty() {
            // Arrange: the server knows no such mail.
            stalwart.answerMethod("Email/get", "{\"list\":[],\"notFound\":[\"m9\"]}");

            // Act and Assert: nothing.
            assertThat(client.findEmail(TOKEN, ACCOUNT, "m9")).isEmpty();
        }
    }

    @Nested
    @DisplayName("Reading the text of a mail")
    class ReadTexts {

        @Test
        @DisplayName("Each part comes by its id, cut by the server at the size asked for")
        void parts_areReadById() {
            // Arrange: a part the server cut.
            stalwart.answerMethod("Email/get", "{\"list\":[{\"id\":\"m1\",\"bodyValues\":{\"1\":{\"value\":\"Hi\","
                    + "\"isTruncated\":true}}}]}", "{\"list\":[],\"notFound\":[\"m9\"]}");

            // Act and Assert: the text, and none for a mail that is gone.
            assertThat(client.readTexts(TOKEN, ACCOUNT, "m1", 1000)).containsOnlyKeys("1")
                    .hasEntrySatisfying("1", text -> assertThat(text.isTruncated()).isTrue());
            assertThat(client.readTexts(TOKEN, ACCOUNT, "m9", 1000)).isEmpty();
            assertThat(stalwart.callsOf("Email/get").getFirst().path("maxBodyValueBytes").asInt()).isEqualTo(1000);
        }
    }

    @Nested
    @DisplayName("Finding mails by their subject")
    class FindEmailsBySubject {

        @Test
        @DisplayName("One of the subjects is enough, outside the folders that are left out, and the newest comes first")
        void mails_areFoundByOneOfTheSubjects() {
            // Arrange: the read returns them the other way round.
            stalwart.answerMethod("Email/query", "{\"ids\":[\"m2\",\"m1\"]}");
            stalwart.answerMethod("Email/get", "{\"list\":[{\"id\":\"m1\"},{\"id\":\"m2\"}]}");

            // Act: look for two subjects.
            List<StalwartEmail> emails = client.findEmailsBySubject(TOKEN, ACCOUNT, List.of("Budget", "Plan"),
                    List.of("f-trash", "f-junk"), 20);

            // Assert: in the order of the query, which asked for either and for no more than wanted.
            assertThat(emails).extracting(StalwartEmail::id).containsExactly("m2", "m1");
            JsonNode query = stalwart.callsOf("Email/query").getFirst();
            assertThat(query.path("filter").path("operator").asString()).isEqualTo("AND");
            JsonNode conditions = query.path("filter").path("conditions");
            assertThat(conditions.path(0).path("operator").asString()).isEqualTo("OR");
            assertThat(conditions.path(0).path("conditions").toString())
                    .isEqualTo("[{\"subject\":\"Budget\"},{\"subject\":\"Plan\"}]");
            assertThat(conditions.path(1).toString()).isEqualTo("{\"inMailboxOtherThan\":[\"f-trash\",\"f-junk\"]}");
            assertThat(query.path("limit").asInt()).isEqualTo(20);
        }
    }
}
