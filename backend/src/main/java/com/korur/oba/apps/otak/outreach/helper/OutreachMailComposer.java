package com.korur.oba.apps.otak.outreach.helper;

// 1. Framework-level
import org.springframework.stereotype.Component;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.otak.mail.entity.Mail;
import com.korur.oba.apps.otak.mail.service.MailQueryService;
import com.korur.oba.apps.otak.mailsender.entity.MailSender;
import com.korur.oba.apps.otak.mailsender.validator.MailSenderValidator;
import com.korur.oba.apps.otak.outreach.constant.OutreachConstant;
import com.korur.oba.apps.otak.outreach.constant.helper.OutreachMailComposerLogConstant;
import com.korur.oba.apps.otak.outreach.dto.internal.ComposedOutreachMailInternal;
import com.korur.oba.apps.otak.outreach.dto.internal.RenderedMailBodyInternal;
import com.korur.oba.apps.otak.outreach.entity.Outreach;
import com.korur.oba.apps.otak.outreach.validator.OutreachValidator;
import com.korur.oba.connect.notification.client.MsGraphClient;
import com.korur.oba.connect.notification.dto.AttachmentEmail;
import com.korur.oba.connect.notification.exception.ExceptionDomainNotificationError;
import com.korur.oba.dojo.exception.internal.infrastructure.BadGatewayException;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.document.service.template.DocumentTemplateQueryService;
import com.korur.oba.shrine.storage.dto.response.attachment.AttachmentContent;
import com.korur.oba.shrine.storage.enums.common.StorageEntityType;
import com.korur.oba.shrine.storage.service.attachment.AttachmentQueryService;

/**
 * Builds the Microsoft Graph message of a MAIL outreach exactly as the contact gets it: the
 * mail's subject, its body rendered with the signature, and its attachments followed by the
 * signature's inline pictures, within the size limit of one Graph request. It also resolves
 * what Graph sends from for a mail sender.
 *
 * A real send and a test send must put the same mail in front of their recipient, so both
 * build it here; only the recipient differs. This helper writes nothing: it never claims,
 * changes or marks the outreach, which stays the caller's work.
 *
 * Everything is read at call time: the mail through {@link MailQueryService}, the signature
 * through {@link DocumentTemplateQueryService#getSignatureHtml}, so a corrected signature
 * reaches every mail built after the correction, and the attachment bytes through
 * {@link AttachmentQueryService#getEntityAttachmentContents}. Every read is within the
 * outreach's organization. No access is checked here: the caller's endpoint and its outreach
 * checks settle that before.
 *
 * The outreach's {@link Mail} has the same simple name as the Graph message, so the Graph
 * message is written with its full package name here.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-19
 * @updated 2026-12-19
 * @see MailHtmlRenderer
 * @see ComposedOutreachMailInternal
 */
@Component
@RequiredArgsConstructor
public class OutreachMailComposer {

    /**
     * Log prefix of this helper, derived from the class name.
     */
    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(OutreachMailComposer.class);

    /**
     * Reads the outreach's mail.
     */
    private final MailQueryService mailQueryService;

    /**
     * Reads the checked HTML of the mail's signature template.
     */
    private final DocumentTemplateQueryService documentTemplateQueryService;

    /**
     * Turns the plain-text body and the signature into the HTML body and its inline pictures.
     */
    private final MailHtmlRenderer mailHtmlRenderer;

    /**
     * Reads the bytes of the mail's attachments, in upload order.
     */
    private final AttachmentQueryService attachmentQueryService;

    /**
     * Looks up the Microsoft Graph object id of a shared mailbox.
     */
    private final MailSenderValidator mailSenderValidator;

    /**
     * Checks that the attachments and inline pictures fit in one Graph request.
     */
    private final OutreachValidator outreachValidator;

    /**
     * Writes the start and end lines of every method.
     */
    private final LoggingService loggingService;

    /**
     * Returns what Graph sends from: a personal mailbox by its stored address, a shared
     * mailbox by its object id, looked up now, because its address may differ from its user
     * principal name. The mail never goes out from the user who asked for the send.
     *
     * A {@link com.korur.oba.apps.otak.mailsender.enums.EmailType#PERSONAL} sender returns its
     * stored address, which Graph accepts as a user principal name. A
     * {@link com.korur.oba.apps.otak.mailsender.enums.EmailType#SHARED} sender is looked up by
     * {@link MailSenderValidator#ensureSharedMailboxInTenant}, so a shared mailbox removed from
     * the tenant since it was added fails here, before anything is sent.
     *
     * @param organizationId the organization that owns the sender, for the log line of a failed lookup
     * @param mailSender     the mail sender chosen for the send
     * @return the sender id that the Graph message carries to {@link MsGraphClient#sendEmail}
     * @throws com.korur.oba.dojo.exception.internal.business.ValidationException
     *         {@link com.korur.oba.apps.otak.exception.ExceptionDomainOtakError#VAL_SHARED_MAILBOX_NOT_FOUND}
     *         if the shared mailbox is no longer in the tenant
     * @throws BadGatewayException
     *         {@link ExceptionDomainNotificationError#UPS_MS_GRAPH_MAILBOX_LOOKUP_FORBIDDEN} if Oba's
     *         Graph app may not look up mailboxes, or
     *         {@link ExceptionDomainNotificationError#UPS_MS_GRAPH_COMMUNICATION} if Microsoft
     *         Graph cannot answer the lookup
     */
    public String senderId(UUID organizationId, MailSender mailSender) {
        loggingService.debug(LOG_PREFIX, LogLayer.HELPER, OutreachMailComposerLogConstant.RESOLVING_SENDER,
                mailSender.getId(), mailSender.getType());

        // A personal mailbox by its address, a shared one by its Graph object id.
        String senderId = selectSenderId(organizationId, mailSender);

        loggingService.debug(LOG_PREFIX, LogLayer.HELPER, OutreachMailComposerLogConstant.SENDER_RESOLVED,
                mailSender.getId());
        return senderId;
    }

