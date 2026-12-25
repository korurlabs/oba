package com.korur.oba.apps.mail.util;

// 1. Framework-level
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;

// 2. Third-party
import tools.jackson.databind.json.JsonMapper;

// 3. Java SDK
import java.util.List;
import java.util.Map;

// 4. Internal
import com.korur.oba.apps.mail.constant.MailboxConstant;
import com.korur.oba.apps.mail.dto.internal.OpenMailboxes;
import com.korur.oba.apps.mail.enums.MailboxFolder;
import com.korur.oba.apps.mail.enums.MailboxKey;
import com.korur.oba.connect.stalwart.dto.StalwartAccount;
import com.korur.oba.connect.stalwart.dto.StalwartEmail;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Tests of the rule that tells written mail from received mail.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-25
 * @updated 2026-12-25
 */
class MailDirectionUtilUnitTest {

    private static final JsonMapper JSON = JsonMapper.builder().build();
    // Ayla is in info, and not in sales
    private static final OpenMailboxes MAILBOXES = new OpenMailboxes("token", Map.of(
            MailboxKey.OWN, new StalwartAccount("acc-ayla", "ayla@example.test", true),
            MailboxKey.INFO, new StalwartAccount("acc-info", "info@example.test", false)));

    private static StalwartEmail mail(String sender, String recipient) {
        return JSON.convertValue(Map.of("id", "m1", "from", List.of(Map.of("email", sender)),
                "to", List.of(Map.of("email", recipient)), "keywords", Map.of()), StalwartEmail.class);
    }

    @Nested
    @DisplayName("isOutgoing: whether the user's side wrote a mail")
    class IsOutgoing {

        @ParameterizedTest(name = "{0}")
        @EnumSource(value = MailboxFolder.class, names = {"DRAFTS", "SENT"})
        @DisplayName("Drafts and Sent hold only what the user's side wrote")
        void draftOrSent_isOutgoing(MailboxFolder folder) {
            // Act and Assert: whatever address it is from.
            assertThat(MailDirectionUtil.isOutgoing(MAILBOXES, MailboxKey.OWN, folder,
                    mail("old-name@example.test", "berk@example.test"))).isTrue();
        }

        @Test
        @DisplayName("A mail that arrived in the inbox was received, although it names the user as its sender")
        void forgedSender_isReceived() {
            // Act and Assert: anybody can write that address.
            assertThat(MailDirectionUtil.isOutgoing(MAILBOXES, MailboxKey.OWN, MailboxFolder.INBOX,
                    mail("ayla@example.test", "berk@example.test"))).isFalse();
        }

        @ParameterizedTest(name = "from {0} to {1}: {2}")
        @CsvSource({"Ayla@Example.test,berk@example.test,true", "info@example.test,berk@example.test,true",
                "info@example.test,Ayla@example.test,false", "sales@example.test,berk@example.test,false",
                "berk@example.test,ayla@example.test,false"})
        @DisplayName("An archived mail is outgoing when the user sent it, from their own or from a shared address")
        void archivedMail_dependsOnTheSender(String sender, String recipient, boolean isOutgoing) {
            // Act and Assert: a mail a colleague sent to the user from info was received.
            assertThat(MailDirectionUtil.isOutgoing(MAILBOXES, MailboxKey.OWN, MailboxFolder.ARCHIVE,
                    mail(sender, recipient))).isEqualTo(isOutgoing);
        }

        @ParameterizedTest(name = "from {0}: {1}")
        @CsvSource({"info@example.test,true", "ayla@example.test,false"})
        @DisplayName("In the archive of a shared mailbox a mail from its member was received")
        void archivedSharedMail_dependsOnItsOwnAddress(String sender, boolean isOutgoing) {
            // Act and Assert: what the member sends is kept in their own mailbox.
            assertThat(MailDirectionUtil.isOutgoing(MAILBOXES, MailboxKey.INFO, MailboxFolder.ARCHIVE,
                    mail(sender, "berk@example.test"))).isEqualTo(isOutgoing);
        }

        @Test
        @DisplayName("A sent mail that was deleted is still outgoing")
        void deletedOwnMail_isOutgoing() {
            // Act and Assert: the bin holds sent mail too.
            assertThat(MailDirectionUtil.isOutgoing(MAILBOXES, MailboxKey.OWN, MailboxFolder.TRASH,
                    mail("ayla@example.test", "berk@example.test"))).isTrue();
        }

        @Test
        @DisplayName("A blocked mail that was deleted was received, although it names the user as its sender")
        void deletedBlockedMail_isReceived() {
            // Arrange: a forged mail with the mark it got in Blocked.
            StalwartEmail email = JSON.convertValue(Map.of("id", "m1",
                    "from", List.of(Map.of("email", "ayla@example.test")),
                    "keywords", Map.of(MailboxConstant.KEYWORD_BLOCKED, true)), StalwartEmail.class);

            // Act and Assert: received.
            assertThat(MailDirectionUtil.isOutgoing(MAILBOXES, MailboxKey.OWN, MailboxFolder.TRASH, email)).isFalse();
        }

        @Test
        @DisplayName("An archived mail without a sender was received")
        void missingSender_isReceived() {
            // Arrange: a mail that names nobody.
            StalwartEmail email = JSON.convertValue(Map.of("id", "m1"), StalwartEmail.class);

            // Act and Assert: received.
            assertThat(MailDirectionUtil.isOutgoing(MAILBOXES, MailboxKey.OWN, MailboxFolder.ARCHIVE, email)).isFalse();
        }
    }
}
