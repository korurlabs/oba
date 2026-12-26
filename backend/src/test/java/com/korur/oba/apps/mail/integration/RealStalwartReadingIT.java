package com.korur.oba.apps.mail.integration;

// 1. Framework-level
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.web.multipart.MultipartFile;

// 3. Java SDK
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Path;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Random;

// 4. Internal
import com.korur.oba.apps.drive.document.dto.response.DocumentDetailResponse;
import com.korur.oba.apps.drive.document.service.DocumentService;
import com.korur.oba.apps.mail.dto.response.MailboxAttachmentResponse;
import com.korur.oba.apps.mail.dto.response.MailboxMessageResponse;
import com.korur.oba.apps.mail.dto.response.MailboxMessageSummaryResponse;
import com.korur.oba.apps.mail.enums.MailboxFolder;
import com.korur.oba.apps.mail.enums.MailboxKey;
import com.korur.oba.apps.mail.enums.MailboxView;
import com.korur.oba.apps.mail.helper.MailTemporaryFileHelper;
import com.korur.oba.apps.mail.helper.MailTransferLimiter;
import com.korur.oba.apps.mail.mapper.MailboxDriveMapper;
import com.korur.oba.apps.mail.service.impl.MailboxDriveServiceImpl;
import com.korur.oba.apps.mail.validator.MailboxValidator;
import com.korur.oba.connect.stalwart.dto.StalwartAccount;
import com.korur.oba.dojo.exception.internal.auth.UnauthorizedException;
import com.korur.oba.dojo.exception.internal.business.NotFoundException;
import com.korur.oba.dojo.exception.internal.infrastructure.ApplicationException;
import com.korur.oba.shrine.identity.entity.User;

import static com.korur.oba.apps.mail.integration.RealStalwartServer.AYLA;
import static com.korur.oba.apps.mail.integration.RealStalwartServer.BERK;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.when;

@EnabledIfSystemProperty(named = "stalwart.binary", matches = ".+")
@DisplayName("Reading mail on a real Stalwart")
class RealStalwartReadingIT extends AbstractRealStalwartIT {


    @Nested
    @DisplayName("listMail: the mails of a view")
    class ListMail {

        @Test
        @DisplayName("The inbox lists the newest mail first")
        void newMail_isListedFirst() throws IOException {
            // Arrange: two mails, one after the other.
            receive(MailboxView.INBOX, AYLA, "First", "\nHi\n");
            receive(MailboxView.INBOX, AYLA, "Second", "\nHi\n");

            // Act: list the inbox.
            List<MailboxMessageSummaryResponse> inbox = bench.list(MailboxView.INBOX, null);

            // Assert: the newer one is above the older one.
            assertThat(inbox).extracting(MailboxMessageSummaryResponse::subject)
                    .containsSubsequence("Second", "First");
        }

        @Test
        @DisplayName("A search finds a mail by a word of its text and shows who sent it and how it starts")
        void search_findsAWordOfTheText() throws IOException {
            // Arrange: two mails, one with a rare word in its text.
            receive(MailboxView.INBOX, AYLA, "Landing", "\nThe zeppelin lands on Friday.\n");
            receive(MailboxView.INBOX, AYLA, "Ordinary", "\nNothing special.\n");

            // Act: search for the word.
            List<MailboxMessageSummaryResponse> found = bench.list(MailboxView.INBOX, "zeppelin");

            // Assert: only that mail, new, with its sender and its first words.
            assertThat(found).extracting(MailboxMessageSummaryResponse::subject).containsExactly("Landing");
            assertThat(found.getFirst().contact().name()).isEqualTo("Sam Sender");
            assertThat(found.getFirst().preview()).contains("zeppelin");
            assertThat(found.getFirst().isUnread()).isTrue();
        }
    }

    @Nested
    @DisplayName("countMail: the numbers beside the views")
    class CountMail {

        @Test
        @DisplayName("A new mail raises the number of unread mails in the inbox")
        void newMail_isCounted() throws IOException {
            // Arrange: the number before.
            int unreadBefore = bench.queryService.countMail().inbox();
            receive(MailboxView.INBOX, AYLA, "Count me", "\nHi\n");

            // Act: count again.
            int unread = bench.queryService.countMail().inbox();

            // Assert: one more.
            assertThat(unread).isEqualTo(unreadBefore + 1);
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
        @DisplayName("A member of a shared mailbox reads its mail")
        void sharedMailbox_isReadByAMember() throws IOException {
            // Arrange: a mail to info, of which Ayla is a member.
            MailboxMessageSummaryResponse row = receive(MailboxView.INFO, "info@test.example", "For info", "\nHi\n");

            // Act: Ayla opens it.
            MailboxMessageResponse mail = bench.queryService.getMail(row.id(), false, ZoneOffset.UTC);

            // Assert: it is info's mail, in its inbox.
            assertThat(row.mailbox()).isEqualTo(MailboxKey.INFO);
            assertThat(mail.row().folder()).isEqualTo(MailboxFolder.INBOX);
        }

        @Test
        @DisplayName("Somebody who is not in a shared mailbox can neither list it nor open a mail of it")
        void sharedMailbox_isClosedToOthers() throws IOException {
            // Arrange: a mail to info, of which Berk is not a member.
            MailboxMessageSummaryResponse row = receive(MailboxView.INFO, "info@test.example", "Not for Berk",
                    "\nHi\n");
            signIn(BERK);

            // Act and Assert: it is not there for Berk.
            assertThatThrownBy(() -> bench.list(MailboxView.INFO, null)).isInstanceOf(NotFoundException.class);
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
                    .isInstanceOf(ApplicationException.class);
        }
    }

