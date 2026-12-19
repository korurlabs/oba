package com.korur.oba.apps.otak.outreach.service.impl;

// 1. Framework-level
import org.springframework.stereotype.Service;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.otak.mail.entity.Mail;
import com.korur.oba.apps.otak.mail.service.MailQueryService;
import com.korur.oba.apps.otak.mail.service.MailService;
import com.korur.oba.apps.otak.mailsender.dto.response.MailSenderListResponse;
import com.korur.oba.apps.otak.mailsender.entity.MailSender;
import com.korur.oba.apps.otak.mailsender.service.MailSenderQueryService;
import com.korur.oba.apps.otak.mailsender.validator.MailSenderValidator;
import com.korur.oba.apps.otak.outreach.constant.service.OutreachTestSendServiceLogConstant;
import com.korur.oba.apps.otak.outreach.dto.internal.ComposedOutreachMailInternal;
import com.korur.oba.apps.otak.outreach.dto.request.OutreachTestSendConversionRequest;
import com.korur.oba.apps.otak.outreach.dto.request.OutreachTestSendRequest;
import com.korur.oba.apps.otak.outreach.dto.response.OutreachTestSendResponse;
import com.korur.oba.apps.otak.outreach.entity.Outreach;
import com.korur.oba.apps.otak.outreach.entity.OutreachTestSend;
import com.korur.oba.apps.otak.outreach.enums.OutreachType;
import com.korur.oba.apps.otak.outreach.helper.OutreachMailComposer;
import com.korur.oba.apps.otak.outreach.mapper.OutreachTestSendMapper;
import com.korur.oba.apps.otak.outreach.repository.OutreachRepository;
import com.korur.oba.apps.otak.outreach.repository.OutreachTestSendRepository;
import com.korur.oba.apps.otak.outreach.service.OutreachTestSendService;
import com.korur.oba.apps.otak.outreach.validator.OutreachValidator;
import com.korur.oba.connect.notification.client.MsGraphClient;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.storage.dto.response.attachment.AttachmentResponse;
import com.korur.oba.shrine.storage.enums.common.StorageEntityType;
import com.korur.oba.shrine.storage.service.attachment.AttachmentQueryService;

/**
 * Implements the test send of an outreach: the mail built exactly as a real send builds it,
 * sent through Microsoft Graph to one internal address, and recorded afterwards.
 *
 * A test never claims or writes the outreach, so the outreach keeps its status, title, contact
 * and mail. The method runs without a surrounding transaction, like the real send, because a
 * Graph call cannot be rolled back and must not hold a database connection open; the record is
 * saved in its own short transaction only after Graph accepted the mail, so a failed send leaves
 * no record.
 *
 * The conversion of a sent rehearsal outreach into a test send of the real outreach is the
 * opposite case: it only writes the database, so it runs in one transaction that keeps the
 * record and deletes the rehearsal together, or does neither.
 *
 * Organization scoping: the outreach and the mail sender are read within the header's
 * organization, and the recipient must be an address of that organization.
 */
@Service
@RequiredArgsConstructor
public class OutreachTestSendServiceImpl implements OutreachTestSendService {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(OutreachTestSendServiceImpl.class);

    private final OutreachTestSendRepository outreachTestSendRepository;
    private final OutreachTestSendMapper outreachTestSendMapper;
    private final OutreachValidator outreachValidator;
    private final MailSenderValidator mailSenderValidator;
    private final OutreachMailComposer outreachMailComposer;
    private final MsGraphClient msGraphClient;
    private final OutreachRepository outreachRepository;
    private final MailQueryService mailQueryService;
    private final MailService mailService;
    private final MailSenderQueryService mailSenderQueryService;
    private final AttachmentQueryService attachmentQueryService;
    private final TransactionTemplate transactionTemplate;
    private final Clock clock;
    private final LoggingService loggingService;

    @Override
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    public OutreachTestSendResponse send(UUID organizationId, User user, UUID outreachId,
                                         OutreachTestSendRequest request) {
        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, OutreachTestSendServiceLogConstant.SENDING_TEST,
                outreachId, organizationId, request.mailSenderId());