    /**
     * Builds the Graph message of the outreach's mail for one recipient, and lists the names of
     * the files it carries.
     *
     * Steps, in this order: the mail is read; the signature, when the mail has one, is read;
     * {@link MailHtmlRenderer#render} turns the body and the signature into the HTML body and
     * the signature's inline pictures; the attachments are read in upload order, the inline
     * pictures added after them, and {@link OutreachValidator#ensureAttachmentsFit} checks the
     * total last, because Graph takes every file as bytes inside the one send request and the
     * size is known only after every blob is read.
     *
     * @param outreach  the MAIL outreach whose mail is built
     * @param senderId  what Graph sends from, from {@link #senderId}
     * @param recipient the one address the mail goes to
     * @return the Graph message and the attachment names, in upload order, without inline pictures
     * @throws com.korur.oba.dojo.exception.internal.business.ValidationException
     *         {@link com.korur.oba.apps.otak.exception.ExceptionDomainOtakError#VAL_ATTACHMENTS_TOO_LARGE}
     *         if the attachments and inline pictures together exceed
     *         {@link OutreachConstant#ATTACHMENTS_MAX_BYTES}
     * @throws com.korur.oba.dojo.exception.internal.infrastructure.IntegrationErrorException
     *         {@link com.korur.oba.connect.azure.exception.ExceptionDomainAzureError#UPS_AZURE_BLOB_DOWNLOAD}
     *         if an attachment cannot be read from blob storage
     */
    public ComposedOutreachMailInternal compose(Outreach outreach, String senderId, String recipient) {
        loggingService.debug(LOG_PREFIX, LogLayer.HELPER, OutreachMailComposerLogConstant.COMPOSING_MAIL,
                outreach.getId(), outreach.getMailId());
        UUID organizationId = outreach.getOrganizationId();

        // Read the outreach's mail as it is now.
        Mail mail = mailQueryService.getEntity(organizationId, outreach.getMailId());
        // Read the signature now, so a corrected signature reaches this mail.
        String signatureHtml = findSignatureHtml(organizationId, mail);
        // Render the body and the signature into HTML and the signature's inline pictures.
        RenderedMailBodyInternal body = mailHtmlRenderer.render(mail.getBody(), signatureHtml);
        // Read the files of the mail, in upload order.
        List<AttachmentContent> files = attachmentQueryService.getEntityAttachmentContents(organizationId,
                StorageEntityType.MAIL, mail.getId());
        // The files and then the inline pictures, as Graph attachments.
        List<AttachmentEmail> attachments = buildAttachments(files, body.inlineImages());
        // Refuse a mail that does not fit in one Graph request.
        outreachValidator.ensureAttachmentsFit(outreach, countAttachmentBytes(attachments));
        // The names of the files, without the inline pictures, for a record of what was sent.
        List<String> attachmentNames = selectFileNames(files);
        com.korur.oba.connect.notification.dto.Mail message = new com.korur.oba.connect.notification.dto.Mail(
                senderId, List.of(recipient), mail.getSubject(), body.html(), attachments);

        loggingService.debug(LOG_PREFIX, LogLayer.HELPER, OutreachMailComposerLogConstant.MAIL_COMPOSED,
                outreach.getId(), files.size(), body.inlineImages().size());
        return new ComposedOutreachMailInternal(message, attachmentNames, mail.getBody());
    }

    /**
     * Returns the stored address of a personal mailbox, or the Graph object id of a shared
     * mailbox looked up now.
     */
    private String selectSenderId(UUID organizationId, MailSender mailSender) {
        return switch (mailSender.getType()) {
            case PERSONAL -> mailSender.getMailAddress();
            case SHARED -> mailSenderValidator.ensureSharedMailboxInTenant(organizationId,
                    mailSender.getMailAddress()).id();
        };
    }

    /**
     * Returns the checked HTML of the mail's signature, or null for a mail without one.
     */
    private String findSignatureHtml(UUID organizationId, Mail mail) {
        if (mail.getSignatureTemplateId() == null) {
            return null;
        }
        return documentTemplateQueryService.getSignatureHtml(organizationId, mail.getSignatureTemplateId());
    }

    /**
     * Turns each file into a Graph attachment with its own name and content type, in upload
     * order, and adds the inline pictures after them.
     */
    private List<AttachmentEmail> buildAttachments(List<AttachmentContent> files, List<AttachmentEmail> inlineImages) {
        List<AttachmentEmail> attachments = new ArrayList<>();
        for (AttachmentContent file : files) {
            attachments.add(new AttachmentEmail(file.fileName(), file.content(), file.contentType(), null));
        }
        for (AttachmentEmail inlineImage : inlineImages) {
            attachments.add(inlineImage);
        }
        return attachments;
    }

    /**
     * Counts the bytes of every attachment, the inline pictures included, because they all
     * travel in the same Graph request.
     */
    private long countAttachmentBytes(List<AttachmentEmail> attachments) {
        long totalBytes = 0;
        for (AttachmentEmail attachment : attachments) {
            totalBytes += attachment.content().length;
        }
        return totalBytes;
    }

    /**
     * Lists the file names, in upload order.
     */
    private List<String> selectFileNames(List<AttachmentContent> files) {
        List<String> names = new ArrayList<>();
        for (AttachmentContent file : files) {
            names.add(file.fileName());
        }
        return names;
    }
}
