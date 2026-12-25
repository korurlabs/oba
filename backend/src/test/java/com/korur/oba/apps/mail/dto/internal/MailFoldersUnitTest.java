package com.korur.oba.apps.mail.dto.internal;

// 1. Framework-level
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

// 3. Java SDK
import java.util.List;

// 4. Internal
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

    private final MailFolders folders = new MailFolders(List.of(folder("f-inbox", "inbox"), folder("f-sent", "sent"),
            folder("f-second", "sent"), folder("f-own", null)));

    private static StalwartMailbox folder(String id, String role) {
        return new StalwartMailbox(id, role, 0, 0);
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
}
