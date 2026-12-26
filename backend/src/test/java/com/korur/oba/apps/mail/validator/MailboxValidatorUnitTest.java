package com.korur.oba.apps.mail.validator;

// 1. Framework-level
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.HttpStatus;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.web.multipart.MultipartFile;

// 2. Third-party
import org.assertj.core.api.ThrowableAssert;
import tools.jackson.databind.json.JsonMapper;

// 3. Java SDK
import java.io.IOException;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.mail.constant.MailboxConstant;
import com.korur.oba.apps.mail.dto.internal.FoundMail;
import com.korur.oba.apps.mail.dto.internal.MailAccountDomain;
import com.korur.oba.apps.mail.dto.internal.MailFolders;
import com.korur.oba.apps.mail.dto.internal.MailLocation;
import com.korur.oba.apps.mail.dto.internal.MailRestore;
import com.korur.oba.apps.mail.entity.MailAccount;
import com.korur.oba.apps.mail.enums.MailboxFolder;
import com.korur.oba.apps.mail.enums.MailboxKey;
import com.korur.oba.apps.mail.exception.ExceptionDomainMailError;
import com.korur.oba.apps.mail.mock_data.MailTestBench;
import com.korur.oba.connect.outbox.entity.OutboxEvent;
import com.korur.oba.connect.outbox.enums.OutboxEventType;
import com.korur.oba.connect.stalwart.dto.StalwartEmail;
import com.korur.oba.connect.stalwart.dto.StalwartEmailAddress;
import com.korur.oba.connect.stalwart.dto.StalwartNewEmail;
import com.korur.oba.connect.stalwart.dto.StalwartIdentity;
import com.korur.oba.connect.stalwart.dto.StalwartMailbox;
import com.korur.oba.connect.stalwart.dto.StalwartSentEmail;
import com.korur.oba.dojo.exception.enums.ExceptionApiError;
import com.korur.oba.dojo.exception.external.InternalProcessException;
import com.korur.oba.dojo.exception.internal.business.ConflictException;
import com.korur.oba.dojo.exception.internal.business.NotFoundException;
import com.korur.oba.dojo.exception.internal.business.TooManyRequestsException;
import com.korur.oba.dojo.exception.internal.business.ValidationException;
import com.korur.oba.dojo.exception.internal.infrastructure.ApplicationException;
import com.korur.oba.dojo.exception.internal.infrastructure.BadGatewayException;
import com.korur.oba.dojo.exception.internal.infrastructure.ServiceUnavailableException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@DisplayName("The checks of the Mail app")
class MailboxValidatorUnitTest {

    private MailTestBench bench;

    @BeforeEach
    void setUp() throws IOException {
        bench = new MailTestBench();
    }

    @AfterEach
    void tearDown() {
        bench.close();
    }

    private static MultipartFile fileOfSize(long size) {
        return new MockMultipartFile("file", "offer.pdf", "application/pdf", new byte[]{1}) {
            @Override
            public long getSize() {
                return size;
            }
        };
    }

    @Nested
    @DisplayName("The size of a download")
    class EnsureFileSize {

        @Test
        @DisplayName("A file of exactly the limit is fine")
        void fileAtTheLimit_passes() {
            // Act and Assert: nothing is thrown.
            assertThatCode(() -> bench.validator.ensureFileSize(MailboxConstant.FILE_MAX_BYTES))
                    .doesNotThrowAnyException();
        }

        @Test
        @DisplayName("One byte more is refused")
        void fileOverTheLimit_isRefused() {
            // Act and Assert: the code the web app shows a text for.
            assertThatThrownBy(() -> bench.validator.ensureFileSize(MailboxConstant.FILE_MAX_BYTES + 1))
                    .isExactlyInstanceOf(ValidationException.class)
                    .hasMessage(ExceptionDomainMailError.VAL_ATTACHMENT_TOO_LARGE.getMessage());
        }
    }

    @Nested
    @DisplayName("An uploaded file")
    class EnsureUploadableFile {

