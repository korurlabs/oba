package com.korur.oba.apps.mail.integration;

// 1. Framework-level
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.concurrent.DelegatingSecurityContextRunnable;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;

// 2. Third-party
import tools.jackson.databind.JsonNode;

// 3. Java SDK
import java.io.IOException;
import java.io.InputStream;
import java.net.Socket;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

// 4. Internal
import com.korur.oba.apps.mail.dto.request.MailboxFileRequest;
import com.korur.oba.apps.mail.dto.request.MailboxReplyRequest;
import com.korur.oba.apps.mail.dto.request.MailboxWriteRequest;
import com.korur.oba.apps.mail.dto.response.MailboxAttachmentResponse;
import com.korur.oba.apps.mail.dto.response.MailboxDraftResponse;
import com.korur.oba.apps.mail.dto.response.MailboxMessageSummaryResponse;
import com.korur.oba.apps.mail.dto.response.MailboxSentResponse;
import com.korur.oba.apps.mail.enums.MailSendOutcome;
import com.korur.oba.apps.mail.enums.MailboxAnswer;
import com.korur.oba.apps.mail.enums.MailboxFolder;
import com.korur.oba.apps.mail.enums.MailboxKey;
import com.korur.oba.apps.mail.enums.MailboxView;
import com.korur.oba.apps.mail.exception.ExceptionDomainMailError;
import com.korur.oba.connect.stalwart.constant.StalwartConstant;
import com.korur.oba.connect.stalwart.dto.StalwartEmailAddress;
import com.korur.oba.connect.stalwart.dto.StalwartMailbox;
import com.korur.oba.connect.stalwart.dto.StalwartMailboxState;
import com.korur.oba.connect.stalwart.dto.StalwartNewEmail;
import com.korur.oba.connect.stalwart.exception.ExceptionDomainStalwartError;
import com.korur.oba.connect.stalwart.exception.StalwartStateChangedException;
import com.korur.oba.dojo.exception.internal.business.NotFoundException;
import com.korur.oba.dojo.exception.internal.business.ValidationException;
import com.korur.oba.dojo.exception.internal.infrastructure.ApplicationException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@EnabledIfSystemProperty(named = "stalwart.binary", matches = ".+")
@DisplayName("Writing and sending mail on a real Stalwart")
class RealStalwartWriteIT extends AbstractRealStalwartIT {

    private static final String SUBMISSION = "urn:ietf:params:jmap:submission";
    private static final ExecutorService POOL = Executors.newCachedThreadPool();

    private static final String AYLA = RealStalwartServer.AYLA;
    private static final String BERK = RealStalwartServer.BERK;

    private static MailboxWriteRequest written(MailboxKey from, String to, String subject, String draftId,
                                               List<MailboxFileRequest> files) {
        return new MailboxWriteRequest(UUID.randomUUID(), from, to, subject, "Text of " + subject, draftId, files);
    }

    private static MailboxWriteRequest written(String to, String subject) {
        return written(MailboxKey.OWN, to, subject, null, List.of());
    }

    private static MailboxFileRequest upload(String name, byte[] content) {
        MailboxAttachmentResponse file = bench.writeService.uploadFile(
                new MockMultipartFile("file", name, "application/pdf", content));
        return new MailboxFileRequest(file.id(), file.name(), file.contentType());
    }

    private static byte[] bytes(int size) {
        byte[] content = new byte[size];
        new Random(size).nextBytes(content);
        return content;
    }

    private static boolean left(String subject) {
        for (StalwartSmtpSink.Delivered mail : server.sink.delivered()) {
            if (mail.source().contains(subject)) {
                return true;
            }
        }
        return false;
    }

    /** Ayla is not in info any more: a mail she sent from it is still hers, and she cannot write after it. */
    private static void assertNotFollowedUp(MailboxView view, String subject) throws IOException,
            InterruptedException {
        server.setInfoMember(AYLA, false);
        try {
            RealStalwartBench.waitFor("Ayla is out of info", () -> bench.jmapClient.findSession(
                    server.issuer.token(AYLA)).accounts().size() == 1);
            MailboxMessageSummaryResponse mail = find(view, subject).getFirst();
            assertThat(mail.isOutgoing()).isTrue();
            assertThat(mail.contact().address()).isEqualTo(BERK);
            assertThatThrownBy(() -> bench.writeService.replyToMail(mail.id(),
                    new MailboxReplyRequest(UUID.randomUUID(), "One more thing", List.of())))
                    .isInstanceOf(ValidationException.class)
                    .hasMessage(ExceptionDomainMailError.VAL_SENDER_NOT_ALLOWED.getMessage());
            assertThat(find(MailboxView.SENT, "Re: " + subject)).isEmpty();
        } finally {
            server.setInfoMember(AYLA, true);
            RealStalwartBench.waitFor("Ayla is in info again", () -> bench.jmapClient.findSession(
                    server.issuer.token(AYLA)).accounts().size() == 2);
        }
    }

