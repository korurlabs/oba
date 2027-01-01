package com.korur.oba.apps.kaya.dutyaction.mapper;

// 1. Framework-level

// 2. Third-party
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.entry;
import static org.mockito.Mockito.when;

// 3. Java SDK
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kaya.duty.entity.Duty;
import com.korur.oba.apps.kaya.duty.service.DutyQueryService;
import com.korur.oba.apps.kaya.dutyaction.constant.DutyActionProposalConstant;
import com.korur.oba.apps.kaya.dutyaction.dto.response.DutyActionReviewResponse;
import com.korur.oba.apps.kaya.dutyaction.dto.response.embedded.DutyActionReviewDutyResponse;
import com.korur.oba.apps.kaya.dutyaction.dto.response.embedded.DutyActionReviewVerdictResponse;
import com.korur.oba.apps.kaya.dutyaction.entity.DutyActionProposal;
import com.korur.oba.apps.kaya.dutyaction.entity.DutyActionVerdict;
import com.korur.oba.apps.kaya.dutyaction.enums.DutyActionDecision;
import com.korur.oba.apps.kaya.dutyaction.enums.DutyActionKind;
import com.korur.oba.apps.kaya.dutyaction.service.DutyActionVerdictQueryService;
import com.korur.oba.apps.kaya.dutyaction.support.DutyActionProposalFixture;
import com.korur.oba.apps.kaya.dutyaction.support.DutyActionVerdictFixture;