        @Test
        @DisplayName("A file of exactly the limit is fine")
        void fileAtTheLimit_passes() {
            // Act and Assert: nothing is thrown.
            assertThatCode(() -> bench.validator.ensureUploadableFile(fileOfSize(MailboxConstant.FILE_MAX_BYTES)))
                    .doesNotThrowAnyException();
        }

        @Test
        @DisplayName("One byte more is refused with 413 and the limit")
        void fileOverTheLimit_isRefused() {
            // Act and Assert: what the filter in front of it answers too.
            assertThatThrownBy(() -> bench.validator.ensureUploadableFile(
                    fileOfSize(MailboxConstant.FILE_MAX_BYTES + 1)))
                    .isExactlyInstanceOf(ApplicationException.class)
                    .hasFieldOrPropertyWithValue("statusCode", HttpStatus.PAYLOAD_TOO_LARGE)
                    .hasFieldOrPropertyWithValue("errorCode", ExceptionApiError.FILE_TOO_LARGE.getCode());
        }

        @Test
        @DisplayName("A request without a file is refused")
        void missingFile_isRefused() {
            // Act and Assert: the caller's mistake.
            assertThatThrownBy(() -> bench.validator.ensureUploadableFile(null))
                    .isExactlyInstanceOf(ValidationException.class);
        }
    }

    @Nested
    @DisplayName("The recipients")
    class EnsureRecipients {

        @Test
        @DisplayName("One bare address is fine")
        void address_passes() {
            // Act and Assert: nothing is thrown.
            assertThatCode(() -> bench.validator.ensureRecipients(mail(List.of("berk@example.test"), List.of())))
                    .doesNotThrowAnyException();
        }

        @ParameterizedTest
        @NullSource
        @ValueSource(strings = {"", "berk", "berk@example.test, can@other.test", "Berk <berk@example.test>",
                "berk@example.test\r\nBcc: can@other.test"})
        @DisplayName("Anything else is refused, so nothing can add a recipient or a header")
        void noAddress_isRefused(String address) {
            // Arrange: a mail to it.
            StalwartNewEmail mail = mail(Collections.singletonList(address), List.of());

            // Act and Assert: it is not sent.
            assertThatThrownBy(() -> bench.validator.ensureRecipients(mail))
                    .isInstanceOf(ValidationException.class);
        }

        @Test
        @DisplayName("A mail to nobody is refused, also when somebody is in Cc")
        void nobody_isRefused() {
            // Act and Assert: To is empty.
            assertThatThrownBy(() -> bench.validator.ensureRecipients(mail(List.of(), List.of("berk@example.test"))))
                    .isInstanceOf(ValidationException.class);
        }

        @Test
        @DisplayName("One wrong address among right ones is refused, in To and in Cc")
        void wrongAddressAmongRightOnes_isRefused() {
            // Arrange: a wrong one in To, and one in Cc.
            StalwartNewEmail wrongTo = mail(List.of("berk", "berk@example.test"), List.of("can@other.test"));
            StalwartNewEmail wrongCc = mail(List.of("berk@example.test"), List.of("can@other.test", "eve@"));

            // Act and Assert: the mail goes to all or to none.
            assertThatThrownBy(() -> bench.validator.ensureRecipients(wrongTo))
                    .isInstanceOfSatisfying(ValidationException.class, exception ->
                            assertThat(exception.getErrorCode()).isEqualTo("MAIL_VAL_004"));
            assertThatThrownBy(() -> bench.validator.ensureRecipients(wrongCc))
                    .isInstanceOf(ValidationException.class);
        }

        private StalwartNewEmail mail(List<String> to, List<String> cc) {
            return StalwartNewEmail.builder().to(toAddresses(to)).cc(toAddresses(cc)).build();
        }

        private List<StalwartEmailAddress> toAddresses(List<String> addresses) {
            List<StalwartEmailAddress> recipients = new ArrayList<>();
            for (String address : addresses) {
                recipients.add(new StalwartEmailAddress(null, address));
            }
            return recipients;
        }
    }

    @Nested
    @DisplayName("The id of a mail to send")
    class EnsureSendId {

        @Test
        @DisplayName("A mail with an id is fine")
        void id_passes() {
            // Act and Assert: nothing is thrown.
            assertThatCode(() -> bench.validator.ensureSendId(UUID.randomUUID())).doesNotThrowAnyException();
        }

