package com.korur.oba.apps.kaya.dutyaction.service.impl;

// 1. Framework-level
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kaya.dutyaction.constant.service.DutyActionVerdictServiceLogConstant;
import com.korur.oba.apps.kaya.dutyaction.entity.DutyActionVerdict;
import com.korur.oba.apps.kaya.dutyaction.repository.DutyActionVerdictRepository;
import com.korur.oba.apps.kaya.dutyaction.service.DutyActionVerdictQueryService;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;

/**
 * Purpose:
 * Reads verdicts through the {@link DutyActionVerdictRepository}, always within one organization.
 *
 * Bigger picture:
 * The caller checks who may read, not this service. The logs hold the id of the proposal and whether it has a verdict,
 * never the decision or the reason, because the reason is untrusted text of an agent.
 *
 * @docType STANDARD
 * @author oba-agent-1
 * @since 2027-01-01
 * @updated 2027-01-01
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class DutyActionVerdictQueryServiceImpl implements DutyActionVerdictQueryService {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(DutyActionVerdictQueryServiceImpl.class);

    private final DutyActionVerdictRepository dutyActionVerdictRepository;
    private final LoggingService loggingService;

    @Override
    public Optional<DutyActionVerdict> findVerdict(UUID organizationId, UUID proposalId) {
        // Record on which proposed action a verdict is looked for.
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, DutyActionVerdictServiceLogConstant.VERDICT_FINDING,
                proposalId);
        // Only a verdict of the organization is found; one of another organization is an empty answer.
        Optional<DutyActionVerdict> verdict = dutyActionVerdictRepository.findByProposalIdAndOrganizationId(proposalId,
                organizationId);
        // Record whether there was a verdict, but not what it decided.
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, DutyActionVerdictServiceLogConstant.VERDICT_LOOKED_UP,
                proposalId, verdict.isPresent());
        return verdict;
    }
}
