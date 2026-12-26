package com.korur.oba.apps.mail.helper;

// 1. Framework-level
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

// 2. Third-party
import tools.jackson.databind.JsonNode;

// 3. Java SDK
import java.io.IOException;
import java.util.List;
import java.util.Map;

// 4. Internal
import com.korur.oba.apps.mail.dto.internal.FoundMail;
import com.korur.oba.apps.mail.dto.internal.MailFolders;
import com.korur.oba.apps.mail.dto.internal.MailLocation;
import com.korur.oba.apps.mail.dto.internal.MailRestore;
import com.korur.oba.apps.mail.dto.internal.OpenMailboxes;
import com.korur.oba.apps.mail.enums.MailboxKey;
import com.korur.oba.apps.mail.exception.ExceptionDomainMailError;
import com.korur.oba.apps.mail.mock_data.MailTestBench;
import com.korur.oba.connect.stalwart.config.StalwartConfig;
import com.korur.oba.dojo.exception.internal.business.NotFoundException;
import com.korur.oba.dojo.exception.internal.infrastructure.BadGatewayException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@DisplayName("Changing a mail so that it can be put back")
class MailChangeHelperUnitTest {

    private MailTestBench bench;
    private MailChangeHelper helper;

    @BeforeEach
    void setUp() throws IOException {
        bench = new MailTestBench();
        helper = new MailChangeHelper(bench.validator, bench.mailClient,
                new StalwartConfig(bench.loggingService).stalwartMailWriteClient(bench.jmapClient), bench.mailLocator,
                bench.loggingService);
        bench.stalwart.answerMethod("Email/get", mailIn("f-inbox"));
        bench.stalwart.answerMethod("Email/set", "{\"updated\":{\"m1\":null}}");
    }

    @AfterEach
    void tearDown() {
        bench.close();
    }

    private static String mailIn(String folderId) {
        return "{\"list\":[{\"id\":\"m1\",\"mailboxIds\":{\"" + folderId + "\":true},\"keywords\":{\"$seen\":true}}]}";
    }

    private String lastChange() {
        return bench.stalwart.callsOf("Email/set").getLast().path("update").path("m1").toString();
    }

    @Nested
    @DisplayName("Moving")
    class Move {

        private static final String SAME_NAME = "{\"type\":\"alreadyExists\",\"existingId\":\"f-mine\"}";

        @Test
        @DisplayName("The mail leaves every folder it was in")
        void movedMail_isInOneFolder() {
            // Arrange: a mail in the inbox.
            OpenMailboxes mailboxes = bench.accessHelper.open();
            FoundMail mail = bench.mailLocator.find(mailboxes, "own.m1");

            // Act: block it.
            helper.move(mailboxes, mail, "junk");

            // Assert: the new folder replaces the old one.
            assertThat(lastChange()).isEqualTo("{\"mailboxIds\":{\"f-junk\":true}}");
        }

        @Test
        @DisplayName("The answer names the folder the mail was in and the one it went to")
        void move_answersWhatPutsItBack() {
            // Arrange: a mail in the inbox.
            OpenMailboxes mailboxes = bench.accessHelper.open();
            FoundMail mail = bench.mailLocator.find(mailboxes, "own.m1");

            // Act: block it.
            MailRestore restore = helper.move(mailboxes, mail, "junk");

            // Assert: the way back.
            assertThat(restore).isEqualTo(new MailRestore("own.m1", List.of("f-inbox"), "f-junk", Map.of()));
        }

        @Test
        @DisplayName("A mail that is gone when it should be moved is not found")
        void goneMail_throwsNotFound() {
            // Arrange: somebody destroyed it with another program meanwhile.
            OpenMailboxes mailboxes = bench.accessHelper.open();
            FoundMail mail = bench.mailLocator.find(mailboxes, "own.m1");
            bench.stalwart.answerMethod("Email/set", "{\"notUpdated\":{\"m1\":{\"type\":\"notFound\"}}}");

            // Act and Assert: said so, not taken for a success.
            assertThatThrownBy(() -> helper.move(mailboxes, mail, "junk")).isInstanceOf(NotFoundException.class);
        }

        @Test
        @DisplayName("A folder the mailbox has is used, and none is created")
        void existingFolder_isUsed() {
            // Act: move a mail to Blocked.
            String folderId = moveTo("junk");

            // Assert: the one that is there.
            assertThat(folderId).isEqualTo("f-junk");
            assertThat(bench.stalwart.callsOf("Mailbox/set")).isEmpty();
        }