    @Nested
    @DisplayName("openAttachment: the files of a mail")
    class OpenAttachment {

        private MailboxMessageSummaryResponse receiveFile(String subject, byte[] content) throws IOException {
            return receive(MailboxView.INBOX, AYLA, subject, """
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
        }

        @Test
        @DisplayName("Attachments are listed with their names and sizes and download byte for byte")
        void binaryFile_comesBackWhole() throws IOException {
            // Arrange: a binary file with a name that is not ASCII.
            byte[] content = new byte[200_000];
            new Random(1).nextBytes(content);
            MailboxMessageSummaryResponse row = receiveFile("Files", content);

            // Act: open the mail and then the file.
            MailboxMessageResponse mail = bench.queryService.getMail(row.id(), false, ZoneOffset.UTC);
            MailboxAttachmentResponse file = mail.attachments().getFirst();
            byte[] downloaded;
            try (InputStream stream = bench.queryService.openAttachment(row.id(), file.id()).content()) {
                downloaded = stream.readAllBytes();
            }

            // Assert: one file, whole.
            assertThat(mail.attachments()).hasSize(1);
            assertThat(file.name()).isEqualTo("offr\u00e9.pdf");
            assertThat(file.contentType()).isEqualTo("application/pdf");
            assertThat(file.size()).isEqualTo(content.length);
            assertThat(downloaded).isEqualTo(content);
        }

        @Test
        @DisplayName("A file the mail does not have cannot be opened")
        void unknownFile_isNotFound() throws IOException {
            // Arrange: a mail with one file.
            MailboxMessageSummaryResponse row = receiveFile("One file", new byte[10]);

            // Act and Assert: another id opens nothing.
            assertThatThrownBy(() -> bench.queryService.openAttachment(row.id(), "nothere"))
                    .isInstanceOf(NotFoundException.class);
        }

        @Test
        @DisplayName("Drive gets a file whole, can read it a second time, and no copy stays on the disk")
        void file_goesToDriveWhole() throws IOException {
            // Arrange: a mail with a file, and a Drive whose storage needs two tries.
            byte[] content = new byte[3_000_000];
            new Random(2).nextBytes(content);
            MailboxMessageSummaryResponse row = receiveFile("For Drive", content);
            String fileId = bench.queryService.getMail(row.id(), false, ZoneOffset.UTC).attachments().getFirst().id();
            List<byte[]> read = new ArrayList<>();
            List<Path> copies = new ArrayList<>();
            DocumentService documentService = mock(DocumentService.class);
            DocumentDetailResponse document = mock(DocumentDetailResponse.class);
            when(documentService.upload(any(), any(), any(), any(), any())).thenAnswer(call -> {
                MultipartFile file = call.getArgument(4);
                read.add(file.getInputStream().readAllBytes());
                read.add(file.getInputStream().readAllBytes());
                return document;
            });
            MailTemporaryFileHelper temporaryFileHelper = spy(new MailTemporaryFileHelper(
                    new MailboxValidator(bench.loggingService), bench.loggingService));
            doAnswer(call -> {
                copies.add((Path) call.callRealMethod());
                return copies.getLast();
            }).when(temporaryFileHelper).create();
            MailboxDriveServiceImpl driveService = new MailboxDriveServiceImpl(bench.accessHelper, bench.queryService,
                    new MailTransferLimiter(new MailboxValidator(bench.loggingService), bench.loggingService),
                    temporaryFileHelper, documentService, new MailboxDriveMapper(), bench.loggingService);

            // Act: save it.
            driveService.saveAttachment(RealStalwartBench.ORGANIZATION, new User(), row.id(), fileId, null);

            // Assert: byte for byte, twice.
            assertThat(read).hasSize(2).allSatisfy(bytes -> assertThat(bytes).isEqualTo(content));
            assertThat(copies).singleElement().satisfies(copy -> assertThat(copy).doesNotExist());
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
                    Instant.now().plusSeconds(600));
            String expired = server.issuer.sign(AYLA, List.of(StalwartTestIssuer.AUDIENCE),
                    Instant.now().minusSeconds(600));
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
