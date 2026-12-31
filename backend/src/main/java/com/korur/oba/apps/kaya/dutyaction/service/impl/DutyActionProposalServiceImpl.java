package com.korur.oba.apps.kaya.dutyaction.service.impl;

// 1. Framework-level
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

// 2. Third-party
import lombok.RequiredArgsConstructor;
import tools.jackson.databind.JsonNode;

// 3. Java SDK
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kaya.agentwork.entity.AgentRun;
import com.korur.oba.apps.kaya.agentwork.service.AgentRunQueryService;
import com.korur.oba.apps.kaya.dutyaction.constant.service.DutyActionProposalServiceLogConstant;
import com.korur.oba.apps.kaya.dutyaction.dto.internal.DutyActionProposalInternal;
import com.korur.oba.apps.kaya.dutyaction.dto.request.DutyActionProposalRequest;
import com.korur.oba.apps.kaya.dutyaction.entity.DutyActionProposal;
import com.korur.oba.apps.kaya.dutyaction.enums.DutyActionKind;
import com.korur.oba.apps.kaya.dutyaction.repository.DutyActionProposalRepository;
import com.korur.oba.apps.kaya.dutyaction.service.DutyActionProposalService;
import com.korur.oba.apps.kaya.dutyaction.util.DutyActionFingerprintUtil;
import com.korur.oba.apps.kaya.dutyaction.validator.DutyActionProposalValidator;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.identity.entity.User;

/**
 * Purpose:
 * Stores a proposed action while the duty and the run it belongs to are locked through {@link AgentRunQueryService}.
 *
 * Bigger picture:
 * All proposals for one duty wait for the same lock, so they run one after the other and each sees the one before. The
 * unique key on the duty and the fingerprint is only the last safeguard, so its violation is not translated here. The
 * logs hold ids and counts only, because a proposal may repeat what a customer wrote.
 *
 * @docType STANDARD
 * @author oba-agent-1
 * @since 2026-12-31
 * @updated 2026-12-31
 */
@Service
@RequiredArgsConstructor
public class DutyActionProposalServiceImpl implements DutyActionProposalService {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(DutyActionProposalServiceImpl.class);

    private final DutyActionProposalRepository dutyActionProposalRepository;
    private final DutyActionProposalValidator dutyActionProposalValidator;
    private final AgentRunQueryService agentRunQueryService;
    private final LoggingService loggingService;

    @Override
    @Transactional
    public DutyActionProposal proposeAction(User agent, UUID runId, DutyActionProposalRequest request) {
        // Record which run wants to propose an action, to explain a call that waits for the lock.
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, DutyActionProposalServiceLogConstant.ACTION_PROPOSING,
                runId);
        // Only an action from the list may be proposed.
        DutyActionKind kind = dutyActionProposalValidator.ensureKindOnTheList(runId, request.kind());
        // Every value must be a text already, so that nothing is turned into one.
        dutyActionProposalValidator.ensureValuesAreTexts(runId, request.values());
        // Take the texts out of the JSON, exactly as the agent wrote them.
        Map<String, String> actionValues = buildActionValues(runId, request.values());
        // Refuse content that can not be stored as written before anything is locked.
        dutyActionProposalValidator.ensureContentStorable(runId, new DutyActionProposalInternal(request.kind(),
                actionValues, request.reason(), request.expectation()));
        // Refuse values that break the fixed rules of the kind, so the agent can correct them in the same run.
        dutyActionProposalValidator.ensureRulesOfKindKept(runId, kind, actionValues);
        // Only the agent's own running duty run may propose. Its duty and the run stay as they are until the proposal
        // is stored.
        AgentRun lockedRun = agentRunQueryService.lockRunningDutyRun(agent, runId);
        // The same kind and values give the same fingerprint, whatever the reason says.
        String fingerprint = DutyActionFingerprintUtil.fingerprint(kind, actionValues);
        // Look only after the lock: another run of this duty may have just proposed the same action.
        boolean alreadyProposed = dutyActionProposalRepository.existsByDutyIdAndFingerprint(lockedRun.getDutyId(),
                fingerprint);
        // Refuse a repeat before the room is checked, so a full run learns that its action is already on record.
        dutyActionProposalValidator.ensureActionNotProposedYet(lockedRun.getId(), lockedRun.getDutyId(),
                alreadyProposed);
        // Count only after the lock too, because another call of this run may have just taken the last place.
        long proposalsOfTheRun = dutyActionProposalRepository.countByRunId(lockedRun.getId());
        // Refuse a run that already proposed as many actions as one run may.
        dutyActionProposalValidator.ensureRunHasRoomForProposal(lockedRun.getId(), proposalsOfTheRun);
        // The locked run says whose proposal this is, and the content stays exactly as the agent wrote it.
        DutyActionProposal newProposal = DutyActionProposal.builder()
                .organizationId(lockedRun.getOrganizationId())
                .dutyId(lockedRun.getDutyId())
                .runId(lockedRun.getId())
                .kind(kind)
                .actionValues(actionValues)
                .reason(request.reason())
                .expectation(request.expectation())
                .fingerprint(fingerprint)
                .build();
        // Write the proposal now, so it comes back with its id and time, and a refusal by the database shows up here.
        DutyActionProposal storedProposal = dutyActionProposalRepository.saveAndFlush(newProposal);
        // Record the new proposal as a business event, by its ids only.
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, DutyActionProposalServiceLogConstant.PROPOSAL_STORED,
                storedProposal.getId(), storedProposal.getDutyId(), storedProposal.getRunId());
        // Record that the call is done.
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, DutyActionProposalServiceLogConstant.ACTION_PROPOSED,
                runId);
        return storedProposal;
    }

    // The values of the action as a text for each name, in the order in which the agent sent them.
    private Map<String, String> buildActionValues(UUID runId, JsonNode checkedValues) {
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, DutyActionProposalServiceLogConstant.VALUES_COPYING,
                runId);
        Map<String, String> actionValues = new LinkedHashMap<>();
        // Take over every value under its own name.
        for (Map.Entry<String, JsonNode> value : checkedValues.properties()) {
            // Anything but a text would become null here, which the check of the content refuses.
            actionValues.put(value.getKey(), value.getValue().stringValue(null));
        }
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, DutyActionProposalServiceLogConstant.VALUES_COPIED, runId,
                actionValues.size());
        return actionValues;
    }
}