/**
 * Purpose:
 * Proves what the reviewer agent gets of a stored proposal: the notice, every field, the duty of the organization of the
 * proposal, the verdict if there is one, and a visible marker for each hidden character in a text that an agent wrote.
 *
 * Bigger picture:
 * A hidden character can hide or reorder words, so a reviewer that does not see it could judge another action than the
 * one that was proposed. The order of the answer's fields depends on how it is written and is not covered here.
 *
 * @docType STANDARD
 * @author oba-agent-1
 * @since 2026-12-31
 * @updated 2027-01-01
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("Shaping a proposed action for its reviewer")
class DutyActionProposalMapperUnitTest {

    // A right-to-left override, which reorders the words after it, and the marker that shows it.
    private static final String HIDDEN = "\u202E";
    private static final String MARKER = "\u27E8U+202E\u27E9";

    private final UUID organizationId = UUID.randomUUID();
    private final UUID dutyId = UUID.randomUUID();

    @Mock
    private DutyQueryService dutyQueryService;

    @Mock
    private DutyActionVerdictQueryService dutyActionVerdictQueryService;

    @InjectMocks
    private DutyActionProposalMapper dutyActionProposalMapper;

    @Nested
    @DisplayName("Building the answer for the reviewer agent")
    class ToReviewResponse {

        @Test
        @DisplayName("The reviewer gets the notice, the action, its texts, its duty and both times")
        void storedProposal_isShownWithEveryField() {
            // Arrange: a stored proposal of a duty of the organization.
            DutyActionProposal proposal = aProposal(DutyActionProposalFixture.samplePostValues(),
                    DutyActionProposalFixture.REASON, DutyActionProposalFixture.EXPECTATION);
            aDutyOfTheOrganization("Sample duty", "Sample goal");

            // Act: the answer is built.
            DutyActionReviewResponse proposalForReview = dutyActionProposalMapper.toReviewResponse(proposal);

            // Assert: every field is filled from the proposal and its duty.
            assertThat(proposalForReview.notice()).isEqualTo(DutyActionProposalConstant.REVIEW_NOTICE);
            assertThat(proposalForReview.proposalId()).isEqualTo(proposal.getId());
            assertThat(proposalForReview.kind()).isEqualTo(DutyActionKind.SOCIAL_POST_PUBLISH);
            assertThat(proposalForReview.values())
                    .containsExactly(entry("network", "sample-network"), entry("text", "Sample post"));
            assertThat(proposalForReview.reason()).isEqualTo(DutyActionProposalFixture.REASON);
            assertThat(proposalForReview.expectation()).isEqualTo(DutyActionProposalFixture.EXPECTATION);
            assertThat(proposalForReview.duty())
                    .isEqualTo(new DutyActionReviewDutyResponse(dutyId, "Sample duty", "Sample goal"));
            assertThat(proposalForReview.proposedAt()).isEqualTo(Instant.parse("2026-12-31T08:00:00Z"));
            assertThat(proposalForReview.expiresAt()).isEqualTo(Instant.parse("2026-12-31T20:00:00Z"));
        }

        @Test
        @DisplayName("The values are shown in the order in which they are stored")
        void storedValues_keepTheirOrder() {
            // Arrange: names that are stored neither alphabetically nor in hash order.
            Map<String, String> actionValues = new LinkedHashMap<>();
            actionValues.put("text", "Sample post");
            actionValues.put("network", "sample-network");
            actionValues.put("campaign", "sample-campaign");
            DutyActionProposal proposal = aProposal(actionValues, DutyActionProposalFixture.REASON,
                    DutyActionProposalFixture.EXPECTATION);
            aDutyOfTheOrganization("Sample duty", "Sample goal");

            // Act: the answer is built.
            DutyActionReviewResponse proposalForReview = dutyActionProposalMapper.toReviewResponse(proposal);

            // Assert: the order is the stored one.
            assertThat(proposalForReview.values().keySet()).containsExactly("text", "network", "campaign");
        }

        @Test
        @DisplayName("A hidden character in a value, the reason or the expectation shows as its code point")
        void hiddenCharactersInTheTextsOfTheAgent_showAsMarkers() {
            // Arrange: every text that the agent wrote holds a hidden character.
            Map<String, String> actionValues = DutyActionProposalFixture.samplePostValues();
            actionValues.put("text", "Sample " + HIDDEN + "post");
            DutyActionProposal proposal = aProposal(actionValues, "Sample " + HIDDEN + "reason",
                    "Sample " + HIDDEN + "expectation");
            aDutyOfTheOrganization("Sample duty", "Sample goal");

            // Act: the answer is built.
            DutyActionReviewResponse proposalForReview = dutyActionProposalMapper.toReviewResponse(proposal);

            // Assert: each text shows the marker where the character was.
            assertThat(proposalForReview.values()).containsEntry("text", "Sample " + MARKER + "post");
            assertThat(proposalForReview.reason()).isEqualTo("Sample " + MARKER + "reason");
            assertThat(proposalForReview.expectation()).isEqualTo("Sample " + MARKER + "expectation");
        }

        @Test
        @DisplayName("A name that is stored without a value is shown without one")
        void missingValue_staysMissing() {
            // Arrange: the campaign has no value, as a row written with plain SQL can hold it.
            Map<String, String> actionValues = new LinkedHashMap<>();
            actionValues.put("campaign", null);
            DutyActionProposal proposal = aProposal(actionValues, DutyActionProposalFixture.REASON,
                    DutyActionProposalFixture.EXPECTATION);
            aDutyOfTheOrganization("Sample duty", "Sample goal");

            // Act: the answer is built.
            DutyActionReviewResponse proposalForReview = dutyActionProposalMapper.toReviewResponse(proposal);

            // Assert: the name is there, still without a value.
            assertThat(proposalForReview.values()).containsExactly(entry("campaign", null));
        }

        @Test
        @DisplayName("A judged action is shown with the decision, its reason and the time of the verdict")
        void judgedProposal_isShownWithItsVerdict() {
            // Arrange
            // A stored proposal of a duty of the organization.
            DutyActionProposal proposal = aSampleProposal();
            aDutyOfTheOrganization("Sample duty", "Sample goal");
            // The organization has a refusal of this proposal.
            when(dutyActionVerdictQueryService.findVerdict(organizationId, proposal.getId()))
                    .thenReturn(Optional.of(aRefusal(DutyActionVerdictFixture.REASON)));

            // Act: the answer is built.
            DutyActionReviewResponse proposalForReview = dutyActionProposalMapper.toReviewResponse(proposal);

            // Assert: every field of the verdict is shown, and its time is the time at which it was stored.
            assertThat(proposalForReview.verdict()).isEqualTo(new DutyActionReviewVerdictResponse(
                    DutyActionDecision.REFUSED, DutyActionVerdictFixture.REASON,
                    Instant.parse("2026-12-31T09:30:00Z")));
        }

        @Test
        @DisplayName("A hidden character in the reason of the verdict shows as its code point")
        void hiddenCharacterInTheReasonOfTheVerdict_showsAsMarker() {
            // Arrange
            // A stored proposal of a duty of the organization.
            DutyActionProposal proposal = aSampleProposal();
            aDutyOfTheOrganization("Sample duty", "Sample goal");
            // The reason of its verdict holds a hidden character.
            when(dutyActionVerdictQueryService.findVerdict(organizationId, proposal.getId()))
                    .thenReturn(Optional.of(aRefusal("Sample " + HIDDEN + "verdict")));

            // Act: the answer is built.
            DutyActionReviewResponse proposalForReview = dutyActionProposalMapper.toReviewResponse(proposal);

            // Assert: the reason shows the marker where the character was.
            assertThat(proposalForReview.verdict().reason()).isEqualTo("Sample " + MARKER + "verdict");
        }

        @Test
        @DisplayName("An action that is not judged is shown without a verdict")
        void proposalWithoutVerdict_isShownWithoutOne() {
            // Arrange
            // A stored proposal of a duty of the organization.
            DutyActionProposal proposal = aSampleProposal();
            aDutyOfTheOrganization("Sample duty", "Sample goal");
            // The organization has no verdict on it.
            when(dutyActionVerdictQueryService.findVerdict(organizationId, proposal.getId()))
                    .thenReturn(Optional.empty());

            // Act: the answer is built.
            DutyActionReviewResponse proposalForReview = dutyActionProposalMapper.toReviewResponse(proposal);

            // Assert: the verdict is missing and no default takes its place.
            assertThat(proposalForReview.verdict()).isNull();
        }
    }

    // A proposal of a social media post for the duty, stored at a fixed time.
    private DutyActionProposal aProposal(Map<String, String> actionValues, String reason, String expectation) {
        return DutyActionProposal.builder().id(UUID.randomUUID()).organizationId(organizationId).dutyId(dutyId)
                .kind(DutyActionKind.SOCIAL_POST_PUBLISH).actionValues(actionValues).reason(reason).expectation(expectation)
                .createdAt(Instant.parse("2026-12-31T08:00:00Z")).build();
    }

    // A proposal with the sample values and texts, for a test that is not about them.
    private DutyActionProposal aSampleProposal() {
        return aProposal(DutyActionProposalFixture.samplePostValues(), DutyActionProposalFixture.REASON,
                DutyActionProposalFixture.EXPECTATION);
    }

    // A refusal with the given reason, stored at a fixed time after the proposal.
    private DutyActionVerdict aRefusal(String reason) {
        return DutyActionVerdict.builder().decision(DutyActionDecision.REFUSED).reason(reason)
                .createdAt(Instant.parse("2026-12-31T09:30:00Z")).build();
    }

    // The duty is found only within the organization of the proposal.
    private void aDutyOfTheOrganization(String name, String goal) {
        Duty duty = Duty.builder().id(dutyId).organizationId(organizationId).name(name).goal(goal).build();
        when(dutyQueryService.getEntityById(organizationId, dutyId)).thenReturn(duty);
    }
}