        @Test
        @DisplayName("Without one a mail could be sent twice, so it is refused")
        void missingId_isRefused() {
            // Act and Assert: it is not sent.
            assertThatThrownBy(() -> bench.validator.ensureSendId(null)).isInstanceOf(ValidationException.class);
        }
    }

    @Nested
    @DisplayName("The draft a mail goes on with")
    class EnsureOwnDraft {

        private FoundMail find(String mailId, String folderId) {
            bench.stalwart.answerMethod("Email/get",
                    "{\"list\":[{\"id\":\"m1\",\"mailboxIds\":{\"" + folderId + "\":true}}]}");
            return bench.mailLocator.find(bench.accessHelper.open(), mailId);
        }

        @Test
        @DisplayName("A draft of the user's own is one")
        void ownDraft_passes() {
            // Arrange: a draft of Ayla's.
            FoundMail draft = find("own.m1", "f-drafts");

            // Act and Assert: nothing is thrown.
            assertThatCode(() -> bench.validator.ensureOwnDraft(draft)).doesNotThrowAnyException();
        }

        @ParameterizedTest(name = "{0} in {1}")
        @CsvSource({"own.m1,f-inbox", "info.m1,f-drafts"})
        @DisplayName("A received mail and a draft of a shared mailbox are none: saving again replaces the draft")
        void otherMail_isRefused(String mailId, String folderId) {
            // Arrange: another mail.
            FoundMail mail = find(mailId, folderId);

            // Act and Assert: it is not touched.
            assertThatThrownBy(() -> bench.validator.ensureOwnDraft(mail)).isInstanceOf(NotFoundException.class);
        }
    }

    @Nested
    @DisplayName("What the mail server says of a mail to send")
    class EnsureTaken {

        @Test
        @DisplayName("Without a refusal the mail was taken")
        void noRefusal_passes() {
            // Act and Assert: nothing is thrown.
            assertThatCode(() -> bench.validator.ensureTaken(new StalwartSentEmail("m9", "s1", null), List.of()))
                    .doesNotThrowAnyException();
        }

        @Test
        @DisplayName("A refusal for an address is no error, because the answer names the address")
        void outsideAddress_passes() {
            // Arrange: a refusal of the server.
            StalwartSentEmail sent = new StalwartSentEmail("m9", null, "not one of its own domains");

            // Act and Assert: nothing is thrown.
            assertThatCode(() -> bench.validator.ensureTaken(sent, List.of("selin@out.test")))
                    .doesNotThrowAnyException();
        }

        @ParameterizedTest
        @ValueSource(strings = {"", "Too many mails today."})
        @DisplayName("Any other reason says that the mail was not sent, without the words of the server")
        void otherReason_isNotSent(String reason) {
            // Arrange: a refusal of another kind.
            StalwartSentEmail sent = new StalwartSentEmail("m9", null, reason);

            // Act and Assert: not sent.
            assertThatThrownBy(() -> bench.validator.ensureTaken(sent, List.of()))
                    .isInstanceOf(ValidationException.class)
                    .hasMessage(ExceptionDomainMailError.VAL_MAIL_NOT_SENT.getMessage());
        }
    }

    @Nested
    @DisplayName("Why nobody got a mail")
    class EnsureExplained {

        @Test
        @DisplayName("A reason the answer can name is no error")
        void explained_passes() {
            // Act and Assert: nothing is thrown.
            assertThatCode(() -> bench.validator.ensureExplained(true, "m9")).doesNotThrowAnyException();
        }

        @Test
        @DisplayName("Any other reason says that the mail was not sent")
        void unexplained_isNotSent() {
            // Act and Assert: not sent.
            assertThatThrownBy(() -> bench.validator.ensureExplained(false, "m9"))
                    .isInstanceOf(ValidationException.class)
                    .hasMessage(ExceptionDomainMailError.VAL_MAIL_NOT_SENT.getMessage());
        }
    }

    @Nested
    @DisplayName("The address a mail is sent from")
    class EnsureSender {

