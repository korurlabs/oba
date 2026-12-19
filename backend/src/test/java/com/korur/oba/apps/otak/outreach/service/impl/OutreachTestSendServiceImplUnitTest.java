package com.korur.oba.apps.otak.outreach.service.impl;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

// 2. Third-party
import com.microsoft.graph.models.odataerrors.ODataError;

// 3. Java SDK
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.otak.exception.ExceptionDomainOtakError;
import com.korur.oba.apps.otak.mail.service.MailQueryService;
import com.korur.oba.apps.otak.mail.service.MailService;
import com.korur.oba.apps.otak.mailsender.dto.response.MailSenderListResponse;
import com.korur.oba.apps.otak.mailsender.entity.MailSender;
import com.korur.oba.apps.otak.mailsender.enums.EmailType;
import com.korur.oba.apps.otak.mailsender.service.MailSenderQueryService;
import com.korur.oba.apps.otak.mailsender.validator.MailSenderValidator;
import com.korur.oba.apps.otak.outreach.dto.internal.ComposedOutreachMailInternal;
import com.korur.oba.apps.otak.outreach.dto.request.OutreachTestSendConversionRequest;
import com.korur.oba.apps.otak.outreach.dto.request.OutreachTestSendRequest;
import com.korur.oba.apps.otak.outreach.dto.response.OutreachTestSendResponse;
import com.korur.oba.apps.otak.outreach.entity.Outreach;
import com.korur.oba.apps.otak.outreach.entity.OutreachTestSend;
import com.korur.oba.apps.otak.outreach.enums.OutreachStatus;
import com.korur.oba.apps.otak.outreach.enums.OutreachType;
import com.korur.oba.apps.otak.outreach.helper.OutreachMailComposer;
import com.korur.oba.apps.otak.outreach.mapper.OutreachTestSendMapper;
import com.korur.oba.apps.otak.outreach.repository.OutreachRepository;
import com.korur.oba.apps.otak.outreach.repository.OutreachTestSendRepository;
import com.korur.oba.apps.otak.outreach.validator.OutreachValidator;
import com.korur.oba.connect.notification.client.MsGraphClient;
import com.korur.oba.connect.notification.dto.Mail;
import com.korur.oba.connect.notification.exception.ExceptionDomainNotificationError;
import com.korur.oba.dojo.exception.enums.ExceptionValidationError;
import com.korur.oba.dojo.exception.internal.business.ConflictException;
import com.korur.oba.dojo.exception.internal.business.NotFoundException;
import com.korur.oba.dojo.exception.internal.business.ValidationException;
import com.korur.oba.dojo.exception.internal.infrastructure.BadGatewayException;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.organization.service.OrganizationMemberQueryService;
import com.korur.oba.shrine.storage.dto.response.attachment.AttachmentResponse;
import com.korur.oba.shrine.storage.enums.common.StorageEntityType;
import com.korur.oba.shrine.storage.service.attachment.AttachmentQueryService;

@ExtendWith(MockitoExtension.class)
class OutreachTestSendServiceImplUnitTest {

    private static final Instant NOW = Instant.parse("2026-12-19T10:15:00Z");
    private static final String RECIPIENT = "merthan@korur.example";
    private static final String SENDER_ADDRESS = "sales@korur.example";

    private final UUID organizationId = UUID.randomUUID();
    private final UUID outreachId = UUID.randomUUID();
    private final UUID mailSenderId = UUID.randomUUID();

    @Mock
    private OutreachRepository outreachRepository;

    @Mock
    private OutreachTestSendRepository outreachTestSendRepository;

    @Mock
    private OrganizationMemberQueryService organizationMemberQueryService;

    @Mock
    private MailSenderQueryService mailSenderQueryService;

    @Mock
    private MailSenderValidator mailSenderValidator;

    @Mock
    private OutreachMailComposer outreachMailComposer;

    @Mock
    private MsGraphClient msGraphClient;

    @Mock
    private PlatformTransactionManager transactionManager;

