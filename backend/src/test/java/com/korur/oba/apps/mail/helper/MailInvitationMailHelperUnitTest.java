package com.korur.oba.apps.mail.helper;

// 1. Framework-level
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

// 3. Java SDK
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

// 4. Internal
import com.korur.oba.apps.mail.mock_data.MailTestBench;
import com.korur.oba.connect.stalwart.dto.StalwartCalendarEvent;
import com.korur.oba.dojo.logging.service.LoggingService;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-25
 * @updated 2026-12-25
 */
@DisplayName("Finding the mail an event came with")
class MailInvitationMailHelperUnitTest {

    private MailTestBench bench;
    private MailInvitationMailHelper helper;

    @BeforeEach
    void setUp() throws IOException {
        bench = new MailTestBench();
        helper = new MailInvitationMailHelper(bench.mailClient, bench.calendarClient, new LoggingService());
    }

    @AfterEach
    void tearDown() {
        bench.close();
    }

    @Nested
    @DisplayName("Finding it")
    class FindMails {

        @Test
        @DisplayName("Mail is looked for by the title of the events, each once")
        void titles_areTheSubjects() {
            // Arrange: nothing matches.
            haveMails();

            // Act: an event that repeats, and another one.
            findMails(event("u1", " Planning "), event("u1", "Planning"), event("u2", "Demo"));

            // Assert: any of the two.
            assertThat(bench.stalwart.callsOf("Email/query").getFirst().path("filter").toString())
                    .contains("\"OR\"", "[{\"subject\":\"Planning\"},{\"subject\":\"Demo\"}]");
        }

        @Test
        @DisplayName("The bin and Blocked are not looked at, so an older copy that can be answered is found")
        void binAndBlocked_areLeftOut() {
            // Arrange: a mailbox with both.
            bench.stalwart.answerMethod("Mailbox/get", "{\"list\":[{\"id\":\"f-junk\",\"role\":\"junk\"},"
                    + "{\"id\":\"f-bin\",\"role\":\"trash\"},{\"id\":\"f-in\",\"role\":\"inbox\"}]}");
            haveMails();

            // Act: look for the mail of an event.
            findMails(event("u1", "Planning"));

            // Assert: the server leaves both out, before it counts the newest ones.
            assertThat(bench.stalwart.callsOf("Email/query").getFirst().path("filter").toString())
                    .contains("{\"inMailboxOtherThan\":[\"f-bin\",\"f-junk\"]}");
        }

        @ParameterizedTest(name = "only {0}")
        @ValueSource(strings = {"trash", "junk"})
        @DisplayName("With only one of the two that one is left out")
        void oneFolder_isLeftOut(String role) {
            // Arrange: the other one was never made.
            bench.stalwart.answerMethod("Mailbox/get", "{\"list\":[{\"id\":\"f-one\",\"role\":\"%s\"}]}"
                    .formatted(role));
            haveMails();

            // Act: look for the mail of an event.
            findMails(event("u1", "Planning"));

            // Assert: just the one that is there.
            assertThat(bench.stalwart.callsOf("Email/query").getFirst().path("filter").toString())
                    .contains("{\"inMailboxOtherThan\":[\"f-one\"]}");
        }

        @Test
        @DisplayName("Without a bin and Blocked nothing is left out")
        void neitherFolder_leavesNothingOut() {
            // Arrange: nothing was deleted or blocked yet.
            bench.stalwart.answerMethod("Mailbox/get", "{\"list\":[]}");
            haveMails();

            // Act: look for the mail of an event.
            findMails(event("u1", "Planning"));

            // Assert: every folder counts.
            assertThat(bench.stalwart.callsOf("Email/query").getFirst().path("filter").toString())
                    .doesNotContain("inMailboxOtherThan");
        }

        @Test
        @DisplayName("Without a title nothing is looked for, because every mail would match")
        void noTitle_looksForNothing() {
            // Act and Assert: no mail, and no question.
            assertThat(findMails(event("u1", " "), event("u2", null))).isEmpty();
            assertThat(bench.stalwart.callsOf("Email/query")).isEmpty();
        }

