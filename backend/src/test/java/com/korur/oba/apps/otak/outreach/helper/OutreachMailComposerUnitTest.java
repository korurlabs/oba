package com.korur.oba.apps.otak.outreach.helper;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

// 2. Third-party

// 3. Java SDK
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.otak.exception.ExceptionDomainOtakError;
import com.korur.oba.apps.otak.mail.entity.Mail;
import com.korur.oba.apps.otak.mail.service.MailQueryService;
import com.korur.oba.apps.otak.mailsender.entity.MailSender;
import com.korur.oba.apps.otak.mailsender.enums.EmailType;
import com.korur.oba.apps.otak.mailsender.validator.MailSenderValidator;
import com.korur.oba.apps.otak.outreach.constant.OutreachConstant;
import com.korur.oba.apps.otak.outreach.dto.internal.ComposedOutreachMailInternal;
import com.korur.oba.apps.otak.outreach.entity.Outreach;
import com.korur.oba.apps.otak.outreach.enums.OutreachStatus;
import com.korur.oba.apps.otak.outreach.enums.OutreachType;
import com.korur.oba.apps.otak.outreach.repository.OutreachRepository;
import com.korur.oba.apps.otak.outreach.validator.OutreachValidator;
import com.korur.oba.connect.azure.exception.ExceptionDomainAzureError;
import com.korur.oba.connect.notification.dto.AttachmentEmail;
import com.korur.oba.connect.notification.dto.GraphMailbox;
import com.korur.oba.dojo.exception.internal.business.ValidationException;
import com.korur.oba.dojo.exception.internal.infrastructure.IntegrationErrorException;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.document.enums.common.DocumentLanguage;
import com.korur.oba.shrine.document.service.template.DocumentTemplateQueryService;
import com.korur.oba.shrine.storage.dto.response.attachment.AttachmentContent;
import com.korur.oba.shrine.storage.enums.common.StorageEntityType;
import com.korur.oba.shrine.storage.service.attachment.AttachmentQueryService;

@ExtendWith(MockitoExtension.class)
class OutreachMailComposerUnitTest {

    private static final String RECIPIENT = "merthan@korur.example";
    private static final String SENDER_ID = "sales@korur.example";
    private static final String SIGNATURE_WITH_PICTURE =
            "<table id=\"signature\"><tr><td><img src=\"data:image/png;base64,AQID\"></td></tr></table>";

    private final UUID organizationId = UUID.randomUUID();
    private final UUID outreachId = UUID.randomUUID();
    private final UUID mailId = UUID.randomUUID();

    @Mock
    private MailQueryService mailQueryService;

    @Mock
    private DocumentTemplateQueryService documentTemplateQueryService;

    @Mock
    private AttachmentQueryService attachmentQueryService;

    @Mock
    private MailSenderValidator mailSenderValidator;

    @Mock
    private OutreachRepository outreachRepository;

    @Mock
    private LoggingService loggingService;

    private OutreachMailComposer composer;
    private Outreach outreach;

    @BeforeEach
    void setUp() {
        // The real renderer and validator run over the mocked reads, so the message is checked as Graph gets it.
        composer = new OutreachMailComposer(mailQueryService, documentTemplateQueryService, new MailHtmlRenderer(),
                attachmentQueryService, mailSenderValidator, new OutreachValidator(outreachRepository, null, null, null, loggingService),
                loggingService);
        outreach = Outreach.builder().id(outreachId).title("Title").type(OutreachType.MAIL)
                .status(OutreachStatus.DRAFT).organizationId(organizationId).mailId(mailId).build();
    }

    private Mail mail() {
        return Mail.builder().id(mailId).subject("Hello").body("Line <1>\nLine 2").language(DocumentLanguage.NL)
                .organizationId(organizationId).build();
    }

    private Mail mailWithSignature(UUID signatureTemplateId) {
        Mail mail = mail();
        mail.setSignatureTemplateId(signatureTemplateId);
        return mail;
    }

