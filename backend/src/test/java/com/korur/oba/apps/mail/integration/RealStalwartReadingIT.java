package com.korur.oba.apps.mail.integration;

// 1. Framework-level
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;

// 3. Java SDK
import java.io.IOException;
import java.time.ZoneOffset;
import java.util.Base64;
import java.util.List;
import java.util.Random;

// 4. Internal
import com.korur.oba.apps.mail.dto.response.MailboxAttachmentResponse;
import com.korur.oba.apps.mail.dto.response.MailboxMessageResponse;
import com.korur.oba.apps.mail.dto.response.MailboxMessageSummaryResponse;
import com.korur.oba.apps.mail.enums.MailboxFolder;
import com.korur.oba.apps.mail.enums.MailboxKey;
import com.korur.oba.apps.mail.enums.MailboxView;
import com.korur.oba.connect.stalwart.dto.StalwartAccount;
import com.korur.oba.dojo.exception.internal.auth.UnauthorizedException;
import com.korur.oba.dojo.exception.internal.business.NotFoundException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@EnabledIfSystemProperty(named = "stalwart.binary", matches = ".+")
@DisplayName("Reading mail on a real Stalwart")
class RealStalwartReadingIT extends AbstractRealStalwartIT {

    private static final String AYLA = RealStalwartServer.AYLA;
    private static final String BERK = RealStalwartServer.BERK;

    @Nested
    @DisplayName("listMail: the mails of a view")
    class ListMail {

        @Test
        @DisplayName("The inbox counts what is unread, lists newest first and finds mail by its words")
        void newMail_isCountedListedAndFound() throws IOException {
            // Arrange: two mails, one with a rare word in its text.
            int unreadBefore = bench.queryService.countMail().inbox();
            receive(MailboxView.INBOX, AYLA, "First", "\nThe zeppelin lands on Friday.\n");
            receive(MailboxView.INBOX, AYLA, "Second", "\nNothing special.\n");

            // Act: count, list and search.
            int unread = bench.queryService.countMail().inbox();
            List<MailboxMessageSummaryResponse> all = bench.list(MailboxView.INBOX, null);
            List<MailboxMessageSummaryResponse> found = bench.list(MailboxView.INBOX, "zeppelin");

            // Assert: both are counted, the newer one is first, and only one holds the word.
            assertThat(unread).isEqualTo(unreadBefore + 2);
            assertThat(all).extracting(MailboxMessageSummaryResponse::subject).containsSubsequence("Second", "First");
            assertThat(found).extracting(MailboxMessageSummaryResponse::subject).containsExactly("First");
            assertThat(found.getFirst().contact().name()).isEqualTo("Sam Sender");
            assertThat(found.getFirst().preview()).contains("zeppelin");
            assertThat(found.getFirst().isUnread()).isTrue();
        }
    }

    @Nested
    @DisplayName("getMail: one mail")
    class GetMail {

        @Test
        @DisplayName("A mail with text and HTML shows both, without scripts and remote pictures")
        void mailInTwoForms_showsBothCleaned() throws IOException {
            // Arrange: a mail in two forms.
            MailboxMessageSummaryResponse row = receive(MailboxView.INBOX, AYLA, "Gr\u00fc\u00dfe", """
                    MIME-Version: 1.0
                    Content-Type: multipart/alternative; boundary=b

                    --b
                    Content-Type: text/plain; charset=utf-8
                    Content-Transfer-Encoding: 8bit

                    Plain gr\u00fc\u00df
                    --b
                    Content-Type: text/html; charset=utf-8
                    Content-Transfer-Encoding: 8bit

                    <p>Rich gr\u00fc\u00df</p><script>x()</script><img src="https://tracker.example/a.png" alt="logo">
                    --b--
                    """);

            // Act: open it.
            MailboxMessageResponse mail = bench.queryService.getMail(row.id(), false, ZoneOffset.UTC);

            // Assert: both texts, cleaned.
            assertThat(mail.text()).isEqualTo("Plain gr\u00fc\u00df");
            assertThat(mail.html()).contains("Rich gr\u00fc\u00df").doesNotContain("script", "tracker.example");
            assertThat(mail.hasBlockedImages()).isTrue();
            assertThat(mail.isCut()).isFalse();
            assertThat(mail.isAutomatic()).isFalse();
        }