    private static String folderId(String token, String account, String role) {
        for (StalwartMailbox folder : bench.mailClient.listMailboxes(token, account)) {
            if (role.equals(folder.role())) {
                return folder.id();
            }
        }
        throw new AssertionError("No folder " + role);
    }

    /** Calls a mail back at the server and does nothing else, as when Oba stops between its two steps. */
    private static void cancelOnly(String subject) throws IOException, InterruptedException {
        String token = server.issuer.token(AYLA);
        String account = accountId(AYLA);
        String mailId = find(MailboxView.SENT, subject).getFirst().id();
        String submissionId = server.jmap(token, SUBMISSION, "EmailSubmission/query", Map.of("accountId", account,
                "filter", Map.of("emailIds", List.of(mailId.substring(mailId.indexOf('.') + 1))))).path("ids").path(0)
                .asString("");
        JsonNode answer = server.jmap(token, SUBMISSION, "EmailSubmission/set", Map.of("accountId", account,
                "update", Map.of(submissionId, Map.of("undoStatus", "canceled"))));
        assertThat(answer.path("updated").has(submissionId)).as(answer.toString()).isTrue();
    }

    /** Sends the last byte of four files at the same moment, because the server counts a file once it has all of it. */
    private List<String> uploadTogether(String token, String account, byte[] content) throws Exception {
        URI address = URI.create(server.url());
        List<Socket> sockets = new ArrayList<>();
        List<String> answers = new ArrayList<>();
        try {
            for (int index = 0; index < 4; index++) {
                Socket socket = new Socket(address.getHost(), address.getPort());
                sockets.add(socket);
                socket.setSoTimeout(60000);
                socket.getOutputStream().write(("POST /jmap/upload/" + account + "/ HTTP/1.1\r\nHost: x\r\n"
                        + "Connection: close\r\nAuthorization: Bearer " + token
                        + "\r\nContent-Type: application/pdf\r\n"
                        + "Content-Length: " + content.length + "\r\n\r\n").getBytes(StandardCharsets.US_ASCII));
                socket.getOutputStream().write(content, 0, content.length - 1);
            }
            for (Socket socket : sockets) {
                socket.getOutputStream().write(content, content.length - 1, 1);
            }
            for (Socket socket : sockets) {
                answers.add(new String(socket.getInputStream().readAllBytes(), StandardCharsets.UTF_8));
            }
        } finally {
            for (Socket socket : sockets) {
                socket.close();
            }
        }
        return answers;
    }

    private static String sender(String person, MailboxMessageSummaryResponse row) {
        try {
            return stored(person, row.id(), "from").path("from").path(0).path("email").asString("");
        } catch (IOException | InterruptedException exception) {
            throw new IllegalStateException("The mail could not be read", exception);
        }
    }

    @Nested
    @DisplayName("saveDraft: mail that is not finished")
    class SaveDraft {

        @Test
        @DisplayName("A draft is saved without and with half a recipient, replaced, and undone")
        void draftSavedAgain_replacesTheOlderOne() {
            // Arrange: a draft with nobody to send it to.
            MailboxDraftResponse first = bench.writeService.saveDraft(written("", "Draft one"));

            // Act: save it again with half an address.
            MailboxDraftResponse second = bench.writeService.saveDraft(written(MailboxKey.OWN, "ber", "Draft two",
                    first.draftId(), List.of()));

            // Assert: the newer one is the only one, and undo brings the older one back.
            assertThat(find(MailboxView.DRAFTS, "Draft one")).isEmpty();
            assertThat(find(MailboxView.TRASH, "Draft one")).isEmpty();
            assertThat(find(MailboxView.DRAFTS, "Draft two")).hasSize(1);
            assertThat(bench.queryService.getMail(second.draftId(), false, ZoneOffset.UTC).text())
                    .isEqualTo("Text of Draft two");
            bench.changeService.undoChange(second.undoToken());
            assertThat(find(MailboxView.DRAFTS, "Draft one")).hasSize(1);
            assertThat(find(MailboxView.DRAFTS, "Draft two")).isEmpty();
        }

        @Test
        @DisplayName("A draft keeps its files")
        void draftWithAFile_keepsIt() throws IOException {
            // Arrange: a draft with a file, opened again.
            byte[] content = bytes(1000);
            MailboxDraftResponse draft = bench.writeService.saveDraft(written(MailboxKey.OWN, BERK, "Draft with file",
                    null, List.of(upload("a.pdf", content))));
            MailboxAttachmentResponse file = bench.queryService.getMail(draft.draftId(), false, ZoneOffset.UTC)
                    .attachments().getFirst();

            // Act: save it again with the file as the draft names it.
            MailboxDraftResponse again = bench.writeService.saveDraft(written(MailboxKey.OWN, BERK, "Draft with file",
                    draft.draftId(), List.of(new MailboxFileRequest(file.id(), file.name(), file.contentType()))));

            // Assert: the file is still whole.
            MailboxAttachmentResponse kept = bench.queryService.getMail(again.draftId(), false, ZoneOffset.UTC)
                    .attachments().getFirst();
            try (InputStream stream = bench.queryService.openAttachment(again.draftId(), kept.id()).content()) {
                assertThat(stream.readAllBytes()).isEqualTo(content);
            }
        }

