package com.korur.oba.apps.kazan.pullrequestapproval.service.impl;

// 1. Framework-level
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.UUID;

// 4. Internal
import static com.korur.oba.apps.kazan.pullrequestapproval.constant.service.PullRequestRunLinkServiceLogConstant.*;

import com.korur.oba.apps.kazan.pullrequestapproval.repository.AgentRunOwnerRepository;
import com.korur.oba.apps.kazan.pullrequestapproval.service.PullRequestRunLinkService;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;

/**
 * Implementation of the agent run copy. Both writes are one statement that skips or updates a run stored
 * already, so a repeated event, and two transactions that record the same run, store one row.
 */
@Service
@RequiredArgsConstructor
public class PullRequestRunLinkServiceImpl implements PullRequestRunLinkService {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(PullRequestRunLinkServiceImpl.class);

    private final AgentRunOwnerRepository agentRunOwnerRepository;
    private final LoggingService loggingService;

    @Override
    @Transactional
    public boolean recordRun(UUID organizationId, UUID ticketId, UUID agentRunId, UUID agentUserId,
                             UUID agentOwnerUserId) {
        int recorded = agentRunOwnerRepository.insertIfAbsent(agentRunId, organizationId, ticketId, agentUserId,
                agentOwnerUserId);
        if (recorded == 0) {
            loggingService.info(LOG_PREFIX, LogLayer.SERVICE, RUN_ALREADY_RECORDED, agentRunId, ticketId);
            return false;
        }
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, RUN_RECORDED, agentRunId, ticketId, agentUserId,
                agentOwnerUserId);
        return true;
    }

    @Override
    @Transactional
    public void recordPullRequest(UUID organizationId, String repositoryFullName, int number, UUID ticketId,
                                  UUID agentRunId, UUID agentUserId, UUID agentOwnerUserId) {
        agentRunOwnerRepository.upsertPullRequest(agentRunId, repositoryFullName, number, organizationId, ticketId,
                agentUserId, agentOwnerUserId);
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, PULL_REQUEST_RECORDED, agentRunId, repositoryFullName,
                number, ticketId);
    }
}
