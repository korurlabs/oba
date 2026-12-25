package com.korur.oba.apps.mail.dto.internal;

// 1. Framework-level
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;

// 2. Third-party
import tools.jackson.databind.json.JsonMapper;

// 3. Java SDK
import java.util.List;
import java.util.Map;

// 4. Internal
import com.korur.oba.apps.mail.enums.MailboxFolder;
import com.korur.oba.connect.stalwart.dto.StalwartEmail;
import com.korur.oba.connect.stalwart.dto.StalwartMailbox;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Unit tests for {@link MailFolders}.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-25
 * @updated 2026-12-25
 */
@DisplayName("The folders of a mailbox")
class MailFoldersUnitTest {

    private static final JsonMapper JSON = JsonMapper.builder().build();

    private final MailFolders folders = new MailFolders(List.of(folder("f-inbox", "inbox"), folder("f-sent", "sent"),
            folder("f-second", "sent"), folder("f-trash", "trash"), folder("f-own", null)));

    private static StalwartMailbox folder(String id, String role) {
        return new StalwartMailbox(id, role, 0, 0);
    }

    private StalwartEmail email(Map<String, Boolean> mailboxIds) {
        return JSON.convertValue(Map.of("id", "m1", "mailboxIds", mailboxIds), StalwartEmail.class);
    }

    @Nested
    @DisplayName("Finding a folder by its role")
    class Find {

        @Test
        @DisplayName("A folder is found by its role, the first one when two have it")
        void role_findsTheFirstFolder() {
            // Act and Assert: the one the server uses itself.
            assertThat(folders.find("sent")).contains(folder("f-sent", "sent"));
        }

        @Test
        @DisplayName("A role no folder has finds nothing")
        void missingRole_findsNothing() {
            // Act and Assert: there is no archive yet.
            assertThat(folders.find("archive")).isEmpty();
        }
    }

    @Nested
    @DisplayName("Finding the folder a mail is shown in")
    class FindFolderOf {

        @ParameterizedTest(name = "{0} is shown in {1}")
        @CsvSource({"f-inbox,INBOX", "f-sent,SENT", "f-own,ARCHIVE"})
        @DisplayName("A mail is shown in its folder, and in the archive when the user made that folder elsewhere")
        void mailInAFolder_isShownThere(String folderId, MailboxFolder shown) {
            // Act and Assert: the folder of the Mail app.
            assertThat(folders.findFolderOf(email(Map.of(folderId, true)))).contains(shown);
        }

        @Test
        @DisplayName("A mail in two folders is shown in the first one of the menu")
        void mailInTwoFolders_isShownInTheFirst() {
            // Act and Assert: the inbox comes before Sent.
            assertThat(folders.findFolderOf(email(Map.of("f-sent", true, "f-inbox", true))))
                    .contains(MailboxFolder.INBOX);
        }

        @Test
        @DisplayName("A deleted mail is in no folder")
        void deletedMail_isInNoFolder() {
            // Act and Assert: the bin is not shown.
            assertThat(folders.findFolderOf(email(Map.of("f-trash", true)))).isEmpty();
        }
    }

    @Nested
    @DisplayName("Whether a mail is in a folder")
    class IsIn {

        @ParameterizedTest(name = "in f-sent, asked for {0}: {1}")
        @CsvSource({"sent,true", "inbox,false", "archive,false"})
        @DisplayName("Only in the folder it names, and never in one the mailbox does not have")
        void mail_isInItsFolder(String role, boolean isIn) {
            // Act and Assert: a sent mail.
            assertThat(folders.isIn(role, email(Map.of("f-sent", true)))).isEqualTo(isIn);
        }
    }

    @Nested
    @DisplayName("Finding a folder without a role")
    class FindWithoutRole {

        private final MailFolders mixed = new MailFolders(List.of(new StalwartMailbox("f-sent", "sent", 0, 0),
                new StalwartMailbox("f-mine", null, 0, 0)));

        @Test
        @DisplayName("A folder the user made is found")
        void ownFolder_isFound() {
            // Act and Assert: it has no role.
            assertThat(mixed.findWithoutRole("f-mine")).isPresent();
        }

        @ParameterizedTest(name = "{0}")
        @NullSource
        @ValueSource(strings = {"f-sent", "f-other"})
        @DisplayName("A folder with a role, an unknown one or none is not found")
        void otherFolder_isNotFound(String folderId) {
            // Act and Assert: it may not be given a role.
            assertThat(mixed.findWithoutRole(folderId)).isEmpty();
        }
    }
}
