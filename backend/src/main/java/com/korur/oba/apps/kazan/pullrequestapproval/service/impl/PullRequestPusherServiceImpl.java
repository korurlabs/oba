package com.korur.oba.apps.kazan.pullrequestapproval.service.impl;

// 1. Framework-level
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.time.Clock;
import java.util.UUID;

// 4. Internal
import static com.korur.oba.apps.kazan.pullrequestapproval.constant.service.PullRequestPusherServiceLogConstant.*;

import com.korur.oba.apps.kazan.pullrequestapproval.enums.PullRequestPusherAction;
import com.korur.oba.apps.kazan.pullrequestapproval.repository.PullRequestPusherRepository;
import com.korur.oba.apps.kazan.pullrequestapproval.service.PullRequestPusherService;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;

/**
 * Implementation of the pusher record. The insert skips a delivery ID that is stored already, so
 * a redelivery, and two instances receiving the same delivery, store one row.
 */
@Service
@RequiredArgsConstructor
public class PullRequestPusherServiceImpl implements PullRequestPusherService {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(PullRequestPusherServiceImpl.class);

    private final PullRequestPusherRepository pullRequestPusherRepository;
    private final Clock clock;
    private final LoggingService loggingService;

    @Override
    @Transactional
    public boolean recordPusher(UUID organizationId, String githubDeliveryId, String repositoryFullName, int number,
                                PullRequestPusherAction action, String senderLogin, String headSha) {
        int recorded = pullRequestPusherRepository.insertIfAbsent(githubDeliveryId, repositoryFullName, number,
                action.name(), senderLogin, headSha, clock.instant(), organizationId);
        if (recorded == 0) {
            loggingService.info(LOG_PREFIX, LogLayer.SERVICE, PUSHER_ALREADY_RECORDED, githubDeliveryId,
                    repositoryFullName, number);
            return false;
        }
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, PUSHER_RECORDED, senderLogin, action, repositoryFullName,
                number, headSha, githubDeliveryId);
        return true;
    }
}
