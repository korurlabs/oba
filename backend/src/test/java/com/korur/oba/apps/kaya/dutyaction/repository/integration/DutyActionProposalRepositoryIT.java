package com.korur.oba.apps.kaya.dutyaction.repository.integration;

// 1. Framework-level
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.Limit;

// 2. Third-party
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Named;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.MethodSource;

import static org.assertj.core.api.Assertions.assertThat;

// 3. Java SDK
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kaya.agentwork.enums.AgentRunState;
import com.korur.oba.apps.kaya.duty.support.DutyFixture;
import com.korur.oba.apps.kaya.dutyaction.dto.projection.UnapprovedDutyActionProjection;
import com.korur.oba.apps.kaya.dutyaction.enums.DutyActionDecision;
import com.korur.oba.apps.kaya.dutyaction.enums.DutyActionKind;
import com.korur.oba.apps.kaya.dutyaction.repository.DutyActionProposalRepository;
import com.korur.oba.apps.kaya.dutyaction.support.DutyActionProposalFixture;
import com.korur.oba.apps.kaya.dutyaction.support.DutyActionVerdictFixture;
import com.korur.oba.support.ObaIntegrationTest;

/**
 * Purpose:
 * Proves on PostgreSQL which proposed actions of a duty count as not approved, what is read of each, in which order
 * they come back and how many at most.
 *
 * Bigger picture:
 * The conditions, the order and the bound are part of the query, and the values of an action are stored as JSON, so
 * only a real database can prove them. Proposals and verdicts are stored by plain SQL, because the limit of the time
 * for a verdict needs proposals of a chosen time.
 *
 * @docType STANDARD
 * @author oba-agent-1
 * @since 2027-01-01
 * @updated 2027-01-01
 */
class DutyActionProposalRepositoryIT extends ObaIntegrationTest {

    // A proposal without a verdict that was made at this time or earlier is expired. The time uses every digit that
    // PostgreSQL stores.
    private static final Instant EXPIRED_UNTIL = Instant.parse("2026-12-01T09:00:00.123456Z");
    private static final Limit LIMIT = Limit.of(20);

    @Autowired
    private DutyActionProposalRepository dutyActionProposalRepository;

    private UUID organizationId;
    private UUID agentUserId;
    private UUID personId;
    private UUID reviewerId;
    private UUID dutyId;
    private UUID runId;

    @BeforeEach
    void setUp() {
        organizationId = createOrganization().getId();
        agentUserId = createUser().getId();
        personId = createUser().getId();
        reviewerId = createUser().getId();
        dutyId = DutyFixture.insertDuty(jdbcTemplate, organizationId, agentUserId, personId);
        runId = aRunOf(dutyId);
    }

    // A stored run of the given duty.
    private UUID aRunOf(UUID dutyOfTheRun) {
        return DutyFixture.insertRun(jdbcTemplate, organizationId, dutyOfTheRun, agentUserId, personId,
                AgentRunState.QUEUED);
    }

    // The columns of a sample proposal of the duty. Its own fingerprint makes it another action than every other one.
    private Map<String, Object> proposalColumns() {
        Map<String, Object> columns = DutyActionProposalFixture.sampleColumns(organizationId, dutyId, runId);
        columns.put("fingerprint", UUID.randomUUID().toString());
        return columns;
    }

    // A stored proposal with these columns that was made at the given time.
    private UUID aProposalMadeAt(Instant proposedAt, Map<String, Object> columns) {
        UUID proposalId = DutyActionProposalFixture.insertProposal(jdbcTemplate, columns);
        jdbcTemplate.update("UPDATE kaya.duty_action_proposals SET created_at = ? WHERE id = ?",
                proposedAt.atOffset(ZoneOffset.UTC), proposalId);
        return proposalId;
    }

    // A stored verdict of the reviewer on the proposal. It names the given organization.
    private UUID aVerdictOn(UUID proposalId, DutyActionDecision decision, UUID verdictOrganizationId) {
        Map<String, Object> columns = DutyActionVerdictFixture.sampleColumns(verdictOrganizationId, proposalId,
                reviewerId);
        columns.put("decision", decision.name());
        return DutyActionVerdictFixture.insertVerdict(jdbcTemplate, columns);
    }

    // A proposal of the duty that was made at the given time and then refused.
    private UUID aRefusedProposalMadeAt(Instant proposedAt) {
        UUID proposalId = aProposalMadeAt(proposedAt, proposalColumns());
        aVerdictOn(proposalId, DutyActionDecision.REFUSED, organizationId);
        return proposalId;
    }

    @Nested
    @DisplayName("Finding the latest actions of a duty that were not approved")
    class FindLatestUnapprovedActions {

