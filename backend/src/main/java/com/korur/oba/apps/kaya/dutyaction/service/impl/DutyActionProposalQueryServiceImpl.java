package com.korur.oba.apps.kaya.dutyaction.service.impl;

// 1. Framework-level
import org.springframework.data.domain.Limit;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kaya.agentwork.validator.AgentReviewValidator;
import com.korur.oba.apps.kaya.dutyaction.constant.DutyActionProposalConstant;
import com.korur.oba.apps.kaya.dutyaction.constant.service.DutyActionProposalServiceLogConstant;
import com.korur.oba.apps.kaya.dutyaction.dto.projection.UnapprovedDutyActionProjection;
import com.korur.oba.apps.kaya.dutyaction.dto.response.DutyActionReviewResponse;
import com.korur.oba.apps.kaya.dutyaction.entity.DutyActionProposal;
import com.korur.oba.apps.kaya.dutyaction.enums.DutyActionDecision;
import com.korur.oba.apps.kaya.dutyaction.mapper.DutyActionProposalMapper;
import com.korur.oba.apps.kaya.dutyaction.repository.DutyActionProposalRepository;
import com.korur.oba.apps.kaya.dutyaction.service.DutyActionProposalQueryService;
import com.korur.oba.apps.kaya.dutyaction.validator.DutyActionVerdictValidator;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.identity.entity.User;

/**
 * Purpose:
 * Reads a proposed action and the verdict on it for the reviewer agent, shaped by {@link DutyActionProposalMapper},
 * and the unapproved actions of a duty for the brief of a run, as they are stored.
 *
 * Bigger picture:
 * The organization comes from the reviewer agent or the run, never from the request. A read takes no lock, so it never
 * holds up a verdict or a stop of the duty. The logs hold ids and counts only, because the content is untrusted text of
 * an agent.
 *
 * @docType STANDARD
 * @author oba-agent-1
 * @since 2026-12-31
 * @updated 2027-01-01
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class DutyActionProposalQueryServiceImpl implements DutyActionProposalQueryService {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(DutyActionProposalQueryServiceImpl.class);

    private final DutyActionProposalRepository dutyActionProposalRepository;
    private final DutyActionProposalMapper dutyActionProposalMapper;
    private final DutyActionVerdictValidator dutyActionVerdictValidator;
    private final AgentReviewValidator agentReviewValidator;
    private final Clock clock;
    private final LoggingService loggingService;

    @Override
    public DutyActionReviewResponse getProposalForReview(User reviewer, UUID proposalId) {
        // Only the configured reviewer agent may read. Any other caller is refused before anything is read, so it
        // learns nothing of the action.
        agentReviewValidator.ensureReviewerAgent(reviewer);
        // Record which action is asked for. Only now is it certain that the caller is the reviewer agent.
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE,
                DutyActionProposalServiceLogConstant.REVIEWER_AGENT_READING, reviewer.getId(), proposalId);
        // The reviewer reads only actions of its own organization.
        Optional<DutyActionProposal> foundProposal = dutyActionProposalRepository.findByIdAndOrganizationId(proposalId,
                reviewer.getAgentDetail().getOrganizationId());
        // An unknown action and an action of another organization get the same answer.
        DutyActionProposal proposal = dutyActionVerdictValidator.ensureProposalFound(foundProposal, proposalId);
        // Add the notice, the duty, the time of expiry and the verdict, if any, and show hidden characters as markers.
        DutyActionReviewResponse proposalForReview = dutyActionProposalMapper.toReviewResponse(proposal);
        // Record that the reviewer agent got the action.
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE,
                DutyActionProposalServiceLogConstant.REVIEWER_AGENT_READ, reviewer.getId(), proposalId);
        return proposalForReview;
    }

    @Override
    public List<UnapprovedDutyActionProjection> findLatestUnapprovedActions(UUID organizationId, UUID dutyId) {
        // Record whose unapproved actions are asked for.
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE,
                DutyActionProposalServiceLogConstant.UNAPPROVED_ACTIONS_READING, dutyId);
        // A proposal made at this time or earlier has no time left for a verdict. The database keeps microseconds and
        // rounds the rest, so the clock is cut first: rounding up would let an action expire too early.
        Instant expiredUntil = clock.instant().truncatedTo(ChronoUnit.MICROS)
                .minus(DutyActionProposalConstant.VERDICT_WINDOW);
        // Only the newest refused and expired actions are read, and only within the organization.
        List<UnapprovedDutyActionProjection> unapprovedActions = dutyActionProposalRepository
                .findLatestUnapprovedActions(organizationId, dutyId, DutyActionDecision.REFUSED, expiredUntil,
                        Limit.of(DutyActionProposalConstant.MAX_UNAPPROVED_ACTIONS_IN_BRIEF));
        // Record only how many came back, because their texts may repeat what a customer wrote.
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE,
                DutyActionProposalServiceLogConstant.UNAPPROVED_ACTIONS_READ, dutyId, unapprovedActions.size());
        return unapprovedActions;
    }
}