        // The outreach of the organization, not sent yet and sent by mail
        Outreach outreach = outreachValidator.ensureOutreachExists(organizationId, outreachId);
        outreachValidator.ensureEditable(outreach);
        outreachValidator.ensureType(outreach, OutreachType.MAIL);
        // The mail sender of the organization the test goes out from
        MailSender mailSender = mailSenderValidator.ensureMailSenderExists(organizationId, request.mailSenderId());
        // Only an address of the organization, never an outsider or the real contact, spelled as stored
        String recipient = outreachValidator.ensureInternalRecipient(organizationId, request.recipient());
        // What Graph sends from: the address, or the object id of a shared mailbox
        String sender = outreachMailComposer.senderId(organizationId, mailSender);
        // The mail exactly as a real send would build it, addressed only to the recipient
        ComposedOutreachMailInternal composed = outreachMailComposer.compose(outreach, sender, recipient);
        // Send it; a failure stores nothing and reaches the caller
        sendThroughGraph(organizationId, outreachId, mailSender.getId(), composed);
        // Keep what went out, now that Graph accepted it
        OutreachTestSendResponse response = saveRecord(organizationId, outreachId, mailSender, recipient,
                Instant.now(clock), composed);

        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, OutreachTestSendServiceLogConstant.OUTREACH_TEST_SENT,
                outreachId, organizationId, mailSender.getId(), user.getId());
        return response;
    }

    @Override
    @Transactional
    public OutreachTestSendResponse convert(UUID organizationId, User user, UUID outreachId,
                                            OutreachTestSendConversionRequest request) {
        UUID targetOutreachId = request.targetOutreachId();
        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, OutreachTestSendServiceLogConstant.CONVERTING_OUTREACH,
                outreachId, targetOutreachId, organizationId);

        // An outreach never becomes a test send of itself
        outreachValidator.ensureOtherOutreach(organizationId, outreachId, targetOutreachId);
        // The rehearsal of the organization, locked so no edit or send runs while it is converted
        Outreach source = findLockedOutreach(organizationId, outreachId);
        // Only a rehearsal that went out by mail to an address of the organization
        outreachValidator.ensureSent(source);
        outreachValidator.ensureType(source, OutreachType.MAIL);
        outreachValidator.ensureInternalRecipient(organizationId, source.getSentTo());
        // The real outreach of the organization, also sent by mail, in any status
        Outreach target = outreachValidator.ensureOutreachExists(organizationId, targetOutreachId);
        outreachValidator.ensureType(target, OutreachType.MAIL);
        // The rehearsal's mail and its files, as they went out
        Mail mail = mailQueryService.getEntity(organizationId, source.getMailId());
        List<AttachmentResponse> attachments = attachmentQueryService.listAttachmentsByEntity(user, organizationId,
                StorageEntityType.MAIL, mail.getId());
        // The address the rehearsal's sender has now, none when that sender is gone
        String mailSenderAddress = findCurrentSenderAddress(organizationId, source.getMailSenderId());
        // Keep the rehearsal as a test send of the real outreach, then delete it with its mail and files
        OutreachTestSendResponse response = replaceWithTestSend(organizationId, source, target.getId(), mail,
                mailSenderAddress, attachments);

        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, OutreachTestSendServiceLogConstant.OUTREACH_CONVERTED,
                outreachId, targetOutreachId, organizationId, response.id(), mail.getId(), user.getId());
        return response;
    }

    /**
     * Sends the composed mail through Microsoft Graph. A failure is logged with its cause and
     * rethrown as the stable upstream code of {@link MsGraphClient#sendFailure}, as a real send
     * does; nothing has been stored at that point.
     */
    private void sendThroughGraph(UUID organizationId, UUID outreachId, UUID mailSenderId,
                                  ComposedOutreachMailInternal composed) {
        try {
            msGraphClient.sendEmail(composed.message());
        } catch (RuntimeException e) {
            loggingService.error(LOG_PREFIX, LogLayer.SERVICE, OutreachTestSendServiceLogConstant.OUTREACH_TEST_SEND_FAILED,
                    e, outreachId, organizationId, mailSenderId);
            throw MsGraphClient.sendFailure(e);
        }
    }

    /**
     * Builds, saves and maps the record of a test that already went out, in one short
     * transaction, so the mapper runs only inside it. When the save fails the mail has still
     * reached the recipient: the failure is logged as an error with the recipient, as the only
     * trace of that mail, and rethrown, so the caller gets a server error instead of a record
     * that does not exist.
     */
    private OutreachTestSendResponse saveRecord(UUID organizationId, UUID outreachId, MailSender mailSender,
                                                String recipient, Instant sentAt,
                                                ComposedOutreachMailInternal composed) {
        try {
            return transactionTemplate.execute((TransactionStatus status) -> {
                OutreachTestSend testSend = outreachTestSendMapper.toEntity(outreachId, mailSender, recipient,
                        sentAt, composed);
                return outreachTestSendMapper.toResponse(outreachTestSendRepository.save(testSend));
            });
        } catch (RuntimeException e) {
            loggingService.error(LOG_PREFIX, LogLayer.SERVICE,
                    OutreachTestSendServiceLogConstant.OUTREACH_TEST_SEND_RECORD_FAILED, e, outreachId,
                    organizationId, mailSender.getId(), recipient);
            throw e;
        }
    }

    /**
     * Reads the outreach with a row lock held until the transaction ends, so a send's claim, an
     * edit or a delete cannot interleave with the conversion. An empty locked read means the
     * organization has no such outreach, and the validator answers that error.
     */
    private Outreach findLockedOutreach(UUID organizationId, UUID outreachId) {
        Optional<Outreach> locked = outreachRepository.findByIdAndOrganizationIdForUpdate(outreachId, organizationId);
        if (locked.isPresent()) {
            return locked.get();
        }
        return outreachValidator.ensureOutreachExists(organizationId, outreachId);
    }

    /**
     * Finds the address the mail sender of a sent outreach has now among the organization's
     * senders. A sender deleted since the send is no longer there, and its id was cleared on the
     * outreach; both answer null, which the test send keeps as an unknown sender address.
     */
    private String findCurrentSenderAddress(UUID organizationId, UUID mailSenderId) {
        if (mailSenderId == null) {
            return null;
        }
        for (MailSenderListResponse mailSender : mailSenderQueryService.list(organizationId)) {
            if (mailSender.id().equals(mailSenderId)) {
                return mailSender.mailAddress();
            }
        }
        return null;
    }

    /**
     * Saves the test send under the target, then deletes the rehearsal and flushes before its
     * mail goes, because the outreach row's foreign key to the mail has no cascade;
     * {@link MailService#delete} also removes the mail's attachment rows and files. The database
     * deletes the rehearsal's own test sends with it. A failure is logged as an error and
     * rethrown, so the surrounding transaction rolls back the record and the delete together.
     */
    private OutreachTestSendResponse replaceWithTestSend(UUID organizationId, Outreach source, UUID targetOutreachId,
                                                         Mail mail, String mailSenderAddress,
                                                         List<AttachmentResponse> attachments) {
        try {
            OutreachTestSend testSend = outreachTestSendMapper.toConvertedEntity(targetOutreachId, source, mail,
                    mailSenderAddress, attachments);
            OutreachTestSend saved = outreachTestSendRepository.save(testSend);
            outreachRepository.delete(source);
            outreachRepository.flush();
            mailService.delete(organizationId, mail.getId());
            return outreachTestSendMapper.toResponse(saved);
        } catch (RuntimeException e) {
            loggingService.error(LOG_PREFIX, LogLayer.SERVICE,
                    OutreachTestSendServiceLogConstant.OUTREACH_CONVERSION_FAILED, e, source.getId(),
                    targetOutreachId, organizationId);
            throw e;
        }
    }
}