        @Test
        @DisplayName("An address the mail server lists is fine")
        void listedAddress_passes() {
            // Arrange: the server's entry for it.
            StalwartIdentity ayla = new StalwartIdentity("i1", "Ayla", "ayla@example.test");

            // Act and Assert: the entry is handed on.
            assertThat(bench.validator.ensureSender(Optional.of(ayla), MailboxKey.OWN)).isEqualTo(ayla);
        }

        @Test
        @DisplayName("Any other address is refused")
        void otherAddress_isRefused() {
            // Act and Assert: she may not send from it.
            assertThatThrownBy(() -> bench.validator.ensureSender(Optional.empty(), MailboxKey.INFO))
                    .isInstanceOf(ValidationException.class);
        }
    }

    @Nested
    @DisplayName("A turn to pass a file on")
    class EnsureTurn {

        @Test
        @DisplayName("Whoever has one goes on")
        void turn_passes() {
            // Act and Assert: nothing to say.
            assertThatCode(() -> bench.validator.ensureTurn(true, "acc-ayla")).doesNotThrowAnyException();
        }

        @Test
        @DisplayName("Whoever has none is told when to try again")
        void noTurn_isRefused() {
            // Act and Assert: the web app tells it from other refusals by the code, and waits as long as it is told.
            assertThatThrownBy(() -> bench.validator.ensureTurn(false, "acc-ayla")).isInstanceOfSatisfying(
                    TooManyRequestsException.class, refusal -> {
                        assertThat(refusal.getErrorCode())
                                .isEqualTo(ExceptionDomainMailError.API_TRANSFERS_BUSY.getCode());
                        assertThat(refusal.getRetryAfter()).isEqualTo(MailboxConstant.TRANSFER_RETRY_AFTER);
                    });
        }
    }

    @Nested
    @DisplayName("The mailbox a reply leaves from")
    class EnsureSenderMailbox {

        private final FoundMail answered = new FoundMail(new MailLocation(MailboxKey.OWN, "acc-ayla", "m1"),
                MailboxFolder.SENT, new MailFolders(List.of()), null);

        @Test
        @DisplayName("One the user is in is fine")
        void openMailbox_passes() {
            // Act and Assert: the mailbox is handed on.
            assertThat(bench.validator.ensureSenderMailbox(Optional.of(MailboxKey.INFO), answered))
                    .isEqualTo(MailboxKey.INFO);
        }

        @Test
        @DisplayName("One the user has left is refused")
        void leftMailbox_isRefused() {
            // Act and Assert: the web app tells it from a wrong recipient by the code.
            assertThatThrownBy(() -> bench.validator.ensureSenderMailbox(Optional.empty(), answered))
                    .isInstanceOfSatisfying(ValidationException.class, refusal -> assertThat(refusal.getErrorCode())
                            .isEqualTo(ExceptionDomainMailError.VAL_SENDER_NOT_ALLOWED.getCode()));
        }
    }

    @Nested
    @DisplayName("Calling a mail back")
    class EnsureCanceled {

        @Test
        @DisplayName("One that was stopped in time can be put back")
        void stoppedMail_passes() {
            // Act and Assert: nothing is thrown.
            assertThatCode(() -> bench.validator.ensureCanceled(true, "s1")).doesNotThrowAnyException();
        }

        @Test
        @DisplayName("One that has left cannot")
        void leftMail_isRefused() {
            // Act and Assert: too late.
            assertThatThrownBy(() -> bench.validator.ensureCanceled(false, "s1"))
                    .isInstanceOf(NotFoundException.class)
                    .hasMessage(ExceptionDomainMailError.NOT_CHANGE_FOUND.getMessage());
        }
    }

    @Nested
    @DisplayName("Putting back the mails of a change")
    class EnsureAllRestored {

        @Test
        @DisplayName("All of them back is an undone change")
        void allMails_pass() {
            // Act and Assert: nothing is thrown.
            assertThatCode(() -> bench.validator.ensureAllRestored(true, "s1")).doesNotThrowAnyException();
        }