        @Test
        @DisplayName("A refused action comes back with what was proposed, why, and why and when it was refused")
        void refusedAction_comesBackWithItsValuesAndItsRefusal() {
            // Arrange
            // A run proposed a post with two values, and its time for a verdict is not over.
            Instant proposedAt = EXPIRED_UNTIL.plus(1, ChronoUnit.HOURS);
            Map<String, Object> columns = proposalColumns();
            columns.put("kind", DutyActionKind.SOCIAL_POST_PUBLISH.name());
            columns.put("action_values", "{\"network\": \"sample-network\", \"text\": \"Sample post\"}");
            UUID proposalId = aProposalMadeAt(proposedAt, columns);
            // The reviewer refused it half an hour later.
            Instant decidedAt = proposedAt.plus(30, ChronoUnit.MINUTES);
            UUID verdictId = aVerdictOn(proposalId, DutyActionDecision.REFUSED, organizationId);
            jdbcTemplate.update("UPDATE kaya.duty_action_verdicts SET created_at = ? WHERE id = ?",
                    decidedAt.atOffset(ZoneOffset.UTC), verdictId);

            // Act: the unapproved actions of the duty are read
            List<UnapprovedDutyActionProjection> unapprovedActions = dutyActionProposalRepository
                    .findLatestUnapprovedActions(organizationId, dutyId, DutyActionDecision.REFUSED, EXPIRED_UNTIL,
                            LIMIT);

            // Assert: the action comes back with all that is known about it, its values as texts by name
            assertThat(unapprovedActions).hasSize(1);
            UnapprovedDutyActionProjection refusedAction = unapprovedActions.getFirst();
            assertThat(refusedAction.getProposalId()).isEqualTo(proposalId);
            assertThat(refusedAction.getProposedAt()).isEqualTo(proposedAt);
            assertThat(refusedAction.getKind()).isEqualTo(DutyActionKind.SOCIAL_POST_PUBLISH);
            assertThat(refusedAction.getActionValues()).isEqualTo(DutyActionProposalFixture.samplePostValues());
            assertThat(refusedAction.getReason()).isEqualTo(DutyActionProposalFixture.REASON);
            assertThat(refusedAction.getRefusalReason()).isEqualTo(DutyActionVerdictFixture.REASON);
            assertThat(refusedAction.getDecidedAt()).isEqualTo(decidedAt);
        }

        @Test
        @DisplayName("An action without a verdict has expired exactly at the limit, and no refusal comes with it")
        void actionWithoutVerdictMadeExactlyAtTheLimit_comesBackWithoutARefusal() {
            // Arrange: the time for a verdict on the action ends at this very moment
            UUID proposalId = aProposalMadeAt(EXPIRED_UNTIL, proposalColumns());

            // Act: the unapproved actions of the duty are read
            List<UnapprovedDutyActionProjection> unapprovedActions = dutyActionProposalRepository
                    .findLatestUnapprovedActions(organizationId, dutyId, DutyActionDecision.REFUSED, EXPIRED_UNTIL,
                            LIMIT);

            // Assert: the action comes back, without a reason or a time of a refusal
            assertThat(unapprovedActions).hasSize(1);
            UnapprovedDutyActionProjection expiredAction = unapprovedActions.getFirst();
            assertThat(expiredAction.getProposalId()).isEqualTo(proposalId);
            assertThat(expiredAction.getProposedAt()).isEqualTo(EXPIRED_UNTIL);
            assertThat(expiredAction.getRefusalReason()).isNull();
            assertThat(expiredAction.getDecidedAt()).isNull();
        }

        static List<Arguments> timesOfActionsThatStillWait() {
            return List.of(
                    Arguments.of(Named.of("one moment before its limit", EXPIRED_UNTIL.plus(1, ChronoUnit.MICROS))),
                    Arguments.of(Named.of("long before its limit", EXPIRED_UNTIL.plus(11, ChronoUnit.HOURS))));
        }

        @ParameterizedTest(name = "{0}")
        @MethodSource("timesOfActionsThatStillWait")
        @DisplayName("An action that still waits for a verdict is left out")
        void waitingAction_isLeftOut(Instant proposedAt) {
            // Arrange: a verdict on the action can still be given
            aProposalMadeAt(proposedAt, proposalColumns());

            // Act: the unapproved actions of the duty are read
            List<UnapprovedDutyActionProjection> unapprovedActions = dutyActionProposalRepository
                    .findLatestUnapprovedActions(organizationId, dutyId, DutyActionDecision.REFUSED, EXPIRED_UNTIL,
                            LIMIT);

            // Assert: the action does not come back
            assertThat(unapprovedActions).isEmpty();
        }