        @Test
        @DisplayName("A line break in the subject adds no header")
        void subjectWithALineBreak_staysOneHeader() throws IOException, InterruptedException {
            // Act: a subject that tries to name another recipient.
            String draftId = bench.writeService.saveDraft(written(BERK, "Offer\r\nBcc: eve@outside.example")).draftId();

            // Assert: it is all subject, and there is nobody else.
            JsonNode mail = stored(AYLA, draftId, "subject", "bcc");
            assertThat(mail.path("subject").asString()).startsWith("Offer").endsWith("Bcc: eve@outside.example")
                    .doesNotContain("\r", "\n");
            assertThat(mail.path("bcc").isNull() || mail.path("bcc").isMissingNode()).isTrue();
        }
    }

    @Nested
    @DisplayName("uploadFile: files for a mail")
    class UploadFile {

        @Test
        @DisplayName("Several large files can be uploaded one after another and arrive whole")
        void largeFiles_arriveWhole() throws IOException {
            // Arrange: six files of 11 MB, as a user sends in an afternoon.
            List<MailboxFileRequest> files = new ArrayList<>();
            byte[] content = bytes(11 * 1000 * 1000);

            // Act: upload them, each with its own content, then send one.
            for (int index = 0; index < 6; index++) {
                content[0] = (byte) index;
                files.add(upload("large-" + index + ".pdf", content));
            }
            bench.writeService.sendMail(written(MailboxKey.OWN, BERK, "Large", null, List.of(files.getLast())));

            // Assert: it arrives as it was.
            signIn(BERK);
            MailboxMessageSummaryResponse row = await(MailboxView.INBOX, "Large");
            MailboxAttachmentResponse file = bench.queryService.getMail(row.id(), false, ZoneOffset.UTC)
                    .attachments().getFirst();
            try (InputStream stream = bench.queryService.openAttachment(row.id(), file.id()).content()) {
                assertThat(stream.readAllBytes()).isEqualTo(content);
            }
        }

        @Test
        @DisplayName("Files sent all at once are taken one after the other, where the server itself refuses the second")
        void filesSentAtOnce_areTakenOneByOne() throws Exception {
            // Arrange: four files, as many as one person may have on their way and waiting.
            SecurityContext ayla = SecurityContextHolder.getContext();
            byte[] content = bytes(8 * 1000 * 1000);
            List<CompletableFuture<Void>> uploads = new ArrayList<>();
            for (int index = 0; index < 4; index++) {
                String name = "at-once-" + index + ".pdf";
                uploads.add(CompletableFuture.runAsync(new DelegatingSecurityContextRunnable(
                        () -> upload(name, content), ayla), POOL));
            }

            // Act and Assert: all of them went.
            for (CompletableFuture<Void> upload : uploads) {
                upload.get(60, TimeUnit.SECONDS);
            }

            // Act and Assert: past the queue, the server refuses files that are complete at the same moment.
            String token = server.issuer.token(AYLA);
            String account = accountId(AYLA);
            int refused = 0;
            for (int round = 0; round < 10 && refused == 0; round++) {
                for (String answer : uploadTogether(token, account, content)) {
                    if (answer.startsWith("HTTP/1.1 400")) {
                        refused++;
                        assertThat(answer).contains(StalwartConstant.LIMIT_ERROR);
                    }
                }
            }
            assertThat(refused).isPositive();

            // Act and Assert: the turn is free again.
            assertThat(upload("after.pdf", content).id()).isNotEmpty();
        }
    }

    @Nested
    @DisplayName("sendMail: mail that goes out")
    class SendMail {

        @Test
        @DisplayName("A member sends and answers as the shared mailbox; a stranger to it cannot")
        void memberOfSharedMailbox_writesAsIt() throws IOException {
            // Arrange: a mail to info.
            MailboxMessageSummaryResponse row = receive(MailboxView.INFO, "info@test.example", "To the team", "\nHi\n");

            // Act: write from info and answer as info.
            bench.writeService.sendMail(written(MailboxKey.INFO, BERK, "From the team", null, List.of()));
            bench.writeService.replyToMail(row.id(), new MailboxReplyRequest(UUID.randomUUID(), "Thanks", List.of()));

            // Assert: both carry info's address.
            RealStalwartBench.waitFor("the answer leaves", () -> left("Re: To the team"));
            assertThat(server.sink.delivered()).filteredOn(mail -> mail.source().contains("Re: To the team"))
                    .singleElement().satisfies(mail -> assertThat(mail.source()).contains("<info@test.example>")
                            .doesNotContain("ayla@"));
            signIn(BERK);
            MailboxMessageSummaryResponse received = await(MailboxView.INBOX, "From the team");
            assertThat(received.contact().address()).isEqualTo("info@test.example");
            assertThatThrownBy(() -> bench.writeService.sendMail(written(MailboxKey.INFO, AYLA, "Not mine", null,
                    List.of()))).isInstanceOf(ApplicationException.class);
        }

