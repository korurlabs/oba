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
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.otak.mailsender.entity.MailSender;
import com.korur.oba.apps.otak.mailsender.validator.MailSenderValidator;
import com.korur.oba.apps.otak.outreach.constant.service.OutreachTestSendServiceLogConstant;
import com.korur.oba.apps.otak.outreach.dto.internal.ComposedOutreachMailInternal;
import com.korur.oba.apps.otak.outreach.dto.request.OutreachTestSendRequest;
import com.korur.oba.apps.otak.outreach.dto.response.OutreachTestSendResponse;
import com.korur.oba.apps.otak.outreach.entity.Outreach;
import com.korur.oba.apps.otak.outreach.entity.OutreachTestSend;
import com.korur.oba.apps.otak.outreach.enums.OutreachType;
import com.korur.oba.apps.otak.outreach.helper.OutreachMailComposer;
import com.korur.oba.apps.otak.outreach.mapper.OutreachTestSendMapper;
import com.korur.oba.apps.otak.outreach.repository.OutreachTestSendRepository;
import com.korur.oba.apps.otak.outreach.service.OutreachTestSendService;
import com.korur.oba.apps.otak.outreach.validator.OutreachValidator;
import com.korur.oba.connect.notification.client.MsGraphClient;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.identity.entity.User;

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
}