        @Test
        @DisplayName("The archive is created with its name when the first mail goes there")
        void missingFolder_isCreated() {
            // Arrange: the server gives the new folder an id.
            bench.stalwart.answerMethod("Mailbox/set", "{\"created\":{\"folder\":{\"id\":\"f-new\"}}}");

            // Act: archive a mail.
            String folderId = moveTo("archive");

            // Assert: the new folder, with the role and a name other programs show.
            assertThat(folderId).isEqualTo("f-new");
            assertThat(bench.stalwart.callsOf("Mailbox/set").getFirst().path("create").path("folder").toString())
                    .contains("\"name\":\"Archive\"", "\"role\":\"archive\"");
        }

        @Test
        @DisplayName("Two mails archived at the same moment go to one archive")
        void folderOfAnotherRequest_isUsed() {
            // Arrange: no archive at first, then the one the other request made.
            bench.stalwart.answerMethod("Mailbox/get", "{\"list\":[]}",
                    "{\"list\":[{\"id\":\"f-new\",\"role\":\"archive\"}]}");
            refuseFolder("{\"type\":\"invalidProperties\",\"properties\":[\"role\"]}");

            // Act and Assert: found on the second look.
            assertThat(moveTo("archive")).isEqualTo("f-new");
        }

        @Test
        @DisplayName("A folder the user called Archive becomes the archive")
        void folderOfThatName_getsTheRole() {
            // Arrange: a folder with the name and without the role.
            bench.stalwart.answerMethod("Mailbox/get", "{\"list\":[{\"id\":\"f-mine\",\"role\":null}]}");
            bench.stalwart.answerMethod("Mailbox/set", refusal(SAME_NAME), "{\"updated\":{\"f-mine\":null}}");

            // Act: archive a mail.
            String folderId = moveTo("archive");

            // Assert: that folder, now with the role.
            assertThat(folderId).isEqualTo("f-mine");
            assertThat(bench.stalwart.callsOf("Mailbox/set").getLast().path("update").toString())
                    .isEqualTo("{\"f-mine\":{\"role\":\"archive\"}}");
        }

        @ParameterizedTest(name = "{0}")
        @CsvSource(delimiter = '|', value = {
                "it is used for something else | [{\"id\":\"f-mine\",\"role\":\"sent\"}]", "it is gone again | []"})
        @DisplayName("A folder of that name is left alone unless it is free")
        void usedFolderOfThatName_throwsBadGateway(String what, String folders) {
            // Arrange: the server refuses a second folder of that name.
            bench.stalwart.answerMethod("Mailbox/get", "{\"list\":" + folders + "}");
            refuseFolder(SAME_NAME);

            // Act and Assert: a failure, and no folder changes its role.
            assertThatThrownBy(() -> moveTo("archive")).isInstanceOf(BadGatewayException.class);
            assertThat(bench.stalwart.callsOf("Mailbox/set")).hasSize(1);
        }

        @Test
        @DisplayName("A blocked mail is marked in the change that deletes it")
        void deletedBlockedMail_isMarked() {
            // Arrange: a mail in Blocked.
            bench.stalwart.answerMethod("Email/get", mailIn("f-junk"));

            // Act: delete it.
            moveTo("trash");

            // Assert: folder and mark together, so it is never in the bin without the mark.
            assertThat(change("mailboxIds").toString()).isEqualTo("{\"f-trash\":true}");
            assertThat(change("keywords/oba-blocked").asBoolean()).isTrue();
        }

        @Test
        @DisplayName("The undo of that takes the mark away again")
        void deletedBlockedMail_answersAnUndoWithoutTheMark() {
            // Arrange: a mail in Blocked.
            bench.stalwart.answerMethod("Email/get", mailIn("f-junk"));
            OpenMailboxes mailboxes = bench.accessHelper.open();

            // Act: delete it.
            MailRestore restore = helper.move(mailboxes, bench.mailLocator.find(mailboxes, "own.m1"), "trash");

            // Assert: it had no mark before.
            assertThat(restore).isEqualTo(new MailRestore("own.m1", List.of("f-junk"), "f-trash",
                    Map.of("oba-blocked", false)));
        }

        @Test
        @DisplayName("A blocked mail that leaves the bin loses the mark")
        void restoredBlockedMail_losesTheMark() {
            // Arrange: a blocked mail in the bin.
            bench.stalwart.answerMethod("Email/get", "{\"list\":[{\"id\":\"m1\",\"mailboxIds\":{\"f-trash\":true},"
                    + "\"keywords\":{\"oba-blocked\":true}}]}");

            // Act: move it back to Blocked.
            moveTo("junk");

            // Assert: there the folder says it.
            assertThat(change("keywords/oba-blocked").isNull()).isTrue();
        }