        @Test
        @DisplayName("A mail to an outside address leaves; a refusal comes back to the sender as a mail")
        void refusalOutside_comesBackAsAMail() {
            // Arrange and Act: one address that exists and one that does not.
            bench.writeService.sendMail(written("eve@outside.example", "Leaving"));
            bench.writeService.sendMail(written("nobody@outside.example", "Bouncing"));

            // Assert: one arrives outside, the other is reported back.
            RealStalwartBench.waitFor("the mail leaves", () -> left("Leaving"));
            RealStalwartBench.waitFor("the bounce arrives",
                    () -> !bench.list(MailboxView.INBOX, "nobody@outside.example").isEmpty());
            assertThat(find(MailboxView.SENT, "Bouncing")).hasSize(1);
        }

        @Test
        @DisplayName("A mail to an address the own domain does not have is refused, not reported as sent")
        void unknownAddressOfTheDomain_isRefused() {
            // Act: the server drops it without a report, so the sender must be told at once.
            MailboxSentResponse answer = bench.writeService.sendMail(written("ghost@test.example", "To a ghost"));

            // Assert: nobody got it, and no copy says otherwise.
            assertThat(answer).isEqualTo(new MailboxSentResponse(null, MailSendOutcome.RECIPIENT_REFUSED,
                    List.of("ghost@test.example")));
            assertThat(find(MailboxView.SENT, "To a ghost")).isEmpty();
        }

        @Test
        @DisplayName("Capital letters in an address make no difference")
        void capitals_arrive() {
            // Act: write the colleague's address in capitals.
            bench.writeService.sendMail(written("BERK@TEST.Example", "In capitals"));

            // Assert: it is in their inbox.
            signIn(BERK);
            assertThat(await(MailboxView.INBOX, "In capitals").subject()).isEqualTo("In capitals");
        }

        @Test
        @DisplayName("Files of more than 25 MB together are refused with their own error, for a draft and for a mail")
        void filesAboveTheLimit_areRefused() {
            // Arrange: three files of 10 MB, and a file that is not there.
            List<MailboxFileRequest> files = new ArrayList<>();
            for (int index = 0; index < 3; index++) {
                files.add(upload("part-" + index + ".pdf", bytes(10 * 1000 * 1000 + index)));
            }
            List<MailboxFileRequest> gone = List.of(new MailboxFileRequest("gone", "gone.pdf", "application/pdf"));

            // Act and Assert: the size is named, and only for the size; two of them are carried.
            assertThatThrownBy(() -> bench.writeService.sendMail(written(MailboxKey.OWN, BERK, "Too much", null,
                    files))).isInstanceOf(ValidationException.class).hasMessageContaining("25 MB together");
            assertThatThrownBy(() -> bench.writeService.saveDraft(written(MailboxKey.OWN, BERK, "Too much", null,
                    files))).isInstanceOf(ValidationException.class).hasMessageContaining("25 MB together");
            assertThatThrownBy(() -> bench.writeService.sendMail(written(MailboxKey.OWN, BERK, "Too much", null, gone)))
                    .isInstanceOf(ApplicationException.class).hasMessageNotContaining("25 MB together");
            assertThat(find(MailboxView.SENT, "Too much")).isEmpty();
            assertThat(find(MailboxView.DRAFTS, "Too much")).isEmpty();
            bench.writeService.sendMail(written(MailboxKey.OWN, BERK, "Just right", null, files.subList(0, 2)));
            signIn(BERK);
            assertThat(await(MailboxView.INBOX, "Just right").subject()).isEqualTo("Just right");
        }

        @Test
        @DisplayName("A file the server does not have any more is told as such, and nothing is sent")
        void unknownFile_isRefused() {
            // Arrange: an id of no file.
            MailboxWriteRequest mail = written(MailboxKey.OWN, BERK, "With a lost file", null,
                    List.of(new MailboxFileRequest("cnothere", "a.pdf", "application/pdf")));

            // Act and Assert: its own error.
            assertThatThrownBy(() -> bench.writeService.sendMail(mail)).isInstanceOf(ValidationException.class)
                    .hasMessage(ExceptionDomainStalwartError.VAL_FILE_GONE.getMessage());
            assertThat(find(MailboxView.SENT, "With a lost file")).isEmpty();
        }

