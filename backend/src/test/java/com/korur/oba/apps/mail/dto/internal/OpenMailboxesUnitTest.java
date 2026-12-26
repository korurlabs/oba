package com.korur.oba.apps.mail.dto.internal;

// 1. Framework-level
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

// 3. Java SDK
import java.util.Map;

// 4. Internal
import com.korur.oba.apps.mail.enums.MailboxKey;
import com.korur.oba.connect.stalwart.dto.StalwartAccount;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-25
 * @updated 2026-12-25
 */
@DisplayName("The mailboxes a user's sign-in opens")
class OpenMailboxesUnitTest {

    private final OpenMailboxes mailboxes = new OpenMailboxes("secret-token", Map.of(
            MailboxKey.OWN, new StalwartAccount("acc-ayla", "ayla@example.test", true),
            MailboxKey.INFO, new StalwartAccount("acc-info", "info@example.test", false)));

    @Nested
    @DisplayName("The user's own mailbox")
    class OwnMailbox {

        @Test
        @DisplayName("Its id is not that of a shared one")
        void ownAccountId_isTheirOwn() {
            // Act and Assert: drafts and sent mails go there.
            assertThat(mailboxes.ownAccountId()).isEqualTo("acc-ayla");
        }

        @Test
        @DisplayName("Its address is not that of a shared one")
        void ownAddress_isTheirOwn() {
            // Act and Assert: the address others write to.
            assertThat(mailboxes.ownAddress()).isEqualTo("ayla@example.test");
        }
    }

    @Nested
    @DisplayName("Its name in a log")
    class ToString {

        @Test
        @DisplayName("The sign-in is not in it")
        void token_isLeftOut() {
            // Act and Assert: whoever reads the logs opens no mailbox.
            assertThat(mailboxes.toString()).doesNotContain("secret-token");
        }
    }
}