        static List<Arguments> timesOfApprovedActions() {
            return List.of(
                    Arguments.of(Named.of("its time for a verdict is over", EXPIRED_UNTIL.minus(1, ChronoUnit.HOURS))),
                    Arguments.of(Named.of("its time for a verdict is not over",
                            EXPIRED_UNTIL.plus(1, ChronoUnit.HOURS))));
        }

        @ParameterizedTest(name = "{0}")
        @MethodSource("timesOfApprovedActions")
        @DisplayName("An approved action is left out, whenever it was proposed")
        void approvedAction_isLeftOut(Instant proposedAt) {
            // Arrange: the reviewer approved the action
            UUID proposalId = aProposalMadeAt(proposedAt, proposalColumns());
            aVerdictOn(proposalId, DutyActionDecision.APPROVED, organizationId);

            // Act: the unapproved actions of the duty are read
            List<UnapprovedDutyActionProjection> unapprovedActions = dutyActionProposalRepository
                    .findLatestUnapprovedActions(organizationId, dutyId, DutyActionDecision.REFUSED, EXPIRED_UNTIL,
                            LIMIT);

            // Assert: the action does not come back
            assertThat(unapprovedActions).isEmpty();
        }

        @ParameterizedTest
        @EnumSource(DutyActionDecision.class)
        @DisplayName("An action whose verdict names another organization is neither shown as refused nor as expired")
        void verdictOfAnotherOrganization_keepsTheActionOut(DutyActionDecision decision) {
            // Arrange: the action is old enough to expire, and its verdict names another organization
            UUID proposalId = aProposalMadeAt(EXPIRED_UNTIL.minus(1, ChronoUnit.HOURS), proposalColumns());
            aVerdictOn(proposalId, decision, createOrganization().getId());

            // Act: the unapproved actions of the duty are read
            List<UnapprovedDutyActionProjection> unapprovedActions = dutyActionProposalRepository
                    .findLatestUnapprovedActions(organizationId, dutyId, DutyActionDecision.REFUSED, EXPIRED_UNTIL,
                            LIMIT);

            // Assert: the action does not come back
            assertThat(unapprovedActions).isEmpty();
        }

        @Test
        @DisplayName("Of 21 unapproved actions the newest 20 come back, and approved and waiting ones take no place")
        void twentyOneUnapprovedActions_giveTheNewestTwenty() {
            // Arrange
            // The oldest unapproved action of the duty.
            aProposalMadeAt(EXPIRED_UNTIL.minus(30, ChronoUnit.MINUTES), proposalColumns());
            // Ten refused and ten expired actions in turn, each a minute newer than the one before, newest first.
            List<UUID> newestTwentyActions = new ArrayList<>();
            for (int minutesBefore = 20; minutesBefore > 0; minutesBefore -= 2) {
                newestTwentyActions.addFirst(
                        aRefusedProposalMadeAt(EXPIRED_UNTIL.minus(minutesBefore, ChronoUnit.MINUTES)));
                newestTwentyActions.addFirst(aProposalMadeAt(
                        EXPIRED_UNTIL.minus(minutesBefore - 1, ChronoUnit.MINUTES), proposalColumns()));
            }
            // A waiting and an approved action, both newer than all of these.
            aProposalMadeAt(EXPIRED_UNTIL.plus(1, ChronoUnit.HOURS), proposalColumns());
            UUID approvedProposalId = aProposalMadeAt(EXPIRED_UNTIL.plus(2, ChronoUnit.HOURS), proposalColumns());
            aVerdictOn(approvedProposalId, DutyActionDecision.APPROVED, organizationId);

            // Act: at most twenty unapproved actions of the duty are read
            List<UnapprovedDutyActionProjection> unapprovedActions = dutyActionProposalRepository
                    .findLatestUnapprovedActions(organizationId, dutyId, DutyActionDecision.REFUSED, EXPIRED_UNTIL,
                            LIMIT);

            // Assert: exactly the newest twenty unapproved actions come back, newest first
            assertThat(unapprovedActions).extracting(UnapprovedDutyActionProjection::getProposalId)
                    .containsExactlyElementsOf(newestTwentyActions);
        }