    @Mock
    private MailQueryService mailQueryService;

    @Mock
    private MailService mailService;

    @Mock
    private AttachmentQueryService attachmentQueryService;

    private OutreachTestSendMapper outreachTestSendMapper;
    private OutreachTestSendServiceImpl service;
    private User user;
    private MailSender mailSender;
    private OutreachTestSendRequest request;

    @BeforeEach
    void setUp() {
        // The real validator and mapper run over the mocked collaborators, so the tenant, status,
        // channel and recipient checks are the real ones; the transaction template is real over a
        // mocked manager, so the save runs its callback. The mapper is a spy, so its calls can be
        // placed inside or outside that transaction.
        LoggingService loggingService = new LoggingService();
        Clock clock = Clock.fixed(NOW, ZoneOffset.UTC);
        OutreachValidator outreachValidator = new OutreachValidator(outreachRepository,
                organizationMemberQueryService, mailSenderQueryService, clock, loggingService);
        outreachTestSendMapper = spy(new OutreachTestSendMapper(loggingService));
        service = new OutreachTestSendServiceImpl(outreachTestSendRepository, outreachTestSendMapper,
                outreachValidator, mailSenderValidator, outreachMailComposer, msGraphClient, outreachRepository,
                mailQueryService, mailService, mailSenderQueryService, attachmentQueryService,
                new TransactionTemplate(transactionManager), clock, loggingService);
        user = User.builder().build();
        user.setId(UUID.randomUUID());
        mailSender = MailSender.builder().mailAddress(SENDER_ADDRESS).type(EmailType.PERSONAL).build();
        mailSender.setId(mailSenderId);
        request = new OutreachTestSendRequest(mailSenderId, " " + RECIPIENT + " ");
    }

    private Outreach outreachStored(OutreachStatus status, OutreachType type) {
        Outreach outreach = Outreach.builder().id(outreachId).title("Title").type(type).status(status)
                .organizationId(organizationId).mailId(UUID.randomUUID()).build();
        when(outreachRepository.findByIdAndOrganizationId(outreachId, organizationId))
                .thenReturn(Optional.of(outreach));
        return outreach;
    }

    /** The sender exists and the recipient is the sender's own address, so it counts as internal. */
    private void senderAndRecipientOfTheOrganization() {
        when(mailSenderValidator.ensureMailSenderExists(organizationId, mailSenderId)).thenReturn(mailSender);
        when(mailSenderQueryService.list(organizationId)).thenReturn(List.of(new MailSenderListResponse(mailSenderId,
                RECIPIENT, EmailType.PERSONAL, UUID.randomUUID(), NOW)));
    }

    private ComposedOutreachMailInternal composed(Outreach outreach) {
        Mail message = new Mail(SENDER_ADDRESS, List.of(RECIPIENT), "Versie 3", "<p>Beste Jan,</p>", List.of());
        ComposedOutreachMailInternal composed = new ComposedOutreachMailInternal(message, List.of("Offerte.pdf"),
                "Beste Jan,");
        when(outreachMailComposer.senderId(organizationId, mailSender)).thenReturn(SENDER_ADDRESS);
        when(outreachMailComposer.compose(outreach, SENDER_ADDRESS, RECIPIENT)).thenReturn(composed);
        return composed;
    }

    private void saveReturnsTheRecordWithAnId() {
        when(outreachTestSendRepository.save(any(OutreachTestSend.class))).thenAnswer((invocation) -> {
            OutreachTestSend saved = invocation.getArgument(0);
            saved.setId(UUID.randomUUID());
            return saved;
        });
    }

    @Nested
    @DisplayName("Sending a test of an outreach")
    class Send {

