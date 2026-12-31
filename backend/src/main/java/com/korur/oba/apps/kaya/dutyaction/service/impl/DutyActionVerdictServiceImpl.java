package com.korur.oba.apps.kaya.dutyaction.service.impl;

// 1. Framework-level
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.time.Clock;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kaya.agentwork.entity.AgentRun;
import com.korur.oba.apps.kaya.agentwork.service.AgentRunQueryService;
import com.korur.oba.apps.kaya.agentwork.validator.AgentReviewValidator;
import com.korur.oba.apps.kaya.duty.entity.Duty;
import com.korur.oba.apps.kaya.duty.service.DutyQueryService;
import com.korur.oba.apps.kaya.dutyaction.constant.service.DutyActionVerdictServiceLogConstant;
import com.korur.oba.apps.kaya.dutyaction.entity.DutyActionProposal;
import com.korur.oba.apps.kaya.dutyaction.entity.DutyActionVerdict;
import com.korur.oba.apps.kaya.dutyaction.enums.DutyActionDecision;
import com.korur.oba.apps.kaya.dutyaction.repository.DutyActionProposalRepository;
import com.korur.oba.apps.kaya.dutyaction.repository.DutyActionVerdictRepository;
import com.korur.oba.apps.kaya.dutyaction.service.DutyActionVerdictService;
import com.korur.oba.apps.kaya.dutyaction.validator.DutyActionVerdictValidator;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.identity.entity.User;

/**
 * Purpose:
 * Stores a verdict on a proposed action while the duty of the action is locked through {@link DutyQueryService}.
 *
 * Bigger picture:
 * A stop of the duty and all verdicts on its actions wait for the same lock, so they run one after the other and each
 * sees the one before. The unique key on the proposal is only the last safeguard, so its violation is not translated
 * here. The logs hold ids only, because the reason is untrusted text of an agent.
 *
 * @docType STANDARD
 * @author oba-agent-1
 * @since 2026-12-31
 * @updated 2026-12-31
 */
@Service
@RequiredArgsConstructor
public class DutyActionVerdictServiceImpl implements DutyActionVerdictService {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(DutyActionVerdictServiceImpl.class);

    private final DutyActionVerdictRepository dutyActionVerdictRepository;
    private final DutyActionProposalRepository dutyActionProposalRepository;
    private final DutyActionVerdictValidator dutyActionVerdictValidator;
    private final AgentReviewValidator agentReviewValidator;
    private final AgentRunQueryService agentRunQueryService;
    private final DutyQueryService dutyQueryService;
    private final Clock clock;
    private final LoggingService loggingService;

    @Override
    @Transactional
    public DutyActionVerdict giveVerdict(User reviewer, UUID proposalId, DutyActionDecision decision, String reason) {
        // Record which action is being judged, to explain a call that waits for the lock.
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, DutyActionVerdictServiceLogConstant.VERDICT_GIVING,
                proposalId);
        // Only the configured reviewer agent may judge. Any other caller is refused before anything is read, so it
        // learns nothing of the action.
        agentReviewValidator.ensureReviewerAgent(reviewer);
        // A verdict without a decision never reaches the database, which would write the reason to its own log.
        dutyActionVerdictValidator.ensureDecisionGiven(proposalId, decision);
        // Refuse a reason that can not be stored as written before anything is read.
        dutyActionVerdictValidator.ensureReasonStorable(proposalId, reason);
        // The reviewer judges only actions of its own organization. Its organization serves this lookup only.
        Optional<DutyActionProposal> foundProposal = dutyActionProposalRepository.findByIdAndOrganizationId(proposalId,
                reviewer.getAgentDetail().getOrganizationId());
        // An unknown action and an action of another organization get the same answer.
        DutyActionProposal proposal = dutyActionVerdictValidator.ensureProposalFound(foundProposal, proposalId);
        // The run tells which agent proposed the action. That never changes, so it is safe to read before the lock.
        AgentRun proposingRun = agentRunQueryService.getRunOfOrganization(proposal.getOrganizationId(),
                proposal.getRunId());
        // No agent judges its own proposal.
        dutyActionVerdictValidator.ensureReviewerIsNotAgentOfRun(reviewer.getId(), proposingRun.getAgentUserId(),
                proposalId);
        // From here on a stop of the duty and other verdicts on its actions wait. The answer false for a missing duty
        // is ignored on purpose, because the check for an active duty below refuses it.
        dutyQueryService.lockDuty(proposal.getOrganizationId(), proposal.getDutyId());
        // Read the duty for the first time only now: a duty loaded before the lock would still show its old status.
        Optional<Duty> duty = dutyQueryService.findDuty(proposal.getOrganizationId(), proposal.getDutyId());
        // The duty may have been given to the reviewer after the proposal, and no agent judges the actions of its own
        // duty.
        dutyActionVerdictValidator.ensureReviewerIsNotAgentOfDuty(reviewer.getId(), duty, proposalId);
        // Stopping a duty also stops its proposed actions.
        dutyActionVerdictValidator.ensureDutyActive(duty, proposalId);
        // Look only after the lock: another verdict on this action may have just been stored.
        boolean alreadyJudged = dutyActionVerdictRepository.existsByProposalId(proposalId);
        // The first verdict stands. This comes before the time, so a repeat learns that the action is already judged.
        dutyActionVerdictValidator.ensureNotJudgedYet(proposalId, alreadyJudged);
        // Read the time only now, so that waiting for the lock counts too.
        Instant now = clock.instant();
        // An action that expired as refused can not be revived.
        dutyActionVerdictValidator.ensureVerdictWindowOpen(proposal, now);
        // The proposal says whose verdict this is, and the reason stays exactly as the reviewer wrote it.
        DutyActionVerdict newVerdict = DutyActionVerdict.builder()
                .proposalId(proposal.getId())
                .organizationId(proposal.getOrganizationId())
                .reviewerAgentUserId(reviewer.getId())
                .decision(decision)
                .reason(reason)
                .build();
        // Write the verdict now, so it comes back with its id and time, and a refusal by the database shows up here.
        DutyActionVerdict storedVerdict = dutyActionVerdictRepository.saveAndFlush(newVerdict);
        // Record the new verdict as a business event, by its ids only.
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, DutyActionVerdictServiceLogConstant.VERDICT_STORED,
                storedVerdict.getId(), storedVerdict.getProposalId(), storedVerdict.getReviewerAgentUserId());
        // Record that the call is done.
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, DutyActionVerdictServiceLogConstant.VERDICT_GIVEN,
                proposalId);
        return storedVerdict;
    }
}
