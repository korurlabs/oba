package com.korur.oba.apps.otak.outreach.mapper;

// 1. Framework-level
import org.springframework.stereotype.Component;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.ArrayList;
import java.util.List;

// 4. Internal
import com.korur.oba.apps.otak.outreach.constant.service.OutreachTestSendServiceLogConstant;
import com.korur.oba.apps.otak.outreach.dto.response.OutreachTestSendResponse;
import com.korur.oba.apps.otak.outreach.entity.OutreachTestSend;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;

/**
 * Builds the responses of an outreach's test sends. A test send is a snapshot that holds
 * everything it shows, including the sender's address, so this mapper looks nothing up.
 *
 * Called only inside a transaction of
 * {@link com.korur.oba.apps.otak.outreach.service.impl.OutreachTestSendQueryServiceImpl}.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-19
 * @updated 2026-12-19
 */
@Component
@RequiredArgsConstructor
public class OutreachTestSendMapper {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(OutreachTestSendMapper.class);

    private final LoggingService loggingService;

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
}