        @Test
        @DisplayName("A draft MAIL outreach goes out to the trimmed internal address and its snapshot is stored")
        void draftMailOutreach_sendsAndStoresTheSnapshot() {
            // Arrange
            Outreach outreach = outreachStored(OutreachStatus.DRAFT, OutreachType.MAIL);
            senderAndRecipientOfTheOrganization();
            ComposedOutreachMailInternal composed = composed(outreach);
            saveReturnsTheRecordWithAnId();

            // Act
            OutreachTestSendResponse response = service.send(organizationId, user, outreachId, request);

            // Assert
            verify(msGraphClient).sendEmail(composed.message());
            ArgumentCaptor<OutreachTestSend> saved = ArgumentCaptor.forClass(OutreachTestSend.class);
            verify(outreachTestSendRepository).save(saved.capture());
            assertThat(saved.getValue().getSentTo()).isEqualTo(RECIPIENT);
            assertThat(saved.getValue().getSentAt()).isEqualTo(NOW);
            assertThat(saved.getValue().getMailSenderAddress()).isEqualTo(SENDER_ADDRESS);
            assertThat(saved.getValue().getSubject()).isEqualTo("Versie 3");
            assertThat(saved.getValue().getBody()).isEqualTo("Beste Jan,");
            assertThat(saved.getValue().getAttachmentNames()).containsExactly("Offerte.pdf");
            assertThat(response.id()).isEqualTo(saved.getValue().getId());
            assertThat(response.outreachId()).isEqualTo(outreachId);
        }

        @Test
        @DisplayName("The record is built and mapped only inside the transaction that saves it, after the mail went out")
        void draftMailOutreach_mapsOnlyInsideTheRecordTransaction() {
            // Arrange
            Outreach outreach = outreachStored(OutreachStatus.DRAFT, OutreachType.MAIL);
            senderAndRecipientOfTheOrganization();
            ComposedOutreachMailInternal composed = composed(outreach);
            saveReturnsTheRecordWithAnId();

            // Act
            service.send(organizationId, user, outreachId, request);

            // Assert
            InOrder inTransaction = inOrder(msGraphClient, transactionManager, outreachTestSendMapper,
                    outreachTestSendRepository);
            inTransaction.verify(msGraphClient).sendEmail(composed.message());
            inTransaction.verify(transactionManager).getTransaction(any(TransactionDefinition.class));
            inTransaction.verify(outreachTestSendMapper).toEntity(outreachId, mailSender, RECIPIENT, NOW, composed);
            inTransaction.verify(outreachTestSendRepository).save(any(OutreachTestSend.class));
            inTransaction.verify(outreachTestSendMapper).toResponse(any(OutreachTestSend.class));
            inTransaction.verify(transactionManager).commit(any());
        }

        @Test
        @DisplayName("A spelling that only matches after Unicode case folding is sent to and stored as the internal"
                + " address the organization has, never as the caller typed it")
        void kelvinSignSpelling_sendsToTheStoredAddress() {
            // Arrange
            Outreach outreach = outreachStored(OutreachStatus.DRAFT, OutreachType.MAIL);
            senderAndRecipientOfTheOrganization();
            ComposedOutreachMailInternal composed = composed(outreach);
            saveReturnsTheRecordWithAnId();
            OutreachTestSendRequest kelvinSpelling = new OutreachTestSendRequest(mailSenderId,
                    "merthan@\u212Aorur.example");

            // Act
            OutreachTestSendResponse response = service.send(organizationId, user, outreachId, kelvinSpelling);

            // Assert
            verify(outreachMailComposer).compose(outreach, SENDER_ADDRESS, RECIPIENT);
            verify(msGraphClient).sendEmail(composed.message());
            assertThat(response.sentTo()).isEqualTo(RECIPIENT);
        }

        @Test
        @DisplayName("A test never claims or changes the outreach: only the outreach is read")
        void failedMailOutreach_leavesTheOutreachUntouched() {
            // Arrange
            Outreach outreach = outreachStored(OutreachStatus.FAILED, OutreachType.MAIL);
            senderAndRecipientOfTheOrganization();
            composed(outreach);
            saveReturnsTheRecordWithAnId();

            // Act
            service.send(organizationId, user, outreachId, request);

            // Assert
            verify(outreachRepository).findByIdAndOrganizationId(outreachId, organizationId);
            verifyNoMoreInteractions(outreachRepository);
            assertThat(outreach.getStatus()).isEqualTo(OutreachStatus.FAILED);
        }