        @Test
        @DisplayName("One left behind is too late when nothing was sent")
        void mailLeftBehind_isTooLate() {
            // Act and Assert: the answer for a change that can no longer be undone.
            assertThatThrownBy(() -> bench.validator.ensureAllRestored(false, null))
                    .isInstanceOf(NotFoundException.class)
                    .hasMessage(ExceptionDomainMailError.NOT_CHANGE_FOUND.getMessage());
        }

        @Test
        @DisplayName("One left behind after its sending was canceled was not sent")
        void mailLeftBehindAfterCancel_wasNotSent() {
            // Act and Assert: not the answer for a mail that went out.
            assertThatThrownBy(() -> bench.validator.ensureAllRestored(false, "s1"))
                    .isInstanceOf(ConflictException.class)
                    .hasMessage(ExceptionDomainMailError.STA_MAIL_NOT_RESTORED.getMessage());
        }
    }

    @Nested
    @DisplayName("Moving a mail")
    class EnsureMoveTarget {

        @ParameterizedTest
        @EnumSource(value = MailboxFolder.class, names = {"DRAFTS", "SENT", "TRASH"})
        @DisplayName("Not to Drafts or Sent, where it would look like one the user wrote, nor to the bin")
        void folderWithAMeaning_isRefused(MailboxFolder folder) {
            // Act and Assert: it stays where it is.
            assertThatThrownBy(() -> bench.validator.ensureMoveTarget(folder))
                    .isInstanceOf(ValidationException.class);
        }

        @ParameterizedTest
        @EnumSource(value = MailboxFolder.class, names = {"DRAFTS", "SENT", "TRASH"}, mode = EnumSource.Mode.EXCLUDE)
        @DisplayName("To every other folder")
        void otherFolder_passes(MailboxFolder folder) {
            // Act and Assert: nothing is thrown.
            assertThatCode(() -> bench.validator.ensureMoveTarget(folder)).doesNotThrowAnyException();
        }
    }

    @Nested
    @DisplayName("The period of a calendar")
    class EnsurePeriod {

        private static final Instant START = Instant.parse("2026-12-28T00:00:00Z");

        @ParameterizedTest(name = "{0}")
        @ValueSource(strings = {"PT1S", "P7D", "P8D"})
        @DisplayName("One of up to eight days passes")
        void shortPeriod_passes(Duration length) {
            // Act and Assert: the longest one included.
            assertThatCode(() -> bench.validator.ensurePeriod(START, START.plus(length))).doesNotThrowAnyException();
        }

        @ParameterizedTest(name = "{0}")
        @ValueSource(strings = {"PT0S", "-PT1S", "P8DT1S"})
        @DisplayName("One that does not end after its start, or is longer, is refused")
        void otherPeriod_isRefused(Duration length) {
            // Act and Assert: with its own code.
            assertThatThrownBy(() -> bench.validator.ensurePeriod(START, START.plus(length)))
                    .isInstanceOf(ValidationException.class)
                    .hasMessage(ExceptionDomainMailError.VAL_PERIOD_INVALID.getMessage());
        }
    }

    @Nested
    @DisplayName("A mail that was changed")
    class EnsureChanged {

        private final MailLocation location = new MailLocation(MailboxKey.OWN, "acc", "m1");

        @Test
        @DisplayName("One the server changed is fine")
        void changedMail_passes() {
            // Act and Assert: nothing is thrown.
            assertThatCode(() -> bench.validator.ensureChanged(true, location)).doesNotThrowAnyException();
        }

        @Test
        @DisplayName("One that is gone is not found")
        void goneMail_isRefused() {
            // Act and Assert: it was destroyed in between.
            assertThatThrownBy(() -> bench.validator.ensureChanged(false, location))
                    .isInstanceOf(NotFoundException.class)
                    .hasMessage(ExceptionDomainMailError.NOT_MAIL_FOUND.getMessage());
        }
    }

    @Nested
    @DisplayName("The folder a mail goes to")
    class EnsureFolder {

        @Test
        @DisplayName("One the server has is fine")
        void folder_passes() {
            // Arrange: an archive.
            StalwartMailbox archive = new StalwartMailbox("f1", "archive", 0, 0);

            // Act and Assert: it is handed on.
            assertThat(bench.validator.ensureFolder(Optional.of(archive), "archive")).isEqualTo(archive);
        }