    private void mailHasFiles(List<AttachmentContent> files) {
        when(attachmentQueryService.getEntityAttachmentContents(organizationId, StorageEntityType.MAIL, mailId))
                .thenReturn(files);
    }

    @Nested
    class SenderId {

        private MailSender sender(EmailType type) {
            return MailSender.builder().id(UUID.randomUUID()).type(type).mailAddress("sales@korur.example")
                    .organizationId(organizationId).build();
        }

        @Test
        @DisplayName("A personal mailbox sends from its stored address without asking Graph")
        void personalSender_returnsTheStoredAddress() {
            // Arrange
            MailSender sender = sender(EmailType.PERSONAL);

            // Act
            String senderId = composer.senderId(organizationId, sender);

            // Assert
            assertThat(senderId).isEqualTo("sales@korur.example");
            verifyNoInteractions(mailSenderValidator);
        }

        @Test
        @DisplayName("A shared mailbox sends from the Graph object id looked up now")
        void sharedSender_returnsTheGraphObjectId() {
            // Arrange
            MailSender sender = sender(EmailType.SHARED);
            when(mailSenderValidator.ensureSharedMailboxInTenant(organizationId, "sales@korur.example"))
                    .thenReturn(new GraphMailbox("object-id-1", "sales@korur.example"));

            // Act
            String senderId = composer.senderId(organizationId, sender);

            // Assert
            assertThat(senderId).isEqualTo("object-id-1");
        }
    }

    @Nested
    class Compose {

        @Test
        @DisplayName("The message goes from the sender to the one recipient with the mail's subject and rendered body")
        void mailWithoutSignature_buildsTheMessageForTheRecipient() {
            // Arrange
            when(mailQueryService.getEntity(organizationId, mailId)).thenReturn(mail());

            // Act
            ComposedOutreachMailInternal composed = composer.compose(outreach, SENDER_ID, RECIPIENT);

            // Assert
            com.korur.oba.connect.notification.dto.Mail message = composed.message();
            assertThat(message.sender()).isEqualTo(SENDER_ID);
            assertThat(message.recipients()).containsExactly(RECIPIENT);
            assertThat(message.subject()).isEqualTo("Hello");
            assertThat(message.content()).isEqualTo(OutreachConstant.BODY_OPEN + OutreachConstant.PARAGRAPH_OPEN
                    + "Line &lt;1&gt;<br>Line 2" + OutreachConstant.PARAGRAPH_CLOSE + OutreachConstant.DIV_CLOSE);
            assertThat(message.attachments()).isEmpty();
            assertThat(composed.attachmentNames()).isEmpty();
            verifyNoInteractions(documentTemplateQueryService);
        }

        @Test
        @DisplayName("The files go in upload order with their own name and type, and their names are listed")
        void files_areAttachedInUploadOrderAndNamed() {
            // Arrange
            when(mailQueryService.getEntity(organizationId, mailId)).thenReturn(mail());
            mailHasFiles(List.of(new AttachmentContent("Zeta.pdf", "application/pdf", new byte[] {1, 2}),
                    new AttachmentContent("Alpha.png", "image/png", new byte[] {3})));

            // Act
            ComposedOutreachMailInternal composed = composer.compose(outreach, SENDER_ID, RECIPIENT);

            // Assert
            List<AttachmentEmail> attachments = composed.message().attachments();
            assertThat(attachments).extracting(AttachmentEmail::filename).containsExactly("Zeta.pdf", "Alpha.png");
            assertThat(attachments).extracting(AttachmentEmail::contentType)
                    .containsExactly("application/pdf", "image/png");
            assertThat(attachments.get(1).content()).containsExactly(3);
            assertThat(composed.attachmentNames()).containsExactly("Zeta.pdf", "Alpha.png");
        }