        @Test
        @DisplayName("A SENT outreach is refused before anything is sent")
        void sentOutreach_throwsConflictBeforeGraph() {
            // Arrange
            outreachStored(OutreachStatus.SENT, OutreachType.MAIL);

            // Act and Assert
            assertThatThrownBy(() -> service.send(organizationId, user, outreachId, request))
                    .isInstanceOfSatisfying(ConflictException.class, (ConflictException exception) ->
                            assertThat(exception.getErrorCode())
                                    .isEqualTo(ExceptionDomainOtakError.STA_OUTREACH_NOT_EDITABLE.getCode()));
            verifyNoInteractions(msGraphClient, outreachTestSendRepository);
        }

        @Test
        @DisplayName("A CALL outreach has no mail and is refused before anything is sent")
        void callOutreach_throwsValidationBeforeGraph() {
            // Arrange
            outreachStored(OutreachStatus.DRAFT, OutreachType.CALL);

            // Act and Assert
            assertThatThrownBy(() -> service.send(organizationId, user, outreachId, request))
                    .isInstanceOfSatisfying(ValidationException.class, (ValidationException exception) ->
                            assertThat(exception.getErrorCode())
                                    .isEqualTo(ExceptionDomainOtakError.VAL_ACTION_NOT_FOR_TYPE.getCode()));
            verifyNoInteractions(msGraphClient, outreachTestSendRepository);
        }

        @Test
        @DisplayName("An unknown mail sender is refused before anything is sent")
        void unknownSender_throwsNotFoundBeforeGraph() {
            // Arrange
            outreachStored(OutreachStatus.DRAFT, OutreachType.MAIL);
            NotFoundException notFound = new NotFoundException(ExceptionDomainOtakError.NOT_MAIL_SENDER_FOUND);
            when(mailSenderValidator.ensureMailSenderExists(organizationId, mailSenderId)).thenThrow(notFound);

            // Act and Assert
            assertThatThrownBy(() -> service.send(organizationId, user, outreachId, request)).isSameAs(notFound);
            verifyNoInteractions(msGraphClient, outreachTestSendRepository);
        }

        @Test
        @DisplayName("An address outside the organization is refused before anything is sent")
        void outsider_throwsValidationBeforeGraph() {
            // Arrange
            outreachStored(OutreachStatus.DRAFT, OutreachType.MAIL);
            senderAndRecipientOfTheOrganization();
            OutreachTestSendRequest outsider = new OutreachTestSendRequest(mailSenderId, "jan@fabrikam.example");

            // Act and Assert
            assertThatThrownBy(() -> service.send(organizationId, user, outreachId, outsider))
                    .isInstanceOfSatisfying(ValidationException.class, (ValidationException exception) ->
                            assertThat(exception.getErrorCode()).isEqualTo(
                                    ExceptionDomainOtakError.VAL_TEST_RECIPIENT_NOT_INTERNAL.getCode()));
            verifyNoInteractions(msGraphClient, outreachTestSendRepository, outreachMailComposer);
        }

        @Test
        @DisplayName("A Graph failure stores nothing and answers the stable upstream code")
        void graphFails_storesNothingAndAnswersBadGateway() {
            // Arrange
            Outreach outreach = outreachStored(OutreachStatus.DRAFT, OutreachType.MAIL);
            senderAndRecipientOfTheOrganization();
            composed(outreach);
            doThrow(new IllegalStateException("graph down")).when(msGraphClient).sendEmail(any(Mail.class));

            // Act and Assert
            assertThatThrownBy(() -> service.send(organizationId, user, outreachId, request))
                    .isInstanceOfSatisfying(BadGatewayException.class, (BadGatewayException exception) ->
                            assertThat(exception.getErrorCode())
                                    .isEqualTo(ExceptionDomainNotificationError.UPS_MS_GRAPH_COMMUNICATION.getCode()));
            verifyNoInteractions(outreachTestSendRepository);
        }