        @Test
        @DisplayName("A large file of a mail that came in is sent on by its id, without an upload")
        void fileOfAReceivedMail_isSentOn() throws IOException {
            // Arrange: 16 MB from outside, which is more than the app lets anybody upload.
            byte[] content = bytes(16 * 1000 * 1000);
            MailboxMessageSummaryResponse row = receive(MailboxView.INBOX, AYLA, "Large one", """
                    MIME-Version: 1.0
                    Content-Type: multipart/mixed; boundary=b

                    --b
                    Content-Type: text/plain

                    See the file.
                    --b
                    Content-Type: application/pdf; name="large.pdf"
                    Content-Disposition: attachment; filename="large.pdf"
                    Content-Transfer-Encoding: base64

                    %s
                    --b--
                    """.formatted(Base64.getMimeEncoder().encodeToString(content)));
            MailboxAttachmentResponse file = bench.queryService.getMail(row.id(), false, ZoneOffset.UTC)
                    .attachments().getFirst();

            // Act: send it on.
            bench.writeService.sendMail(written(MailboxKey.OWN, BERK, "Fwd: Large one", null,
                    List.of(new MailboxFileRequest(file.id(), file.name(), file.contentType()))));

            // Assert: it arrives whole.
            signIn(BERK);
            MailboxMessageSummaryResponse arrived = await(MailboxView.INBOX, "Fwd: Large one");
            assertThat(bench.queryService.getMail(arrived.id(), false, ZoneOffset.UTC).attachments().getFirst().size())
                    .isEqualTo(content.length);
        }

        @Test
        @DisplayName("The same request twice sends one mail")
        void sameRequestTwice_sendsOneMail() {
            // Arrange: one mail with its own id.
            MailboxWriteRequest mail = written(BERK, "Only once");

            // Act: send it, and again as after a lost answer.
            String first = bench.writeService.sendMail(mail).undoToken();
            String second = bench.writeService.sendMail(mail).undoToken();

            // Assert: one mail, and either token takes it back.
            assertThat(find(MailboxView.SENT, "Only once")).hasSize(1);
            assertThat(first).isNotBlank();
            bench.changeService.undoChange(second);
            assertThat(find(MailboxView.SENT, "Only once")).isEmpty();
        }

        @Test
        @DisplayName("The same request after a restart of Oba, which forgot the first one, sends one mail")
        void sameRequestAfterARestart_sendsOneMail() {
            // Arrange: sent by one process.
            MailboxWriteRequest mail = written(BERK, "Once around a restart");
            bench.writeService.sendMail(mail);

            // Act: again by another one.
            RealStalwartBench restarted = new RealStalwartBench(server);
            restarted.signIn(server.issuer.token(AYLA), AYLA, AYLA);
            restarted.writeService.sendMail(mail);

            // Assert: it is there once.
            assertThat(find(MailboxView.SENT, "Once around a restart")).hasSize(1);
            assertThat(find(MailboxView.DRAFTS, "Once around a restart")).isEmpty();
        }

        @Test
        @DisplayName("The server sends nothing for a look at the mailbox that is out of date")
        void oldState_sendsNothing() {
            // Arrange: look, and then something changes.
            String token = server.issuer.token(AYLA);
            String account = accountId(AYLA);
            String drafts = folderId(token, account, "drafts");
            StalwartMailboxState old = bench.submissionClient.findRecentEmails(token, account, List.of(drafts),
                    "nobody@test.example").state();
            bench.writeService.saveDraft(written(BERK, "Came in between"));
            StalwartNewEmail email = new StalwartNewEmail(List.of("old-state@test.example"), Map.of(drafts, true),
                    Map.of("$draft", true), List.of(new StalwartEmailAddress(null, AYLA)),
                    List.of(new StalwartEmailAddress(null, BERK)), "Too late to send", null, null,
                    List.of(Map.of("partId", "1", "type", "text/plain")), Map.of("1", Map.of("value", "Hi")), null);

            // Act and Assert: refused, and no copy is left behind.
            assertThatThrownBy(() -> bench.submissionClient.sendEmail(token, account, email,
                    bench.submissionClient.listIdentities(token, account).getFirst(), old,
                    folderId(token, account, "sent"), 1)).isInstanceOf(StalwartStateChangedException.class);
            assertThat(find(MailboxView.SENT, "Too late to send")).isEmpty();
            assertThat(find(MailboxView.DRAFTS, "Too late to send")).isEmpty();
        }

        @Test
        @DisplayName("A mail that was called back but still lies in Sent goes out when the same request comes again")
        void canceledInSent_isSentAgain() throws IOException, InterruptedException {
            // Arrange: sent, called back, and left in Sent.
            MailboxWriteRequest request = written(BERK, "Second try");
            bench.writeService.sendMail(request);
            cancelOnly("Second try");
            assertThat(find(MailboxView.SENT, "Second try")).hasSize(1);

            // Act: the same request again.
            bench.writeService.sendMail(request);

            // Assert: it is in Sent once, and arrives once.
            assertThat(find(MailboxView.SENT, "Second try")).hasSize(1);
            signIn(BERK);
            await(MailboxView.INBOX, "Second try");
            RealStalwartBench.pause(3000);
            assertThat(find(MailboxView.INBOX, "Second try")).hasSize(1);
        }