        @Test
        @DisplayName("The signature's pictures go inline after the files and are not listed as attachment names")
        void signature_picturesGoInlineAfterTheFilesAndAreNotNamed() {
            // Arrange
            UUID signatureTemplateId = UUID.randomUUID();
            when(mailQueryService.getEntity(organizationId, mailId)).thenReturn(mailWithSignature(signatureTemplateId));
            when(documentTemplateQueryService.getSignatureHtml(organizationId, signatureTemplateId))
                    .thenReturn(SIGNATURE_WITH_PICTURE);
            mailHasFiles(List.of(new AttachmentContent("Offer.pdf", "application/pdf", new byte[] {9})));

            // Act
            ComposedOutreachMailInternal composed = composer.compose(outreach, SENDER_ID, RECIPIENT);

            // Assert
            List<AttachmentEmail> attachments = composed.message().attachments();
            assertThat(attachments).extracting(AttachmentEmail::filename).containsExactly("Offer.pdf", "signature-1.png");
            String contentId = attachments.get(1).contentId();
            assertThat(contentId).isNotBlank();
            assertThat(composed.message().content()).contains("<img src=\"cid:" + contentId + "\">");
            assertThat(composed.attachmentNames()).containsExactly("Offer.pdf");
        }

        @Test
        @DisplayName("Files over the Graph request limit are refused")
        void filesOverTheLimit_throwsTooLarge() {
            // Arrange
            when(mailQueryService.getEntity(organizationId, mailId)).thenReturn(mail());
            mailHasFiles(List.of(new AttachmentContent("Big.pdf", "application/pdf",
                    new byte[(int) OutreachConstant.ATTACHMENTS_MAX_BYTES + 1])));

            // Act and assert
            assertThatThrownBy(() -> composer.compose(outreach, SENDER_ID, RECIPIENT))
                    .isInstanceOfSatisfying(ValidationException.class, (ValidationException exception) ->
                            assertThat(exception.getErrorCode())
                                    .isEqualTo(ExceptionDomainOtakError.VAL_ATTACHMENTS_TOO_LARGE.getCode()));
        }

        @Test
        @DisplayName("The signature's pictures count in the size limit with the files")
        void signaturePicturesOverTheLimit_throwsTooLarge() {
            // Arrange
            UUID signatureTemplateId = UUID.randomUUID();
            when(mailQueryService.getEntity(organizationId, mailId)).thenReturn(mailWithSignature(signatureTemplateId));
            when(documentTemplateQueryService.getSignatureHtml(organizationId, signatureTemplateId))
                    .thenReturn(SIGNATURE_WITH_PICTURE);
            // Files that alone fit exactly, so only the picture's three bytes pass the limit.
            mailHasFiles(List.of(new AttachmentContent("Big.pdf", "application/pdf",
                    new byte[(int) OutreachConstant.ATTACHMENTS_MAX_BYTES])));

            // Act and assert
            assertThatThrownBy(() -> composer.compose(outreach, SENDER_ID, RECIPIENT))
                    .isInstanceOfSatisfying(ValidationException.class, (ValidationException exception) ->
                            assertThat(exception.getErrorCode())
                                    .isEqualTo(ExceptionDomainOtakError.VAL_ATTACHMENTS_TOO_LARGE.getCode()));
        }

        @Test
        @DisplayName("A file that blob storage cannot return stops the build with the storage error")
        void fileDownloadFails_rethrowsTheStorageError() {
            // Arrange
            when(mailQueryService.getEntity(organizationId, mailId)).thenReturn(mail());
            IntegrationErrorException storageDown = new IntegrationErrorException(
                    ExceptionDomainAzureError.UPS_AZURE_BLOB_DOWNLOAD);
            when(attachmentQueryService.getEntityAttachmentContents(organizationId, StorageEntityType.MAIL, mailId))
                    .thenThrow(storageDown);

            // Act and assert
            assertThatThrownBy(() -> composer.compose(outreach, SENDER_ID, RECIPIENT)).isSameAs(storageDown);
        }
    }
}
