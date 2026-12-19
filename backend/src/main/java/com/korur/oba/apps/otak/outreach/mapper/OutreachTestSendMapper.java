package com.korur.oba.apps.otak.outreach.mapper;

// 1. Framework-level
import org.springframework.stereotype.Component;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.otak.mail.entity.Mail;
import com.korur.oba.apps.otak.mailsender.entity.MailSender;
import com.korur.oba.apps.otak.outreach.constant.service.OutreachTestSendServiceLogConstant;
import com.korur.oba.apps.otak.outreach.dto.internal.ComposedOutreachMailInternal;
import com.korur.oba.apps.otak.outreach.dto.response.OutreachTestSendResponse;
import com.korur.oba.apps.otak.outreach.entity.Outreach;
import com.korur.oba.apps.otak.outreach.entity.OutreachTestSend;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.storage.dto.response.attachment.AttachmentResponse;

/**
 * Builds the record of a test send and the responses of an outreach's test sends. A test send
 * is a snapshot that holds everything it shows, including the sender's address, so this mapper
 * looks nothing up.
 *
 * Called only inside a transaction: the read-only one of
 * {@link com.korur.oba.apps.otak.outreach.service.impl.OutreachTestSendQueryServiceImpl}, and the
 * short transaction in which
 * {@link com.korur.oba.apps.otak.outreach.service.impl.OutreachTestSendServiceImpl} saves the
 * record after the mail went out (the send itself runs without one), and the transaction of
 * {@link com.korur.oba.apps.otak.outreach.service.impl.OutreachTestSendServiceImpl#convert}.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-19
 * @updated 2026-12-20
 */
@Component
@RequiredArgsConstructor
public class OutreachTestSendMapper {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(OutreachTestSendMapper.class);

    private final LoggingService loggingService;

    /**
     * Builds the record of a test that went out: the subject, the plain-text body and the
     * attachment names of the mail as it was sent, and the sender's address as it was then.
     *
     * @param outreachId the outreach the test was sent for
     * @param mailSender the mail sender the test went out from
     * @param sentTo     the internal address the test went to, as the organization stores it
     * @param sentAt     the moment Microsoft Graph accepted the mail
     * @param composed   the mail as it was sent
     * @return the unsaved test send
     */
    public OutreachTestSend toEntity(UUID outreachId, MailSender mailSender, String sentTo, Instant sentAt,
                                     ComposedOutreachMailInternal composed) {
        return OutreachTestSend.builder()
                .outreachId(outreachId)
                .mailSenderId(mailSender.getId())
                .mailSenderAddress(mailSender.getMailAddress())
                .sentTo(sentTo)
                .sentAt(sentAt)
                .subject(composed.message().subject())
                .body(composed.plainTextBody())
                .attachmentNames(new ArrayList<>(composed.attachmentNames()))
                .build();
    }

    /**
     * Builds the test send that keeps a sent rehearsal outreach under the real outreach: the
     * subject, the plain-text body and the attachment names of the rehearsal's mail, and the
     * address, sender and moment of its send.
     *
     * @param targetOutreachId  the outreach that receives the test send
     * @param source            the sent rehearsal outreach
     * @param mail              the rehearsal's mail
     * @param mailSenderAddress the current address of the rehearsal's sender, or null when the sender is gone
     * @param attachments       the attachments of the rehearsal's mail, in upload order
     * @return the unsaved test send
     */
    public OutreachTestSend toConvertedEntity(UUID targetOutreachId, Outreach source, Mail mail,
                                              String mailSenderAddress, List<AttachmentResponse> attachments) {
        return OutreachTestSend.builder()
                .outreachId(targetOutreachId)
                .mailSenderId(source.getMailSenderId())
                .mailSenderAddress(mailSenderAddress)
                .sentTo(source.getSentTo())
                .sentAt(source.getSentAt())
                .subject(mail.getSubject())
                .body(mail.getBody())
                .attachmentNames(selectFileNames(attachments))
                .build();
    }

    /**
     * Maps one test send to its response, as the answer to a test that was just sent.
     *
     * @param testSend the stored test send
     * @return the response
     */
    public OutreachTestSendResponse toResponse(OutreachTestSend testSend) {
        return OutreachTestSendResponse.builder()
                .id(testSend.getId())
                .outreachId(testSend.getOutreachId())
                .sentTo(testSend.getSentTo())
                .sentAt(testSend.getSentAt())
                .mailSenderId(testSend.getMailSenderId())
                .mailSenderAddress(testSend.getMailSenderAddress())
                .subject(testSend.getSubject())
                .body(testSend.getBody())
                .attachmentNames(testSend.getAttachmentNames())
                .build();
    }

    /**
     * Maps the test sends of an outreach to their responses, in the given order.
     *
     * @param testSends the test sends, newest first
     * @return one response per test send, in the same order
     */
    public List<OutreachTestSendResponse> toListResponses(List<OutreachTestSend> testSends) {
        loggingService.debug(LOG_PREFIX, LogLayer.HELPER, OutreachTestSendServiceLogConstant.MAPPING_TEST_SENDS,
                testSends.size());

        // One response per test send, keeping the newest-first order of the list
        List<OutreachTestSendResponse> responses = buildResponses(testSends);

        loggingService.debug(LOG_PREFIX, LogLayer.HELPER, OutreachTestSendServiceLogConstant.TEST_SENDS_MAPPED,
                responses.size());
        return responses;
    }

    private List<OutreachTestSendResponse> buildResponses(List<OutreachTestSend> testSends) {
        List<OutreachTestSendResponse> responses = new ArrayList<>();
        for (OutreachTestSend testSend : testSends) {
            responses.add(toResponse(testSend));
        }
        return responses;
    }

    private List<String> selectFileNames(List<AttachmentResponse> attachments) {
        List<String> fileNames = new ArrayList<>();
        for (AttachmentResponse attachment : attachments) {
            fileNames.add(attachment.fileName());
        }
        return fileNames;
    }
}
