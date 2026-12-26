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
                "info@example.test,Ayla@example.test,false", "Sales@example.test,berk@example.test,true",
                "sales@example.test,ayla@example.test,false", "sales@other.test,berk@example.test,false",
                "own@example.test,berk@example.test,false", "berk@example.test,ayla@example.test,false"})
        @DisplayName("An archived mail is outgoing when the user sent it, from their own or from a shared address, which may be one they left")
        void archivedMail_dependsOnTheSender(String sender, String recipient, boolean isOutgoing) {
            // Act and Assert: a mail a colleague sent to the user from a shared address was received.
            assertThat(MailDirectionUtil.isOutgoing(MAILBOXES, MailboxKey.OWN, MailboxFolder.ARCHIVE,
                    mail(sender, recipient))).isEqualTo(isOutgoing);
        }

        @Test
        @DisplayName("An archived mail a colleague sent from a shared address with the user in Cc was received")
        void archivedMailWithTheUserInCc_isReceived() {
            // Arrange: from info to a customer, and a copy to Ayla.
            StalwartEmail mail = JSON.convertValue(Map.of("id", "m1", "from", List.of(Map.of("email",
                    "info@example.test")), "to", List.of(Map.of("email", "can@other.test")), "cc",
                    List.of(Map.of("email", "Ayla@example.test")), "keywords", Map.of()), StalwartEmail.class);

            // Act and Assert: she did not write it.
            assertThat(MailDirectionUtil.isOutgoing(MAILBOXES, MailboxKey.OWN, MailboxFolder.ARCHIVE, mail)).isFalse();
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

    @Nested
    @DisplayName("findSender: which mailbox the next mail leaves from")
    class FindSender {

        @ParameterizedTest(name = "{0}: {1}")
        @CsvSource({"Info@example.test,INFO", "ayla@example.test,OWN"})
        @DisplayName("A mail the user wrote goes on from the address it is from, although its copy is in their own")
        void outgoingMail_goesOnFromItsAddress(String sender, MailboxKey expected) {
            // Act and Assert: a mail from info never goes on from Ayla's personal address.
            assertThat(MailDirectionUtil.findSender(MAILBOXES, MailboxKey.OWN, true,
                    mail(sender, "berk@example.test"))).contains(expected);
        }

        @Test
        @DisplayName("Without the mailbox it was written from there is no sender")
        void leftMailbox_hasNoSender() {
            // Act and Assert: Ayla is not in sales any more.
            assertThat(MailDirectionUtil.findSender(MAILBOXES, MailboxKey.OWN, true,
                    mail("sales@example.test", "berk@example.test"))).isEmpty();
        }

        @ParameterizedTest(name = "in {0}")
        @EnumSource(value = MailboxKey.class, names = {"OWN", "INFO"})
        @DisplayName("A received mail is answered from the mailbox it arrived in, whoever it is from")
        void receivedMail_isAnsweredFromWhereItArrived(MailboxKey key) {
            // Act and Assert: the address of the sender does not count.
            assertThat(MailDirectionUtil.findSender(MAILBOXES, key, false,
                    mail("info@example.test", "ayla@example.test"))).contains(key);
        }
    }
}