        @Test
        @DisplayName("Graph refusing the mailbox with 403 answers the missing send permission")
        void graphRefusesWith403_answersMailSendForbidden() {
            // Arrange
            Outreach outreach = outreachStored(OutreachStatus.DRAFT, OutreachType.MAIL);
            senderAndRecipientOfTheOrganization();
            composed(outreach);
            ODataError forbidden = mock(ODataError.class);
            when(forbidden.getResponseStatusCode()).thenReturn(403);
            doThrow(forbidden).when(msGraphClient).sendEmail(any(Mail.class));

            // Act and Assert
            assertThatThrownBy(() -> service.send(organizationId, user, outreachId, request))
                    .isInstanceOfSatisfying(BadGatewayException.class, (BadGatewayException exception) ->
                            assertThat(exception.getErrorCode()).isEqualTo(
                                    ExceptionDomainNotificationError.UPS_MS_GRAPH_MAIL_SEND_FORBIDDEN.getCode()));
            verifyNoInteractions(outreachTestSendRepository);
        }

        @Test
        @DisplayName("A record that cannot be stored after the mail went out reaches the caller as the failure")
        void saveFails_rethrowsTheFailure() {
            // Arrange
            Outreach outreach = outreachStored(OutreachStatus.DRAFT, OutreachType.MAIL);
            senderAndRecipientOfTheOrganization();
            composed(outreach);
            IllegalStateException databaseDown = new IllegalStateException("database down");
            when(outreachTestSendRepository.save(any(OutreachTestSend.class))).thenThrow(databaseDown);

            // Act and Assert
            assertThatThrownBy(() -> service.send(organizationId, user, outreachId, request)).isSameAs(databaseDown);
            verify(msGraphClient).sendEmail(any(Mail.class));
        }
    }

    @Nested
    @DisplayName("Converting a sent rehearsal outreach into a test send of another outreach")
    class Convert {

        private static final Instant SENT_AT = Instant.parse("2026-12-01T08:30:00Z");

        private final UUID targetOutreachId = UUID.randomUUID();
        private final UUID mailId = UUID.randomUUID();
        private final OutreachTestSendConversionRequest conversion =
                new OutreachTestSendConversionRequest(targetOutreachId);

        /** The rehearsal, read with the row lock, sent by the mail sender to the given address. */
        private Outreach sourceLocked(OutreachStatus status, OutreachType type, String sentTo) {
            Outreach source = Outreach.builder().id(outreachId).title("Test v3").type(type).status(status)
                    .organizationId(organizationId).mailId(mailId).mailSenderId(mailSenderId).sentTo(sentTo)
                    .sentAt(SENT_AT).build();
            when(outreachRepository.findByIdAndOrganizationIdForUpdate(outreachId, organizationId))
                    .thenReturn(Optional.of(source));
            return source;
        }

        private Outreach targetStored(OutreachType type) {
            Outreach target = Outreach.builder().id(targetOutreachId).title("Offerte").type(type)
                    .status(OutreachStatus.SENT).organizationId(organizationId).build();
            when(outreachRepository.findByIdAndOrganizationId(targetOutreachId, organizationId))
                    .thenReturn(Optional.of(target));
            return target;
        }

        /** The organization's senders: the rehearsal's sender and one whose address is the recipient. */
        private void sendersOfTheOrganization(UUID rehearsalSenderId) {
            when(mailSenderQueryService.list(organizationId)).thenReturn(List.of(
                    new MailSenderListResponse(rehearsalSenderId, SENDER_ADDRESS, EmailType.PERSONAL,
                            UUID.randomUUID(), NOW),
                    new MailSenderListResponse(UUID.randomUUID(), RECIPIENT, EmailType.PERSONAL,
                            UUID.randomUUID(), NOW)));
        }

