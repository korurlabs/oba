package com.korur.oba.apps.otak.outreach.service.impl;

// 1. Framework-level
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.otak.outreach.constant.service.OutreachTestSendServiceLogConstant;
import com.korur.oba.apps.otak.outreach.dto.response.OutreachTestSendResponse;
import com.korur.oba.apps.otak.outreach.entity.OutreachTestSend;
import com.korur.oba.apps.otak.outreach.mapper.OutreachTestSendMapper;
import com.korur.oba.apps.otak.outreach.repository.OutreachTestSendRepository;
import com.korur.oba.apps.otak.outreach.service.OutreachTestSendQueryService;
import com.korur.oba.apps.otak.outreach.validator.OutreachValidator;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;

/**
 * Implementation of the outreach test send read operations.
 *
 * The outreach is read within the request's organization before any of its test sends, so
 * an outreach of another organization reads as not found and its test sends stay hidden.
 *
 * All methods run within a read-only transaction.
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class OutreachTestSendQueryServiceImpl implements OutreachTestSendQueryService {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(OutreachTestSendQueryServiceImpl.class);

    private final OutreachTestSendRepository outreachTestSendRepository;
    private final OutreachTestSendMapper outreachTestSendMapper;
    private final OutreachValidator outreachValidator;
    private final LoggingService loggingService;

    @Override
    public List<OutreachTestSendResponse> list(UUID organizationId, UUID outreachId) {
        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, OutreachTestSendServiceLogConstant.LISTING_TEST_SENDS,
                outreachId, organizationId);

        // The outreach must be one of the organization's, so another tenant's tests stay hidden
        outreachValidator.ensureOutreachExists(organizationId, outreachId);

        // Its test sends, newest first
        List<OutreachTestSend> testSends = outreachTestSendRepository.findNewestFirst(outreachId);

        // What each test looked like when it went out
        List<OutreachTestSendResponse> responses = outreachTestSendMapper.toListResponses(testSends);

        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, OutreachTestSendServiceLogConstant.TEST_SENDS_LISTED,
                outreachId, responses.size());
        return responses;
    }
}