        @Test
        @DisplayName("Without one the mail has no place to go")
        void missingFolder_isRefused() {
            // Act and Assert: the caller may try again later.
            assertThatThrownBy(() -> bench.validator.ensureFolder(Optional.empty(), "archive"))
                    .isInstanceOf(BadGatewayException.class);
        }
    }

    @Nested
    @DisplayName("A mail that was put back")
    class EnsureRestored {

        private final MailRestore restore = new MailRestore("own.m1", List.of("f-inbox"), "f-trash", Map.of());

        @Test
        @DisplayName("One the server took back is fine")
        void restoredMail_passes() {
            // Act and Assert: nothing is thrown.
            assertThatCode(() -> bench.validator.ensureRestored(true, restore)).doesNotThrowAnyException();
        }

        @Test
        @DisplayName("One whose folder is gone cannot be put back")
        void refusedMail_isTooLate() {
            // Act and Assert: too late.
            assertThatThrownBy(() -> bench.validator.ensureRestored(false, restore))
                    .isInstanceOf(NotFoundException.class)
                    .hasMessage(ExceptionDomainMailError.NOT_CHANGE_FOUND.getMessage());
        }
    }

    @Nested
    @DisplayName("A mail that is to be put back")
    class EnsureStillThere {

        private Optional<StalwartEmail> mailIn(String folderId) {
            return Optional.of(JsonMapper.builder().build().readValue(
                    "{\"id\":\"m1\",\"mailboxIds\":{\"" + folderId + "\":true}}", StalwartEmail.class));
        }

        @ParameterizedTest(name = "moved to {0}, now in {1}")
        @CsvSource(value = {"f-trash,f-trash", "f-trash,f-inbox", "null,f-other"}, nullValues = "null")
        @DisplayName("One where the change left it, one that is back already, and one that was not moved")
        void mailInPlace_passes(String movedTo, String folderId) {
            // Arrange: it was in the inbox.
            MailRestore restore = new MailRestore("own.m1", List.of("f-inbox"), movedTo, Map.of());

            // Act and Assert: nothing is thrown.
            assertThatCode(() -> bench.validator.ensureStillThere(mailIn(folderId), restore))
                    .doesNotThrowAnyException();
        }

        @Test
        @DisplayName("One that was moved on since stays there")
        void movedMail_isTooLate() {
            // Arrange: it went to the trash, and from there to another folder.
            MailRestore restore = new MailRestore("own.m1", List.of("f-inbox"), "f-trash", Map.of());

            // Act and Assert: too late.
            assertThatThrownBy(() -> bench.validator.ensureStillThere(mailIn("f-other"), restore))
                    .isInstanceOf(NotFoundException.class);
        }

        @Test
        @DisplayName("One that is gone cannot be put back")
        void goneMail_isTooLate() {
            // Arrange: only its keywords changed.
            MailRestore restore = new MailRestore("own.m1", List.of("f-inbox"), null, Map.of());

            // Act and Assert: too late.
            assertThatThrownBy(() -> bench.validator.ensureStillThere(Optional.empty(), restore))
                    .isInstanceOf(NotFoundException.class);
        }
    }

    @Nested
    @DisplayName("Two requests with the same id")
    class EnsureOnlyRequest {

        @Test
        @DisplayName("The only one goes on")
        void allowedRequest_passes() {
            // Act and Assert: nothing is thrown.
            assertThatCode(() -> bench.validator.ensureOnlyRequest(true, "send-1@example.test"))
                    .doesNotThrowAnyException();
        }

        @Test
        @DisplayName("The second one at the same moment is told to ask again")
        void otherRequest_isUnclear() {
            // Act and Assert: the mail could be sent twice.
            assertThatThrownBy(() -> bench.validator.ensureOnlyRequest(false, "send-1@example.test"))
                    .isInstanceOf(BadGatewayException.class)
                    .hasMessage(ExceptionDomainMailError.UPS_SENDING_UNCLEAR.getMessage());
        }
    }

    @Nested
    @DisplayName("A request after one without an answer")
    class EnsureSettled {