        @Test
        @DisplayName("A server that stops in the middle of a call, or is not there, is reported as unreachable")
        void stoppedServer_isReportedAsUnreachable() throws IOException, InterruptedException {
            // Arrange: a server that takes the request and says nothing.
            String token = server.issuer.token(AYLA);
            server.freeze();
            Thread ending = Thread.ofVirtual().start(() -> {
                RealStalwartBench.pause(2000);
                try {
                    server.kill();
                } catch (InterruptedException exception) {
                    Thread.currentThread().interrupt();
                }
            });

            // Act and Assert: ended during the call, and gone afterwards.
            assertThatThrownBy(() -> bench.jmapClient.findSession(token))
                    .isInstanceOf(com.korur.oba.dojo.exception.internal.infrastructure.BadGatewayException.class);
            ending.join();
            assertThatThrownBy(() -> bench.queryService.countMail())
                    .isInstanceOf(com.korur.oba.dojo.exception.internal.infrastructure.BadGatewayException.class);
            assertThatThrownBy(() -> bench.writeService.sendMail(written(BERK, "Nobody there")))
                    .isInstanceOf(com.korur.oba.dojo.exception.internal.infrastructure.BadGatewayException.class);
            server.start();
            assertThat(bench.queryService.countMail()).isNotNull();
        }
    }

    @Nested
    @DisplayName("replyToMail: answers and mails after a mail")
    class ReplyToMail {

        @Test
        @DisplayName("A reply stays in the conversation, marks the mail answered, and can be taken back")
        void reply_staysInTheConversation() throws IOException, InterruptedException {
            // Arrange: a mail with its own message id.
            MailboxMessageSummaryResponse row = receive(MailboxView.INBOX, AYLA, "Question",
                    "Message-ID: <question-1@outside.example>\n\nWell?\n");
            String undone = bench.writeService.replyToMail(row.id(),
                    new MailboxReplyRequest(UUID.randomUUID(), "No", List.of()))
                    .undoToken();
            MailboxAnswer answerBefore = find(MailboxView.INBOX, "Question").getFirst().answer();
            bench.changeService.undoChange(undone);
            MailboxAnswer answerAfter = find(MailboxView.INBOX, "Question").getFirst().answer();

            // Act: answer it for good.
            bench.writeService.replyToMail(row.id(), new MailboxReplyRequest(UUID.randomUUID(), "Yes", List.of()));
            MailboxMessageSummaryResponse reply = find(MailboxView.SENT, "Re: Question").getFirst();
            JsonNode stored = stored(AYLA, reply.id(), "inReplyTo", "references");
            RealStalwartBench.waitFor("the reply leaves", () -> left("Re: Question"));

            // Assert: threaded, answered, and only one reply went out.
            assertThat(answerBefore).isEqualTo(MailboxAnswer.REPLIED);
            assertThat(answerAfter).isNull();
            assertThat(stored.path("inReplyTo").path(0).asString("")).isEqualTo("question-1@outside.example");
            assertThat(stored.path("references").path(0).asString("")).isEqualTo("question-1@outside.example");
            assertThat(reply.contact().address()).isEqualTo("sam@outside.example");
            assertThat(server.sink.delivered()).filteredOn(mail -> mail.source().contains("Re: Question"))
                    .singleElement()
                    .satisfies(mail -> assertThat(mail.source()).contains("In-Reply-To: <question-1@outside.example>",
                            "Yes", "DKIM-Signature").doesNotContain("Bcc"));
        }

        @Test
        @DisplayName("A reply that was requested twice goes out once, and the undo leaves the mail unanswered")
        void sameReplyTwice_goesOutOnce() throws IOException {
            // Arrange: a mail, and a reply whose answer got lost.
            MailboxMessageSummaryResponse row = receive(MailboxView.INBOX, AYLA, "Asked twice", "\nWell?\n");
            MailboxReplyRequest request = new MailboxReplyRequest(UUID.randomUUID(), "No", List.of());
            bench.writeService.replyToMail(row.id(), request);

            // Act: ask again, and undo what the second request answers.
            String undone = bench.writeService.replyToMail(row.id(), request).undoToken();
            int replies = find(MailboxView.SENT, "Re: Asked twice").size();
            bench.changeService.undoChange(undone);

            // Assert: one reply, which is gone again.
            assertThat(replies).isEqualTo(1);
            assertThat(find(MailboxView.SENT, "Re: Asked twice")).isEmpty();
            assertThat(find(MailboxView.INBOX, "Asked twice").getFirst().answer()).isNull();
        }