        @Test
        @DisplayName("Refused and expired actions come back together, newest proposal first")
        void refusedAndExpiredActions_comeBackNewestProposalFirst() {
            // Arrange: two refused and two expired actions, stored in another order than they were proposed
            UUID secondNewest = aProposalMadeAt(EXPIRED_UNTIL.minus(1, ChronoUnit.HOURS), proposalColumns());
            UUID oldest = aProposalMadeAt(EXPIRED_UNTIL.minus(3, ChronoUnit.HOURS), proposalColumns());
            UUID newest = aRefusedProposalMadeAt(EXPIRED_UNTIL.plus(1, ChronoUnit.HOURS));
            UUID secondOldest = aRefusedProposalMadeAt(EXPIRED_UNTIL.minus(2, ChronoUnit.HOURS));

            // Act: the unapproved actions of the duty are read
            List<UnapprovedDutyActionProjection> unapprovedActions = dutyActionProposalRepository
                    .findLatestUnapprovedActions(organizationId, dutyId, DutyActionDecision.REFUSED, EXPIRED_UNTIL,
                            LIMIT);

            // Assert: the time of the proposal alone decides the order
            assertThat(unapprovedActions).extracting(UnapprovedDutyActionProjection::getProposalId)
                    .containsExactly(newest, secondNewest, secondOldest, oldest);
        }

        @Test
        @DisplayName("Actions proposed at the same time come back ordered by id, descending")
        void actionsOfTheSameTime_comeBackByIdDescending() {
            // Arrange
            // Ten actions of the same time, so stored order and id order hardly ever agree by chance.
            List<UUID> actionsByIdDescending = new ArrayList<>();
            for (int actionNumber = 1; actionNumber <= 10; actionNumber++) {
                actionsByIdDescending.add(aProposalMadeAt(EXPIRED_UNTIL, proposalColumns()));
            }
            // PostgreSQL orders ids as their text reads, while Java compares them as signed numbers.
            actionsByIdDescending.sort(Comparator.comparing(UUID::toString).reversed());

            // Act: the unapproved actions of the duty are read
            List<UnapprovedDutyActionProjection> unapprovedActions = dutyActionProposalRepository
                    .findLatestUnapprovedActions(organizationId, dutyId, DutyActionDecision.REFUSED, EXPIRED_UNTIL,
                            LIMIT);

            // Assert: the action with the highest id comes first
            assertThat(unapprovedActions).extracting(UnapprovedDutyActionProjection::getProposalId)
                    .containsExactlyElementsOf(actionsByIdDescending);
        }

        @Test
        @DisplayName("Actions of another duty of the same organization are left out")
        void actionOfAnotherDuty_isLeftOut() {
            // Arrange
            // The duty has one refused action.
            UUID actionOfTheDuty = aRefusedProposalMadeAt(EXPIRED_UNTIL);
            // Another duty of the organization has an expired action, proposed by its own run.
            UUID otherDutyId = DutyFixture.insertDuty(jdbcTemplate, organizationId, agentUserId, personId);
            aProposalMadeAt(EXPIRED_UNTIL, DutyActionProposalFixture.sampleColumns(organizationId, otherDutyId,
                    aRunOf(otherDutyId)));

            // Act: the unapproved actions of the first duty are read
            List<UnapprovedDutyActionProjection> unapprovedActions = dutyActionProposalRepository
                    .findLatestUnapprovedActions(organizationId, dutyId, DutyActionDecision.REFUSED, EXPIRED_UNTIL,
                            LIMIT);

            // Assert: only the action of the first duty comes back
            assertThat(unapprovedActions).extracting(UnapprovedDutyActionProjection::getProposalId)
                    .containsExactly(actionOfTheDuty);
        }

        @Test
        @DisplayName("Another organization gets no action for the same duty")
        void dutyOfAnotherOrganization_givesNoAction() {
            // Arrange: the duty has a refused and an expired action, and there is a second organization
            aRefusedProposalMadeAt(EXPIRED_UNTIL);
            aProposalMadeAt(EXPIRED_UNTIL, proposalColumns());
            UUID otherOrganizationId = createOrganization().getId();

            // Act: the second organization reads the unapproved actions of the same duty
            List<UnapprovedDutyActionProjection> unapprovedActions = dutyActionProposalRepository
                    .findLatestUnapprovedActions(otherOrganizationId, dutyId, DutyActionDecision.REFUSED,
                            EXPIRED_UNTIL, LIMIT);

            // Assert: it gets nothing
            assertThat(unapprovedActions).isEmpty();
        }

        @Test
        @DisplayName("A duty without proposals gives an empty list")
        void dutyWithoutProposals_givesNoAction() {
            // Act: the unapproved actions are read before any run proposed one
            List<UnapprovedDutyActionProjection> unapprovedActions = dutyActionProposalRepository
                    .findLatestUnapprovedActions(organizationId, dutyId, DutyActionDecision.REFUSED, EXPIRED_UNTIL,
                            LIMIT);

            // Assert: nothing comes back, and the read is not refused
            assertThat(unapprovedActions).isEmpty();
        }
    }
}