        @Test
        @DisplayName("A mail the user let through is deleted without the mark, also when the server took it for spam")
        void deletedMail_isNotMarked() {
            // Arrange: the server's own mark says nothing about where the mail is.
            bench.stalwart.answerMethod("Email/get", "{\"list\":[{\"id\":\"m1\",\"mailboxIds\":{\"f-inbox\":true},"
                    + "\"keywords\":{\"$junk\":true}}]}");

            // Act: delete it.
            moveTo("trash");

            // Assert: only the folder changes.
            assertThat(lastChange()).isEqualTo("{\"mailboxIds\":{\"f-trash\":true}}");
        }

        private JsonNode change(String field) {
            return bench.stalwart.callsOf("Email/set").getLast().path("update").path("m1").path(field);
        }

        private void refuseFolder(String reason) {
            bench.stalwart.answerMethod("Mailbox/set", refusal(reason));
        }

        private String refusal(String reason) {
            return "{\"notCreated\":{\"folder\":" + reason + "}}";
        }

        private String moveTo(String role) {
            OpenMailboxes mailboxes = bench.accessHelper.open();
            FoundMail mail = bench.mailLocator.find(mailboxes, "own.m1");
            return helper.move(mailboxes, mail, role).movedTo();
        }
    }

    @Nested
    @DisplayName("Finding a folder")
    class FindOrCreateFolder {

        @Test
        @DisplayName("The folder with the role is the one that is used")
        void existingFolder_isFound() {
            // Arrange: the folders of a mailbox.
            OpenMailboxes mailboxes = bench.accessHelper.open();
            MailFolders folders = new MailFolders(bench.mailClient.listMailboxes(mailboxes.accessToken(),
                    MailTestBench.AYLA_ACCOUNT));

            // Act and Assert: Drafts, by its role.
            assertThat(helper.findOrCreateFolder(mailboxes, MailTestBench.AYLA_ACCOUNT, folders, "drafts"))
                    .isEqualTo("f-drafts");
        }
    }

    @Nested
    @DisplayName("Marking")
    class Mark {

        @Test
        @DisplayName("The answer holds what each mark was, and only the marks change")
        void marks_answerWhatTheyWere() {
            // Arrange: a mail that was read.
            OpenMailboxes mailboxes = bench.accessHelper.open();
            FoundMail mail = bench.mailLocator.find(mailboxes, "own.m1");

            // Act: take that mark away.
            MailRestore restore = helper.mark(mailboxes, mail, Map.of("$seen", false));

            // Assert: JMAP takes a mark away with null.
            assertThat(lastChange()).isEqualTo("{\"keywords/$seen\":null}");
            assertThat(restore).isEqualTo(new MailRestore("own.m1", List.of(), null, Map.of("$seen", true)));
        }
    }

    @Nested
    @DisplayName("Throwing away")
    class Discard {

        private final MailLocation location = new MailLocation(MailboxKey.OWN, MailTestBench.AYLA_ACCOUNT, "m1");

        private void discard() {
            helper.discard(bench.accessHelper.open(), location, new MailFolders(
                    bench.mailClient.listMailboxes(MailTestBench.AYLA, MailTestBench.AYLA_ACCOUNT)));
        }

        @Test
        @DisplayName("The mail is in the trash and nowhere else")
        void mail_goesToTheTrash() {
            // Act: throw it away.
            discard();

            // Assert: every other folder is gone.
            assertThat(bench.stalwart.callsOf("Email/set").getFirst().path("update").path("m1").toString())
                    .isEqualTo("{\"mailboxIds\":{\"f-trash\":true}}");
        }

        @Test
        @DisplayName("A mail that is gone is not found")
        void goneMail_throwsNotFound() {
            // Arrange: destroyed in between.
            bench.stalwart.answerMethod("Email/set", "{\"notUpdated\":{\"m1\":{\"type\":\"notFound\"}}}");

            // Act and Assert: nothing to throw away.
            assertThatThrownBy(this::discard).isInstanceOf(NotFoundException.class);
        }
    }

    @Nested
    @DisplayName("Putting back")
    class Restore {