        @Test
        @DisplayName("A reply to a mail the user sent from the shared mailbox and archived goes to its recipient")
        void archivedSentMail_goesToItsRecipient() {
            // Arrange: a mail from info, whose copy is in Ayla's own mailbox.
            bench.writeService.sendMail(written(MailboxKey.INFO, BERK, "Kept offer", null, List.of()));
            bench.changeService.moveMail(find(MailboxView.SENT, "Kept offer").getFirst().id(), MailboxFolder.ARCHIVE);
            MailboxMessageSummaryResponse archived = find(MailboxView.ARCHIVE, "Kept offer").getFirst();

            // Act: write after it.
            bench.writeService.replyToMail(archived.id(),
                    new MailboxReplyRequest(UUID.randomUUID(), "One more thing", List.of()));

            // Assert: shown with its recipient, who gets the reply too, from info again.
            assertThat(archived.isOutgoing()).isTrue();
            MailboxMessageSummaryResponse reply = find(MailboxView.SENT, "Re: Kept offer").getFirst();
            assertThat(reply.contact().address()).isEqualTo(BERK);
            assertThat(sender(AYLA, reply)).isEqualTo("info@test.example");
        }

        @Test
        @DisplayName("A mail sent from the shared mailbox is followed up from it, and no other address is seen outside")
        void mailFromSharedMailbox_isFollowedUpFromIt() throws IOException, InterruptedException {
            // Arrange: a mail from info to a customer, whose copy is in Ayla's own mailbox.
            bench.writeService.sendMail(written(MailboxKey.INFO, "eve@outside.example", "Team offer", null, List.of()));
            String mailId = find(MailboxView.SENT, "Team offer").getFirst().id();

            // Act: write after it.
            String undoToken = bench.writeService.replyToMail(mailId,
                    new MailboxReplyRequest(UUID.randomUUID(), "One more thing", List.of())).undoToken();

            // Assert: a forward would start from info too, and so did the mail that left.
            assertThat(undoToken).isNotEmpty();
            assertThat(bench.queryService.getMail(mailId, false, ZoneOffset.UTC).from()).isEqualTo(MailboxKey.INFO);
            RealStalwartBench.waitFor("the reply leaves", () -> left("Re: Team offer"));
            assertThat(server.sink.delivered()).filteredOn(mail -> mail.source().contains("Re: Team offer"))
                    .singleElement().satisfies(mail -> assertThat(mail.source()).contains("<info@test.example>")
                            .doesNotContain("ayla"));
        }

        @Test
        @DisplayName("Whoever left the shared mailbox cannot follow up a mail from it, not even from their own address")
        void leftMailbox_isRefused() throws IOException, InterruptedException {
            // Arrange: a mail Ayla sent from info.
            bench.writeService.sendMail(written(MailboxKey.INFO, BERK, "Old offer", null, List.of()));

            // Act and Assert: refused once she left.
            assertNotFollowedUp(MailboxView.SENT, "Old offer");
        }

        @Test
        @DisplayName("Whoever left the shared mailbox cannot follow up a mail from it that they archived either")
        void leftMailboxInTheArchive_isRefused() throws IOException, InterruptedException {
            // Arrange: a mail Ayla sent from info and archived.
            bench.writeService.sendMail(written(MailboxKey.INFO, BERK, "Filed offer", null, List.of()));
            bench.changeService.moveMail(find(MailboxView.SENT, "Filed offer").getFirst().id(), MailboxFolder.ARCHIVE);

            // Act and Assert: refused once she left.
            assertNotFollowedUp(MailboxView.ARCHIVE, "Filed offer");
        }

        @Test
        @DisplayName("Whoever left the shared mailbox cannot follow up a mail from it that they deleted either")
        void leftMailboxInTheBin_isRefused() throws IOException, InterruptedException {
            // Arrange: a mail Ayla sent from info and deleted.
            bench.writeService.sendMail(written(MailboxKey.INFO, BERK, "Binned offer", null, List.of()));
            bench.changeService.deleteMail(find(MailboxView.SENT, "Binned offer").getFirst().id());

            // Act and Assert: refused once she left.
            assertNotFollowedUp(MailboxView.TRASH, "Binned offer");
        }

        @Test
        @DisplayName("A mail that a colleague sent from the shared mailbox is answered there, also from the archive")
        void mailOfAColleague_isAnsweredToTheSharedMailbox() {
            // Arrange: Ayla writes from info to Berk, who is not in info and archives it.
            bench.writeService.sendMail(written(MailboxKey.INFO, BERK, "Team news", null, List.of()));
            signIn(BERK);
            bench.changeService.moveMail(await(MailboxView.INBOX, "Team news").id(), MailboxFolder.ARCHIVE);
            MailboxMessageSummaryResponse archived = find(MailboxView.ARCHIVE, "Team news").getFirst();

            // Act: Berk answers.
            bench.writeService.replyToMail(archived.id(),
                    new MailboxReplyRequest(UUID.randomUUID(), "Thank you", List.of()));

            // Assert: received, and the answer goes from Berk to info.
            assertThat(archived.isOutgoing()).isFalse();
            MailboxMessageSummaryResponse reply = find(MailboxView.SENT, "Re: Team news").getFirst();
            assertThat(sender(BERK, reply)).isEqualTo(BERK);
            assertThat(reply.contact().address()).isEqualTo("info@test.example");
        }
    }