        private void mailWithOneAttachment() {
            com.korur.oba.apps.otak.mail.entity.Mail mail = com.korur.oba.apps.otak.mail.entity.Mail.builder()
                    .subject("Versie 3").body("Beste Jan,").organizationId(organizationId).build();
            mail.setId(mailId);
            when(mailQueryService.getEntity(organizationId, mailId)).thenReturn(mail);
            AttachmentResponse attachment = new AttachmentResponse(UUID.randomUUID(), "url", "Offerte.pdf",
                    "application/pdf", 10L, StorageEntityType.MAIL, mailId, NOW, null, null, null);
            when(attachmentQueryService.listAttachmentsByEntity(user, organizationId, StorageEntityType.MAIL,
                    mailId)).thenReturn(List.of(attachment));
        }

        @Test
        @DisplayName("A sent rehearsal becomes a test send of the target with its snapshot, then goes with its mail")
        void sentRehearsal_storesTheSnapshotOnTheTargetAndDeletesTheRehearsal() {
            // Arrange
            Outreach source = sourceLocked(OutreachStatus.SENT, OutreachType.MAIL, RECIPIENT);
            targetStored(OutreachType.MAIL);
            sendersOfTheOrganization(mailSenderId);
            mailWithOneAttachment();
            saveReturnsTheRecordWithAnId();

            // Act
            OutreachTestSendResponse response = service.convert(organizationId, user, outreachId, conversion);

            // Assert
            ArgumentCaptor<OutreachTestSend> saved = ArgumentCaptor.forClass(OutreachTestSend.class);
            InOrder order = inOrder(outreachTestSendRepository, outreachRepository, mailService);
            order.verify(outreachTestSendRepository).save(saved.capture());
            order.verify(outreachRepository).delete(source);
            order.verify(outreachRepository).flush();
            order.verify(mailService).delete(organizationId, mailId);
            assertThat(saved.getValue().getOutreachId()).isEqualTo(targetOutreachId);
            assertThat(saved.getValue().getSentTo()).isEqualTo(RECIPIENT);
            assertThat(saved.getValue().getSentAt()).isEqualTo(SENT_AT);
            assertThat(saved.getValue().getMailSenderId()).isEqualTo(mailSenderId);
            assertThat(saved.getValue().getMailSenderAddress()).isEqualTo(SENDER_ADDRESS);
            assertThat(saved.getValue().getSubject()).isEqualTo("Versie 3");
            assertThat(saved.getValue().getBody()).isEqualTo("Beste Jan,");
            assertThat(saved.getValue().getAttachmentNames()).containsExactly("Offerte.pdf");
            assertThat(response.id()).isEqualTo(saved.getValue().getId());
            assertThat(response.outreachId()).isEqualTo(targetOutreachId);
            verifyNoInteractions(msGraphClient);
        }

        @Test
        @DisplayName("A sender deleted since the rehearsal leaves the test send without a sender address")
        void senderGone_storesNoSenderAddress() {
            // Arrange
            sourceLocked(OutreachStatus.SENT, OutreachType.MAIL, RECIPIENT);
            targetStored(OutreachType.MAIL);
            sendersOfTheOrganization(UUID.randomUUID());
            mailWithOneAttachment();
            saveReturnsTheRecordWithAnId();

            // Act
            OutreachTestSendResponse response = service.convert(organizationId, user, outreachId, conversion);

            // Assert
            assertThat(response.mailSenderAddress()).isNull();
        }

        @Test
        @DisplayName("An outreach cannot become a test send of itself, refused before anything is read")
        void targetIsTheSource_throwsValidation() {
            // Arrange
            OutreachTestSendConversionRequest itself = new OutreachTestSendConversionRequest(outreachId);

            // Act and Assert
            assertThatThrownBy(() -> service.convert(organizationId, user, outreachId, itself))
                    .isInstanceOfSatisfying(ValidationException.class, (ValidationException exception) ->
                            assertThat(exception.getErrorCode())
                                    .isEqualTo(ExceptionValidationError.VALIDATION.getCode()));
            verifyNoInteractions(outreachRepository, outreachTestSendRepository, mailService);
        }