        @Test
        @DisplayName("Folders and marks come back in one change")
        void change_isPutBack() {
            // Arrange: the change moved the mail to Blocked and marked it as read.
            bench.stalwart.answerMethod("Email/get", mailIn("f-junk"));

            // Act: put it back.
            helper.restore(bench.accessHelper.open(),
                    new MailRestore("own.m1", List.of("f-inbox"), "f-junk", Map.of("$seen", false)));

            // Assert: both at once.
            assertThat(bench.stalwart.callsOf("Email/set")).hasSize(1);
            assertThat(lastChange()).contains("\"mailboxIds\":{\"f-inbox\":true}", "\"keywords/$seen\":null");
        }

        @ParameterizedTest(name = "{0}")
        @CsvSource(delimiter = '|', value = {
                "in the bin since | {\"list\":[{\"id\":\"m1\",\"mailboxIds\":{\"f-trash\":true}}]}",
                "destroyed since | {\"list\":[],\"notFound\":[\"m1\"]}"})
        @DisplayName("A mail that somebody moved on, or destroyed, is left alone")
        void movedOnMail_isLeftAlone(String what, String answer) {
            // Arrange: the change put it in Blocked, and it is not there any more.
            MailRestore restore = new MailRestore("own.m1", List.of("f-inbox"), "f-junk", Map.of());
            bench.stalwart.answerMethod("Email/get", answer);

            // Act and Assert: too late.
            assertThatThrownBy(() -> helper.restore(bench.accessHelper.open(), restore))
                    .isInstanceOf(NotFoundException.class)
                    .hasMessage(ExceptionDomainMailError.NOT_CHANGE_FOUND.getMessage());
            assertThat(bench.stalwart.callsOf("Email/set")).isEmpty();
        }

        @Test
        @DisplayName("A mail whose earlier folder was deleted stays where it is")
        void deletedFolder_throwsNotFound() {
            // Arrange: the server does not have the folder any more.
            MailRestore restore = new MailRestore("own.m1", List.of("f-old"), "f-junk", Map.of());
            bench.stalwart.answerMethod("Email/get", mailIn("f-junk"));
            bench.stalwart.answerMethod("Email/set", "{\"notUpdated\":{\"m1\":{\"type\":\"invalidProperties\","
                    + "\"properties\":[\"mailboxIds\"]}}}");

            // Act and Assert: too late.
            assertThatThrownBy(() -> helper.restore(bench.accessHelper.open(), restore))
                    .isInstanceOf(NotFoundException.class)
                    .hasMessage(ExceptionDomainMailError.NOT_CHANGE_FOUND.getMessage());
        }

        @Test
        @DisplayName("A mail of a mailbox the user is not in is never touched")
        void foreignMail_throwsNotFound() {
            // Arrange: Berk sends what puts back a mail of info, which he is not in.
            bench.signIn(MailTestBench.BERK);
            MailRestore restore = new MailRestore("info.m1", List.of("f-inbox"), "f-junk", Map.of());

            // Act and Assert: refused before anything is read.
            assertThatThrownBy(() -> helper.restore(bench.accessHelper.open(), restore))
                    .isInstanceOf(NotFoundException.class);
            assertThat(bench.stalwart.callsOf("Email/get")).isEmpty();
        }
    }

    @Nested
    @DisplayName("Checking whether a mail can be put back")
    class EnsureRestorable {

        private final MailRestore restore = new MailRestore("own.m1", List.of("f-inbox"), "f-junk", Map.of());

        @ParameterizedTest
        @ValueSource(strings = {"f-junk", "f-inbox"})
        @DisplayName("One that is where the change put it, or back already, can be")
        void mailInPlace_passes(String folderId) {
            // Arrange: nobody else moved it.
            bench.stalwart.answerMethod("Email/get", mailIn(folderId));

            // Act: check it.
            helper.ensureRestorable(bench.accessHelper.open(), restore);

            // Assert: a check changes nothing.
            assertThat(bench.stalwart.callsOf("Email/set")).isEmpty();
        }

        @Test
        @DisplayName("One that was moved on cannot")
        void movedOnMail_throwsNotFound() {
            // Arrange: somebody put it in the bin.
            bench.stalwart.answerMethod("Email/get", mailIn("f-trash"));

            // Act and Assert: too late.
            assertThatThrownBy(() -> helper.ensureRestorable(bench.accessHelper.open(), restore))
                    .isInstanceOf(NotFoundException.class)
                    .hasMessage(ExceptionDomainMailError.NOT_CHANGE_FOUND.getMessage());
        }
    }
}