        @Test
        @DisplayName("A mail that is only HTML also has a text")
        void onlyHtml_alsoHasAText() throws IOException {
            // Arrange: no plain form, and a list header.
            MailboxMessageSummaryResponse row = receive(MailboxView.INBOX, AYLA, "News",
                    "List-Id: <news.outside.example>\nContent-Type: text/html\n\n<p>One</p><p>Two</p>\n");

            // Act: open it.
            MailboxMessageResponse mail = bench.queryService.getMail(row.id(), false, ZoneOffset.UTC);

            // Assert: the text is made from the HTML, and the list is noticed.
            assertThat(mail.text()).contains("One").contains("Two").doesNotContain("<p>");
            assertThat(mail.html()).contains("<p>One</p>");
            assertThat(mail.isAutomatic()).isTrue();
        }

        @Test
        @DisplayName("A very long text is cut and said to be cut")
        void longText_isCut() throws IOException {
            // Arrange: more than half a mebibyte of text.
            MailboxMessageSummaryResponse row = receive(MailboxView.INBOX, AYLA, "Long",
                    "\n" + "a line of forty characters, or thereby\n".repeat(20_000));

            // Act: open it.
            MailboxMessageResponse mail = bench.queryService.getMail(row.id(), false, ZoneOffset.UTC);

            // Assert: cut, and marked.
            assertThat(mail.isCut()).isTrue();
            assertThat(mail.text().length()).isLessThanOrEqualTo(512 * 1024);
        }

        @Test
        @DisplayName("A photo placed between two texts is listed as a file of the mail")
        void inlinePhoto_isListedAsAFile() throws IOException {
            // Arrange: the usual shape of a photo from a phone.
            MailboxMessageSummaryResponse row = receive(MailboxView.INBOX, AYLA, "Photo", """
                    MIME-Version: 1.0
                    Content-Type: multipart/mixed; boundary=b

                    --b
                    Content-Type: text/plain

                    Look.
                    --b
                    Content-Type: image/jpeg
                    Content-Disposition: inline; filename=beach.jpg
                    Content-Transfer-Encoding: base64

                    /9j/4AAQSkZJRgABAQ==
                    --b
                    Content-Type: text/plain

                    Nice, is it not?
                    --b--
                    """);

            // Act: open the mail.
            MailboxMessageResponse mail = bench.queryService.getMail(row.id(), false, ZoneOffset.UTC);

            // Assert: the photo can be opened.
            assertThat(mail.attachments()).singleElement()
                    .satisfies(file -> assertThat(file.name()).isEqualTo("beach.jpg"));
        }

        @Test
        @DisplayName("A shared mailbox is read by its members and by nobody else")
        void sharedMailbox_isReadByItsMembersOnly() throws IOException {
            // Arrange: a mail to info, of which Ayla is a member and Berk is not.
            MailboxMessageSummaryResponse row = receive(MailboxView.INFO, "info@test.example", "For info", "\nHi\n");

            // Act: Ayla opens it.
            MailboxMessageResponse mail = bench.queryService.getMail(row.id(), false, ZoneOffset.UTC);

            // Assert: it is info's mail; sales and a stranger to info get nothing.
            assertThat(row.mailbox()).isEqualTo(MailboxKey.INFO);
            assertThat(mail.row().folder()).isEqualTo(MailboxFolder.INBOX);
            assertThatThrownBy(() -> bench.list(MailboxView.SALES, null))
                    .isInstanceOf(NotFoundException.class);
            signIn(BERK);
            assertThatThrownBy(() -> bench.list(MailboxView.INFO, null))
                    .isInstanceOf(NotFoundException.class);
            assertThatThrownBy(() -> bench.queryService.getMail(row.id(), false, ZoneOffset.UTC))
                    .isInstanceOf(NotFoundException.class);
        }