        @Test
        @DisplayName("A mail that only has the same words is not the invitation")
        void mailWithoutFile_isLeftOut() {
            // Arrange: no calendar file.
            bench.stalwart.answerMethod("Email/query", "{\"ids\":[\"m1\"]}");
            bench.stalwart.answerMethod("Email/get", "{\"list\":[{\"id\":\"m1\",\"attachments\":[]}]}");

            // Act and Assert: nothing, without reading any file.
            assertThat(findMails(event("u1", "Planning"))).isEmpty();
            assertThat(bench.stalwart.callsOf("CalendarEvent/parse")).isEmpty();
        }

        @Test
        @DisplayName("The answer of a guest is not the invitation")
        void reply_isLeftOut() {
            // Arrange: somebody accepted.
            haveMails(1);
            bench.stalwart.answerMethod("CalendarEvent/parse", "{\"parsed\":{\"b1\":" + file("u1", "reply") + "}}");

            // Act and Assert: nothing to answer in it.
            assertThat(findMails(event("u1", "Planning"))).isEmpty();
        }

        @Test
        @DisplayName("Of an invitation that was sent again the newest mail counts")
        void newestMail_isTaken() {
            // Arrange: two mails with the same event, the newest first, and in one of them a list.
            haveMails(2, 1);
            bench.stalwart.answerMethod("CalendarEvent/parse", "{\"parsed\":{\"b1\":" + file("u1", "request")
                    + ",\"b2\":[" + file("u1", "REQUEST") + "]}}");

            // Act and Assert: with the mailbox it is in.
            assertThat(findMails(event("u1", "Planning"))).containsExactly(Map.entry("u1", "own.m2"));
        }

        @Test
        @DisplayName("Many files are read a few in each call, in one request")
        void manyFiles_areReadInParts() {
            // Arrange: eleven mails with an invitation each.
            haveMails(1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11);
            bench.stalwart.answerMethod("CalendarEvent/parse",
                    "{\"parsed\":{\"b1\":" + file("u1", "request") + "}}",
                    "{\"parsed\":{\"b11\":" + file("u11", "request") + "}}");

            // Act: find those of two events.
            Map<String, String> found = findMails(event("u1", "Planning"), event("u11", "Demo"));

            // Assert: from both calls.
            assertThat(found).containsOnly(Map.entry("u1", "own.m1"), Map.entry("u11", "own.m11"));
            assertThat(bench.stalwart.callsOf("CalendarEvent/parse").getFirst().path("blobIds")).hasSize(10);
            assertThat(bench.stalwart.callsOf("CalendarEvent/parse").getLast().path("blobIds")).hasSize(1);
        }
    }

    private Map<String, String> findMails(StalwartCalendarEvent... events) {
        return helper.findMails(bench.accessHelper.open(), List.of(events));
    }

    private void haveMails(int... numbers) {
        List<String> ids = new ArrayList<>();
        List<String> mails = new ArrayList<>();
        for (int number : numbers) {
            ids.add("\"m%d\"".formatted(number));
            mails.add("{\"id\":\"m%d\",\"attachments\":[{\"blobId\":\"b%d\",\"type\":\"text/calendar\",\"size\":9}]}"
                    .formatted(number, number));
        }
        bench.stalwart.answerMethod("Email/query", "{\"ids\":" + ids + "}");
        bench.stalwart.answerMethod("Email/get", "{\"list\":" + mails + "}");
    }

    private static String file(String uid, String method) {
        return "{\"uid\":\"%s\",\"method\":\"%s\"}".formatted(uid, method);
    }

    private static StalwartCalendarEvent event(String uid, String title) {
        return new StalwartCalendarEvent("e1", uid, title, null, null, null, null, null, null, null, null, null, null,
                null, null);
    }
}