        @Test
        @DisplayName("An unknown rehearsal answers not found")
        void unknownSource_throwsNotFound() {
            // Arrange
            when(outreachRepository.findByIdAndOrganizationIdForUpdate(outreachId, organizationId))
                    .thenReturn(Optional.empty());
            when(outreachRepository.findByIdAndOrganizationId(outreachId, organizationId))
                    .thenReturn(Optional.empty());

            // Act and Assert
            assertThatThrownBy(() -> service.convert(organizationId, user, outreachId, conversion))
                    .isInstanceOfSatisfying(NotFoundException.class, (NotFoundException exception) ->
                            assertThat(exception.getErrorCode())
                                    .isEqualTo(ExceptionDomainOtakError.NOT_OUTREACH_FOUND.getCode()));
            verifyNoInteractions(outreachTestSendRepository, mailService);
        }

        @Test
        @DisplayName("A rehearsal that was never sent is refused and kept")
        void draftSource_throwsConflict() {
            // Arrange
            sourceLocked(OutreachStatus.DRAFT, OutreachType.MAIL, null);

            // Act and Assert
            assertThatThrownBy(() -> service.convert(organizationId, user, outreachId, conversion))
                    .isInstanceOfSatisfying(ConflictException.class, (ConflictException exception) ->
                            assertThat(exception.getErrorCode())
                                    .isEqualTo(ExceptionDomainOtakError.STA_OUTREACH_NOT_EDITABLE.getCode()));
            verifyNoInteractions(outreachTestSendRepository, mailService);
        }

        @Test
        @DisplayName("A rehearsal sent to an address outside the organization is refused and kept")
        void outsiderSentTo_throwsValidation() {
            // Arrange
            sourceLocked(OutreachStatus.SENT, OutreachType.MAIL, "jan@fabrikam.example");
            sendersOfTheOrganization(mailSenderId);

            // Act and Assert
            assertThatThrownBy(() -> service.convert(organizationId, user, outreachId, conversion))
                    .isInstanceOfSatisfying(ValidationException.class, (ValidationException exception) ->
                            assertThat(exception.getErrorCode()).isEqualTo(
                                    ExceptionDomainOtakError.VAL_TEST_RECIPIENT_NOT_INTERNAL.getCode()));
            verifyNoInteractions(outreachTestSendRepository, mailService);
        }

        @Test
        @DisplayName("A target that is no MAIL outreach is refused and the rehearsal kept")
        void callTarget_throwsValidation() {
            // Arrange
            sourceLocked(OutreachStatus.SENT, OutreachType.MAIL, RECIPIENT);
            sendersOfTheOrganization(mailSenderId);
            targetStored(OutreachType.CALL);

            // Act and Assert
            assertThatThrownBy(() -> service.convert(organizationId, user, outreachId, conversion))
                    .isInstanceOfSatisfying(ValidationException.class, (ValidationException exception) ->
                            assertThat(exception.getErrorCode())
                                    .isEqualTo(ExceptionDomainOtakError.VAL_ACTION_NOT_FOR_TYPE.getCode()));
            verifyNoInteractions(outreachTestSendRepository, mailService);
        }

        @Test
        @DisplayName("A failing mail delete reaches the caller, so the transaction rolls the conversion back")
        void mailDeleteFails_rethrowsTheFailure() {
            // Arrange
            sourceLocked(OutreachStatus.SENT, OutreachType.MAIL, RECIPIENT);
            targetStored(OutreachType.MAIL);
            sendersOfTheOrganization(mailSenderId);
            mailWithOneAttachment();
            saveReturnsTheRecordWithAnId();
            IllegalStateException databaseDown = new IllegalStateException("database down");
            doThrow(databaseDown).when(mailService).delete(organizationId, mailId);

            // Act and Assert
            assertThatThrownBy(() -> service.convert(organizationId, user, outreachId, conversion))
                    .isSameAs(databaseDown);
        }
    }
}