        @Test
        @DisplayName("Another person's mailbox cannot be read by naming its ids")
        void mailboxOfSomebodyElse_isRefused() throws IOException {
            // Arrange: a mail of Ayla and the info mailbox, with the ids the server gave them.
            MailboxMessageSummaryResponse row = receive(MailboxView.INBOX, AYLA, "Private", "\nSecret\n");
            String emailId = row.id().substring(row.id().indexOf('.') + 1);
            String aylaAccount = accountId(AYLA);
            String infoAccount = "";
            for (StalwartAccount account : bench.jmapClient.findSession(server.issuer.token(AYLA)).accounts()) {
                if (account.name().startsWith("info@")) {
                    infoAccount = account.id();
                }
            }
            String foreignAccount = infoAccount;
            String berk = server.issuer.token(BERK);

            // Act and Assert: the server itself refuses, whatever the client asks for.
            assertThatThrownBy(() -> bench.mailClient.findEmail(berk, aylaAccount, emailId))
                    .isInstanceOf(NotFoundException.class);
            assertThatThrownBy(() -> bench.mailClient.listMailboxes(berk, foreignAccount))
                    .isInstanceOf(NotFoundException.class);
            assertThatThrownBy(() -> bench.fileClient.openFile(berk, aylaAccount, "any"))
                    .isInstanceOf(com.korur.oba.dojo.exception.internal.infrastructure.ApplicationException.class);
        }
    }

    @Nested
    @DisplayName("openAttachment: the files of a mail")
    class OpenAttachment {

        @Test
        @DisplayName("Attachments are listed with their names and sizes and download byte for byte")
        void binaryFile_comesBackWhole() throws IOException {
            // Arrange: a binary file with a name that is not ASCII.
            byte[] content = new byte[200_000];
            new Random(1).nextBytes(content);
            MailboxMessageSummaryResponse row = receive(MailboxView.INBOX, AYLA, "Files", """
                    MIME-Version: 1.0
                    Content-Type: multipart/mixed; boundary=b

                    --b
                    Content-Type: text/plain

                    See the file.
                    --b
                    Content-Type: application/pdf
                    Content-Disposition: attachment; filename*=utf-8''offr%C3%A9.pdf
                    Content-Transfer-Encoding: base64

                    """ + Base64.getMimeEncoder().encodeToString(content) + "\n--b--\n");

            // Act: open the mail and then the file.
            MailboxMessageResponse mail = bench.queryService.getMail(row.id(), false, ZoneOffset.UTC);
            MailboxAttachmentResponse file = mail.attachments().getFirst();
            byte[] downloaded;
            try (java.io.InputStream stream = bench.queryService.openAttachment(row.id(), file.id()).content()) {
                downloaded = stream.readAllBytes();
            }

            // Assert: one file, whole.
            assertThat(mail.attachments()).hasSize(1);
            assertThat(file.name()).isEqualTo("offr\u00e9.pdf");
            assertThat(file.contentType()).isEqualTo("application/pdf");
            assertThat(file.size()).isEqualTo(content.length);
            assertThat(downloaded).isEqualTo(content);
            assertThatThrownBy(() -> bench.queryService.openAttachment(row.id(), "nothere"))
                    .isInstanceOf(NotFoundException.class);
        }
    }

    @Nested
    @DisplayName("findSession: whose token opens a mailbox")
    class FindSession {

        @Test
        @DisplayName("A token for another service, an expired one and one without a mailbox domain are refused")
        void wrongTokens_areRefused() {
            // Arrange: three tokens the server must not take.
            String otherAudience = server.issuer.sign(AYLA, List.of("account"),
                    java.time.Instant.now().plusSeconds(600));
            String expired = server.issuer.sign(AYLA, List.of(StalwartTestIssuer.AUDIENCE),
                    java.time.Instant.now().minusSeconds(600));
            String foreignDomain = server.issuer.token("eve@elsewhere.example");

            // Act and Assert: each gets no session.
            assertThatThrownBy(() -> bench.jmapClient.findSession(otherAudience))
                    .isInstanceOf(UnauthorizedException.class);
            assertThatThrownBy(() -> bench.jmapClient.findSession(expired)).isInstanceOf(UnauthorizedException.class);
            assertThatThrownBy(() -> bench.jmapClient.findSession(foreignDomain))
                    .isInstanceOf(UnauthorizedException.class);
        }
    }
}
