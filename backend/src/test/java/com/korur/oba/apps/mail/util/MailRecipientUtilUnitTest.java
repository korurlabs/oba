package com.korur.oba.apps.mail.util;

// 1. Framework-level
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

// 2. Third-party
import tools.jackson.databind.json.JsonMapper;

// 3. Java SDK
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

// 4. Internal
import com.korur.oba.apps.mail.dto.internal.MailRecipients;
import com.korur.oba.apps.mail.dto.internal.OpenMailboxes;
import com.korur.oba.apps.mail.enums.MailboxKey;
import com.korur.oba.connect.stalwart.dto.StalwartAccount;
import com.korur.oba.connect.stalwart.dto.StalwartEmail;
import com.korur.oba.connect.stalwart.dto.StalwartEmailAddress;

import static org.assertj.core.api.Assertions.assertThat;

@DisplayName("Whom the answer to a mail goes to")
class MailRecipientUtilUnitTest {

    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final String AYLA = "ayla@example.test";
    private static final String INFO = "info@example.test";
    // Ayla reads her own mailbox and the shared one of info.
    private static final OpenMailboxes MAILBOXES = new OpenMailboxes("token", Map.of(
            MailboxKey.OWN, new StalwartAccount("acc-ayla", AYLA, true),
            MailboxKey.INFO, new StalwartAccount("acc-info", INFO, false)));

    private static StalwartEmail mail(String from, List<String> replyTo, List<String> to, List<String> cc) {
        return JSON.convertValue(Map.of("id", "m1", "from", people(List.of(from)), "replyTo", people(replyTo),
                "to", people(to), "cc", people(cc)), StalwartEmail.class);
    }

    private static List<Map<String, String>> people(List<String> addresses) {
        List<Map<String, String>> people = new ArrayList<>();
        for (String address : addresses) {
            people.add(Map.of("email", address));
        }
        return people;
    }

    private static void assertPeople(MailRecipients recipients, List<String> to, List<String> cc) {
        assertThat(recipients.to()).extracting(StalwartEmailAddress::email).containsExactlyElementsOf(to);
        assertThat(recipients.cc()).extracting(StalwartEmailAddress::email).containsExactlyElementsOf(cc);
    }

    @Nested
    @DisplayName("A plain answer")
    class FindForReply {

        @Test
        @DisplayName("Goes to the sender, and to nobody else the mail was for")
        void receivedMail_goesToItsSender() {
            // Act and Assert: not to Berk or Dan.
            assertPeople(MailRecipientUtil.findForReply(mail("can@other.test", List.of(),
                    List.of(AYLA, "berk@example.test"), List.of("dan@other.test")), false),
                    List.of("can@other.test"), List.of());
        }

        @Test
        @DisplayName("Goes to every address the sender wants answers at, each once and as they wrote it")
        void replyAddresses_goBeforeTheSender() {
            // Arrange: twice the same address with other capitals, and a line break in its name.
            StalwartEmail mail = JSON.readValue("{\"id\":\"m1\",\"from\":[{\"email\":\"can@other.test\"}],"
                    + "\"replyTo\":[{\"name\":\"Can\\nBcc: x\",\"email\":\"Team@Other.test\"},"
                    + "{\"email\":\"team@other.test\"},{\"name\":\"Nobody\"},{\"email\":\"desk@other.test\"}]}",
                    StalwartEmail.class);

            // Act and Assert: the name is only words.
            assertThat(MailRecipientUtil.findForReply(mail, false).to()).containsExactly(
                    new StalwartEmailAddress("Can Bcc: x", "Team@Other.test"),
                    new StalwartEmailAddress(null, "desk@other.test"));
        }

        @Test
        @DisplayName("To a mail of the user goes to everybody in To")
        void ownMail_goesToItsRecipients() {
            // Act and Assert: not to Ayla, nor to the reply address she gave.
            assertPeople(MailRecipientUtil.findForReply(mail(AYLA, List.of(INFO),
                    List.of("can@other.test", "berk@example.test"), List.of("dan@other.test")), true),
                    List.of("can@other.test", "berk@example.test"), List.of());
        }
    }

    @Nested
    @DisplayName("An answer to everybody")
    class FindForReplyAll {