    @Nested
    @DisplayName("undoChange: calling a sent mail back")
    class UndoChange {

        @Test
        @DisplayName("A sent mail waits 20 seconds, and undone in time it never arrives")
        void mailUndoneInTime_neverArrives() {
            // Arrange: two mails to Berk and one to somebody outside, sent together.
            MailboxDraftResponse draft = bench.writeService.saveDraft(written(BERK, "Held"));
            Instant sent = Instant.now();
            bench.writeService.sendMail(written(MailboxKey.OWN, BERK, "Held", draft.draftId(), List.of()));
            String undone = bench.writeService.sendMail(written(BERK, "Taken back")).undoToken();
            String outside = bench.writeService.sendMail(written("eve@outside.example", "Kept inside")).undoToken();

            // Act: take two of them back after a few seconds.
            RealStalwartBench.pause(5000);
            signIn(BERK);
            int heldBefore = find(MailboxView.INBOX, "Held").size();
            signIn(AYLA);
            bench.changeService.undoChange(undone);
            bench.changeService.undoChange(outside);

            // Assert: the third arrives after the hold, the others never.
            assertThat(find(MailboxView.DRAFTS, "Held")).isEmpty();
            assertThat(find(MailboxView.DRAFTS, "Taken back")).hasSize(1);
            assertThat(find(MailboxView.SENT, "Taken back")).isEmpty();
            signIn(BERK);
            await(MailboxView.INBOX, "Held");
            assertThat(heldBefore).isZero();
            assertThat(Duration.between(sent, Instant.now())).isBetween(Duration.ofSeconds(19), Duration.ofSeconds(30));
            RealStalwartBench.pause(8000);
            assertThat(find(MailboxView.INBOX, "Taken back")).isEmpty();
            assertThat(left("Kept inside")).isFalse();
        }

        @Test
        @DisplayName("An undo that cannot put the mail back does not stop it")
        void refusedUndo_sendsTheMail() {
            // Arrange: the copy in Sent was thrown away while the mail waits.
            String undoToken = bench.writeService.sendMail(written(BERK, "Copy gone")).undoToken();
            bench.changeService.deleteMail(find(MailboxView.SENT, "Copy gone").getFirst().id());

            // Act and Assert: refused, and Berk gets it.
            assertThatThrownBy(() -> bench.changeService.undoChange(undoToken)).isInstanceOf(NotFoundException.class);
            signIn(BERK);
            await(MailboxView.INBOX, "Copy gone");
        }

        @Test
        @DisplayName("After the hold the undo answers that it is too late and leaves the mail in Sent")
        void lateUndo_leavesTheMailInSent() {
            // Arrange: a mail that has arrived.
            String undoToken = bench.writeService.sendMail(written(BERK, "Gone")).undoToken();
            signIn(BERK);
            await(MailboxView.INBOX, "Gone");
            signIn(AYLA);

            // Act and Assert: nothing is undone.
            assertThatThrownBy(() -> bench.changeService.undoChange(undoToken)).isInstanceOf(NotFoundException.class);
            assertThat(find(MailboxView.SENT, "Gone")).hasSize(1);
            assertThat(find(MailboxView.DRAFTS, "Gone")).isEmpty();
        }

        @Test
        @DisplayName("A mail that was called back goes on as a draft from the shared mailbox it was sent from")
        void undoneMail_keepsItsSender() {
            // Arrange: a mail from info.
            String undoToken = bench.writeService.sendMail(written(MailboxKey.INFO, BERK, "Called back", null,
                    List.of())).undoToken();

            // Act: call it back.
            bench.changeService.undoChange(undoToken);

            // Assert: the draft starts from info.
            String draftId = find(MailboxView.DRAFTS, "Called back").getFirst().id();
            assertThat(bench.queryService.getMail(draftId, false, ZoneOffset.UTC).from()).isEqualTo(MailboxKey.INFO);
        }

        @Test
        @DisplayName("An undo that called the mail back but did not put it back can be sent again")
        void stuckUndo_isFinished() throws IOException, InterruptedException {
            // Arrange: only the first half of the undo was done.
            String undoToken = bench.writeService.sendMail(written(BERK, "Half undone")).undoToken();
            cancelOnly("Half undone");

            // Act: twice, because an answer can get lost.
            bench.changeService.undoChange(undoToken);
            bench.changeService.undoChange(undoToken);

            // Assert: a draft again.
            assertThat(find(MailboxView.DRAFTS, "Half undone")).hasSize(1);
            assertThat(find(MailboxView.SENT, "Half undone")).isEmpty();
        }
    }
}