        @Test
        @DisplayName("When the earlier one is settled it goes on")
        void allowedRequest_passes() {
            // Act and Assert: nothing is thrown.
            assertThatCode(() -> bench.validator.ensureSettled(true, "send-1@example.test"))
                    .doesNotThrowAnyException();
        }

        @Test
        @DisplayName("While the earlier one is open it is told to ask again")
        void otherRequest_isUnclear() {
            // Act and Assert: the mail could be sent twice.
            assertThatThrownBy(() -> bench.validator.ensureSettled(false, "send-1@example.test"))
                    .isInstanceOf(BadGatewayException.class)
                    .hasMessage(ExceptionDomainMailError.UPS_SENDING_UNCLEAR.getMessage());
        }
    }

    @Nested
    @DisplayName("Whose account it is")
    class EnsureAccountOwner {

        private final UUID userId = UUID.randomUUID();

        private Optional<MailAccount> openedFor(UUID owner) {
            return Optional.of(MailAccount.builder().userId(owner).accountId("a1").build());
        }

        @Test
        @DisplayName("The user's own account is theirs")
        void ownAccount_passes() {
            // Act and Assert: opened for them.
            assertThatCode(() -> bench.validator.ensureAccountOwner(openedFor(userId), userId))
                    .doesNotThrowAnyException();
        }

        @Test
        @DisplayName("An account Oba gave to nobody can become theirs")
        void unknownAccount_passes() {
            // Act and Assert: made by a sign-in.
            assertThatCode(() -> bench.validator.ensureAccountOwner(Optional.empty(), userId))
                    .doesNotThrowAnyException();
        }

        @Test
        @DisplayName("The account of another user is refused, and no retry repairs it")
        void accountOfAnotherUser_isRefused() {
            // Act and Assert: with the mail of its first owner in it.
            assertThatThrownBy(() -> bench.validator.ensureAccountOwner(openedFor(UUID.randomUUID()), userId))
                    .isInstanceOfSatisfying(InternalProcessException.class, exception ->
                            assertThat(exception.getCode()).isEqualTo("MAIL_INT_001"));
        }
    }

    @Nested
    @DisplayName("Whether an organization has mailboxes")
    class EnsureMailDomain {

        @Test
        @DisplayName("One with a mail domain has them")
        void domain_passes() {
            // Act and Assert: set up.
            assertThatCode(() -> bench.validator.ensureMailDomain(
                    Optional.of(new MailAccountDomain("example.test", "example.test"))))
                    .doesNotThrowAnyException();
        }

        @Test
        @DisplayName("One without is refused")
        void noDomain_isRefused() {
            // Act and Assert: not set up.
            assertThatThrownBy(() -> bench.validator.ensureMailDomain(Optional.empty()))
                    .isInstanceOf(ValidationException.class);
        }
    }

    @Nested
    @DisplayName("Whether Oba can manage accounts")
    class EnsureManaged {

        @Test
        @DisplayName("With the key it can")
        void key_passes() {
            // Act and Assert: set.
            assertThatCode(() -> bench.validator.ensureManaged(true)).doesNotThrowAnyException();
        }

        @Test
        @DisplayName("Without the key it is refused at once")
        void noKey_isRefused() {
            // Act and Assert: not set.
            assertThatThrownBy(() -> bench.validator.ensureManaged(false))
                    .isInstanceOf(ServiceUnavailableException.class);
        }
    }

    @Nested
    @DisplayName("The outbox events for the mail server")
    class EnsureMailAccountSync {

        @ParameterizedTest
        @EnumSource(OutboxEventType.class)
        @DisplayName("Only the one for mail accounts passes")
        void event_isForMailAccounts(OutboxEventType type) {
            // Arrange: an event of this type.
            OutboxEvent event = OutboxEvent.builder().outboxEventType(type).build();

            // Act: ask about it.
            ThrowableAssert.ThrowingCallable check = () -> bench.validator.ensureMailAccountSync(event);

            // Assert: any other is refused for good.
            if (type == OutboxEventType.MAIL_ACCOUNT_SYNC) {
                assertThatCode(check).doesNotThrowAnyException();
            } else {
                assertThatThrownBy(check).isInstanceOf(InternalProcessException.class);
            }
        }
    }
}