        @Test
        @DisplayName("Goes to the sender and the others in To, keeps Cc apart, and names nobody twice")
        void receivedMail_goesToEverybodyElse() {
            // Arrange: Can wrote, is in Cc himself, and Berk is in both.
            StalwartEmail mail = mail("can@other.test", List.of(), List.of("Ayla@Example.test", "berk@example.test"),
                    List.of("Berk@example.test", "CAN@other.test", "dan@other.test"));

            // Act and Assert: not to Ayla.
            assertPeople(MailRecipientUtil.findForReplyAll(MAILBOXES, mail, false, AYLA),
                    List.of("can@other.test", "berk@example.test"), List.of("dan@other.test"));
        }

        @Test
        @DisplayName("Leaves out the user's shared mailboxes, and keeps one they are not in")
        void ownSharedMailbox_isLeftOut() {
            // Arrange: to Ayla, to info, which she reads, and to sales, which she does not.
            StalwartEmail mail = mail("can@other.test", List.of(), List.of(AYLA, INFO), List.of("sales@example.test"));

            // Act and Assert: the same from her own mailbox and from info.
            assertPeople(MailRecipientUtil.findForReplyAll(MAILBOXES, mail, false, AYLA),
                    List.of("can@other.test"), List.of("sales@example.test"));
            assertPeople(MailRecipientUtil.findForReplyAll(MAILBOXES, mail, false, INFO),
                    List.of("can@other.test"), List.of("sales@example.test"));
        }

        @Test
        @DisplayName("Reaches a colleague who wrote from a shared mailbox the user is in")
        void sharedMailboxAsSender_getsTheAnswer() {
            // Act and Assert: info is one of Ayla's, and still the one who asked.
            assertPeople(MailRecipientUtil.findForReplyAll(MAILBOXES, mail(INFO, List.of(),
                    List.of(AYLA, "can@other.test"), List.of()), false, AYLA),
                    List.of(INFO, "can@other.test"), List.of());
        }

        @Test
        @DisplayName("Does not go back to the address it leaves from")
        void replyAddressOfTheAnswer_isLeftOut() {
            // Arrange: Berk wrote to a customer and wants the answers in info, which got a copy.
            StalwartEmail mail = mail("berk@example.test", List.of("berk@example.test", INFO),
                    List.of("can@other.test"), List.of(INFO));

            // Act and Assert: answered from info.
            assertPeople(MailRecipientUtil.findForReplyAll(MAILBOXES, mail, false, INFO),
                    List.of("berk@example.test", "can@other.test"), List.of());
        }

        @Test
        @DisplayName("Leaves out an address no mail can go to")
        void brokenAddress_isLeftOut() {
            // Arrange: a group without an address, and half an address.
            StalwartEmail mail = JSON.readValue("{\"id\":\"m1\",\"from\":[{\"email\":\"can@other.test\"}],"
                    + "\"to\":[{\"name\":\"Team\"},{\"email\":\"berk\"}],\"cc\":[{\"email\":\"dan@\"},"
                    + "{\"email\":\"eve@other.test\"}]}", StalwartEmail.class);

            // Act and Assert: the others still get it.
            assertPeople(MailRecipientUtil.findForReplyAll(MAILBOXES, mail, false, AYLA),
                    List.of("can@other.test"), List.of("eve@other.test"));
        }

        @Test
        @DisplayName("To a mail of the user goes to the people it went to, also in the other mailboxes of the user")
        void ownMail_goesToThePeopleItWentTo() {
            // Arrange: from info to a customer and to info, with Ayla in Cc.
            StalwartEmail mail = mail(INFO, List.of(), List.of("can@other.test", INFO),
                    List.of("dan@other.test", AYLA));

            // Act and Assert: only info, which it leaves from, is left out.
            assertPeople(MailRecipientUtil.findForReplyAll(MAILBOXES, mail, true, INFO),
                    List.of("can@other.test"), List.of("dan@other.test", AYLA));
        }

        @Test
        @DisplayName("Still has somebody in To when everybody there was the user")
        void nobodyElse_keepsTheOneToAnswer() {
            // Act and Assert: a note Ayla sent to herself, with Dan in Cc.
            assertPeople(MailRecipientUtil.findForReplyAll(MAILBOXES, mail(AYLA, List.of(), List.of(AYLA),
                    List.of("dan@other.test")), true, AYLA), List.of(AYLA), List.of("dan@other.test"));
        }
    }
}
