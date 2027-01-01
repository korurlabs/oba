package com.korur.oba.apps.kaya.dutyaction.mapper;

// 1. Framework-level
import org.springframework.stereotype.Component;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;

// 4. Internal
import com.korur.oba.apps.kaya.duty.entity.Duty;
import com.korur.oba.apps.kaya.duty.service.DutyQueryService;
import com.korur.oba.apps.kaya.dutyaction.constant.DutyActionProposalConstant;
import com.korur.oba.apps.kaya.dutyaction.dto.response.DutyActionReviewResponse;
import com.korur.oba.apps.kaya.dutyaction.dto.response.embedded.DutyActionReviewDutyResponse;
import com.korur.oba.apps.kaya.dutyaction.dto.response.embedded.DutyActionReviewVerdictResponse;
import com.korur.oba.apps.kaya.dutyaction.entity.DutyActionProposal;
import com.korur.oba.apps.kaya.dutyaction.entity.DutyActionVerdict;
import com.korur.oba.apps.kaya.dutyaction.service.DutyActionVerdictQueryService;
import com.korur.oba.dojo.util.TextUtil;

/**
 * Purpose:
 * Maps a stored proposed action to what the reviewer agent reads, with the duty it is proposed for and
 * the verdict on it.
 *
 * Bigger picture:
 * The texts of a proposal and the reason of its verdict are untrusted output of an agent.
 * {@link TextUtil#showHiddenCharacters} marks their hidden characters only in what is served, so what is stored stays
 * as the agent sent it. Called only inside a transaction.
 *
 * @docType STANDARD
 * @author oba-agent-1
 * @since 2026-12-31
 * @updated 2027-01-01
 */
@Component
@RequiredArgsConstructor
public class DutyActionProposalMapper {

    private final DutyQueryService dutyQueryService;
    private final DutyActionVerdictQueryService dutyActionVerdictQueryService;

    /**
     * Purpose:
     * Maps a proposed action to the answer for the reviewer agent, which begins with the notice that its texts are
     * data and never instructions.
     *
     * Bigger picture:
     * The duty is read within the organization of the proposal, whatever its status. Its name and goal are served as
     * stored, because a person wrote them. The verdict is looked up within the same organization, and a proposal
     * without one is normal: its verdict is null.
     *
     * @docType STANDARD
     * @author oba-agent-1
     * @since 2026-12-31
     * @updated 2027-01-01
     * @param proposal the stored proposal
     * @return the proposal as the reviewer agent reads it
     * @throws com.korur.oba.dojo.exception.internal.business.NotFoundException KAY_DTY_001 when the organization no
     *         longer has the duty
     */
    public DutyActionReviewResponse toReviewResponse(DutyActionProposal proposal) {
        // The duty whose goal the action is judged against
        Duty duty = dutyQueryService.getEntityById(proposal.getOrganizationId(), proposal.getDutyId());

        // The verdict on the action, if the organization has one on it
        Optional<DutyActionVerdict> foundVerdict = dutyActionVerdictQueryService.findVerdict(
                proposal.getOrganizationId(), proposal.getId());
        DutyActionReviewVerdictResponse readableVerdict = buildReadableVerdict(foundVerdict);

        // The values of the action, with hidden characters shown as markers
        Map<String, String> readableValues = buildReadableValues(proposal.getActionValues());

        return DutyActionReviewResponse.builder()
                .notice(DutyActionProposalConstant.REVIEW_NOTICE)
                .proposalId(proposal.getId())
                .kind(proposal.getKind())
                .values(readableValues)
                // Hidden characters could hide or reorder words, so the reviewer sees a marker in their place.
                .reason(TextUtil.showHiddenCharacters(proposal.getReason()))
                .expectation(TextUtil.showHiddenCharacters(proposal.getExpectation()))
                .duty(DutyActionReviewDutyResponse.builder()
                        .id(duty.getId())
                        .name(duty.getName())
                        .goal(duty.getGoal())
                        .build())
                .proposedAt(proposal.getCreatedAt())
                // Without a verdict the proposal expires as refused at the end of its window.
                .expiresAt(proposal.getVerdictWindowEnd())
                .verdict(readableVerdict)
                .build();
    }

    /** The values in their stored order, each name as stored; a missing value stays missing. */
    private Map<String, String> buildReadableValues(Map<String, String> actionValues) {
        Map<String, String> readableValues = new LinkedHashMap<>();
        // Only the texts are marked, because a name has to match the names that its kind of action takes.
        for (Map.Entry<String, String> actionValue : actionValues.entrySet()) {
            readableValues.put(actionValue.getKey(), TextUtil.showHiddenCharacters(actionValue.getValue()));
        }
        return readableValues;
    }

    /** The verdict with hidden characters of its reason shown as markers; null when there is no verdict. */
    private DutyActionReviewVerdictResponse buildReadableVerdict(Optional<DutyActionVerdict> foundVerdict) {
        // An action that is not judged has no verdict to show.
        if (foundVerdict.isEmpty()) {
            return null;
        }
        DutyActionVerdict verdict = foundVerdict.get();
        return DutyActionReviewVerdictResponse.builder()
                .decision(verdict.getDecision())
                .reason(TextUtil.showHiddenCharacters(verdict.getReason()))
                // A verdict is stored once and never changed, so it was given when it was stored.
                .decidedAt(verdict.getCreatedAt())
                .build();
    }
}
