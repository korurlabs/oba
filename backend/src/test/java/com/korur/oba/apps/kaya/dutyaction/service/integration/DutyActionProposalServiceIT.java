package com.korur.oba.apps.kaya.dutyaction.service.integration;

// 1. Framework-level
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.support.TransactionTemplate;

// 2. Third-party
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Named;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import tools.jackson.databind.ObjectMapper;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

// 3. Java SDK
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kaya.agentwork.enums.AgentRunState;
import com.korur.oba.apps.kaya.agentwork.service.AgentRunQueryService;
import com.korur.oba.apps.kaya.agentwork.support.AbstractAgentRunIT;
import com.korur.oba.apps.kaya.dutyaction.dto.request.DutyActionProposalRequest;
import com.korur.oba.apps.kaya.dutyaction.entity.DutyActionProposal;
import com.korur.oba.apps.kaya.dutyaction.enums.DutyActionDecision;
import com.korur.oba.apps.kaya.dutyaction.enums.DutyActionKind;
import com.korur.oba.apps.kaya.dutyaction.repository.DutyActionProposalRepository;
import com.korur.oba.apps.kaya.dutyaction.repository.DutyActionVerdictRepository;
import com.korur.oba.apps.kaya.dutyaction.service.impl.DutyActionProposalServiceImpl;
import com.korur.oba.apps.kaya.dutyaction.support.DutyActionProposalFixture;
import com.korur.oba.apps.kaya.dutyaction.support.DutyActionVerdictFixture;
import com.korur.oba.apps.kaya.dutyaction.util.DutyActionFingerprintUtil;
import com.korur.oba.apps.kaya.dutyaction.validator.DutyActionProposalValidator;
import com.korur.oba.dojo.exception.internal.business.ConflictException;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.identity.entity.User;

/**
 * Purpose:
 * Proves on PostgreSQL when a duty may propose an action again: which stored attempt and verdict decide, from which
 * moment on, and for which run.
 *
 * Bigger picture:
 * The waits end at an exact moment, so the service is built with a fixed clock and the earlier attempts get their
 * times from that same moment. Every attempt is older than its verdict, so a wait counted from the wrong one shows.
 *
 * @docType STANDARD
 * @author oba-agent-1
 * @since 2027-01-01
 * @updated 2027-01-01
 */
@DisplayName("Proposing an action of a duty again on PostgreSQL")
class DutyActionProposalServiceIT extends AbstractAgentRunIT {

    // Whole microseconds, which PostgreSQL stores without rounding.
    private static final Instant NOW = Instant.parse("2026-11-20T10:00:00.123456Z");
    private static final Duration MICROSECOND = Duration.ofNanos(1_000);
    private static final Duration WINDOW = Duration.ofHours(12);
    private static final Duration WAIT = Duration.ofDays(7);
    private static final Duration BEFORE_VERDICT = Duration.ofHours(6);

    @Autowired
    private DutyActionProposalRepository dutyActionProposalRepository;

    @Autowired
    private DutyActionVerdictRepository dutyActionVerdictRepository;

    @Autowired
    private DutyActionProposalValidator dutyActionProposalValidator;

    @Autowired
    private AgentRunQueryService agentRunQueryService;

    @Autowired
    private LoggingService loggingService;

    private DutyActionProposalServiceImpl service;
    private String agentId;
    private User agent;
    private UUID organizationId;
    private UUID dutyId;
    private UUID runId;

    // An earlier attempt by how long ago it was made and, when it was judged, how and how long ago.
    private record EarlierAttempt(Duration age, DutyActionDecision decision, Duration verdictAge) {

        private static EarlierAttempt unjudged(Duration age) {
            return new EarlierAttempt(age, null, null);
        }

        private static EarlierAttempt judged(DutyActionDecision decision, Duration verdictAge) {
            return new EarlierAttempt(verdictAge.plus(BEFORE_VERDICT), decision, verdictAge);
        }
    }

    @BeforeEach
    void setUpRunningDutyRun() throws Exception {
        service = new DutyActionProposalServiceImpl(dutyActionProposalRepository, dutyActionVerdictRepository,
                dutyActionProposalValidator, agentRunQueryService, Clock.fixed(NOW, ZoneOffset.UTC), loggingService);
        agentId = fireableAgent();
        agent = userRepository.findById(UUID.fromString(agentId)).orElseThrow();
        organizationId = tenant.organization().getId();
        dutyId = insertActiveDuty(agentId);
        runId = UUID.fromString(insertDutyRun(dutyId, agentId, AgentRunState.RUNNING));
    }

    // A run of the duty that has ended, since only one run of a duty may be open.
    private UUID anEarlierRun() {
        return UUID.fromString(insertDutyRun(dutyId, agentId, AgentRunState.SUCCEEDED));
    }

    // Stores the attempt of the given run at the sample action, with its verdict when it has one.
    private void store(UUID attemptRunId, int attempt, EarlierAttempt earlier) {
        Map<String, Object> columns = DutyActionProposalFixture.sampleColumns(organizationId, dutyId, attemptRunId);
        columns.put("fingerprint", DutyActionFingerprintUtil.fingerprint(DutyActionKind.ADS_CAMPAIGN_PAUSE,
                DutyActionProposalFixture.sampleValues()));
        UUID proposalId = DutyActionProposalFixture.insertAttempt(jdbcTemplate, columns, attempt);
        jdbcTemplate.update("UPDATE kaya.duty_action_proposals SET created_at = ? WHERE id = ?",
                NOW.minus(earlier.age()).atOffset(ZoneOffset.UTC), proposalId);
        if (earlier.decision() != null) {
            Map<String, Object> verdictColumns = DutyActionVerdictFixture.sampleColumns(organizationId, proposalId,
                    UUID.fromString(ownerUserId(tenant)));
            verdictColumns.put("decision", earlier.decision().name());
            UUID verdictId = DutyActionVerdictFixture.insertVerdict(jdbcTemplate, verdictColumns);
            jdbcTemplate.update("UPDATE kaya.duty_action_verdicts SET created_at = ? WHERE id = ?",
                    NOW.minus(earlier.verdictAge()).atOffset(ZoneOffset.UTC), verdictId);
        }
    }

    // The running run proposes the sample action, in a transaction as the lock on the duty needs one.
    private DutyActionProposal proposeSampleAction() {
        DutyActionProposalRequest request = new DutyActionProposalRequest(DutyActionKind.ADS_CAMPAIGN_PAUSE.name(),
                new ObjectMapper().valueToTree(DutyActionProposalFixture.sampleValues()),
                DutyActionProposalFixture.REASON, DutyActionProposalFixture.EXPECTATION);
        return new TransactionTemplate(transactionManager)
                .execute(status -> service.proposeAction(agent, runId, request));
    }

    private List<Integer> storedAttempts() {
        return jdbcTemplate.queryForList("SELECT attempt FROM kaya.duty_action_proposals WHERE duty_id = ? "
                + "ORDER BY attempt", Integer.class, dutyId);
    }

    // The proposal is refused with the code and, when one is given, the moment as its only error value.
    private void assertProposalRefused(String errorCode, Instant proposableAgainFrom) {
        assertThatThrownBy(DutyActionProposalServiceIT.this::proposeSampleAction)
                .isInstanceOfSatisfying(ConflictException.class, (ConflictException refusal) -> {
                    assertThat(refusal.getErrorCode()).isEqualTo(errorCode);
                    if (proposableAgainFrom == null) {
                        assertThat(refusal.getErrorValues()).isNullOrEmpty();
                    } else {
                        assertThat(refusal.getErrorValues())
                                .isEqualTo(Map.of("proposableAgainFrom", proposableAgainFrom.toString()));
                    }
                });
    }

    @Nested
    @DisplayName("Proposing an action that the duty already has")
    class ProposeAction {

        static List<Arguments> freeAgain() {
            return List.of(
                    Arguments.of(Named.of("refused exactly 7 days ago",
                            EarlierAttempt.judged(DutyActionDecision.REFUSED, WAIT))),
                    Arguments.of(Named.of("expired exactly now", EarlierAttempt.unjudged(WINDOW))));
        }

        @ParameterizedTest(name = "{0}")
        @MethodSource("freeAgain")
        @DisplayName("A later run stores a refused or expired action as attempt 2 from the exact end of its wait")
        void waitOver_storesTheSecondAttempt(EarlierAttempt earlier) {
            // Arrange: an earlier run made the first attempt.
            store(anEarlierRun(), 1, earlier);

            // Act: the running run proposes the action again.
            DutyActionProposal stored = proposeSampleAction();

            // Assert: it is on record as the second attempt.
            assertThat(stored.getAttempt()).isEqualTo(2);
            assertThat(storedAttempts()).containsExactly(1, 2);
        }

        static List<Arguments> notFreeYet() {
            Duration almostWaited = WAIT.minus(MICROSECOND);
            Duration almostExpired = WINDOW.minus(MICROSECOND);
            return List.of(
                    Arguments.of(Named.of("refused 1 microsecond short of 7 days",
                            EarlierAttempt.judged(DutyActionDecision.REFUSED, almostWaited)), "KAY_DTY_028",
                            NOW.plus(MICROSECOND)),
                    Arguments.of(Named.of("waiting 1 microsecond short of 12 hours",
                            EarlierAttempt.unjudged(almostExpired)), "KAY_DTY_017", NOW.plus(MICROSECOND)),
                    Arguments.of(Named.of("approved 30 days ago",
                            EarlierAttempt.judged(DutyActionDecision.APPROVED, Duration.ofDays(30))), "KAY_DTY_027",
                            null));
        }

        @ParameterizedTest(name = "{0}")
        @MethodSource("notFreeYet")
        @DisplayName("A recently refused, a waiting and an approved action are refused, and nothing is stored")
        void notFreeYet_isRefused(EarlierAttempt earlier, String errorCode, Instant proposableAgainFrom) {
            // Arrange: an earlier run made the first attempt.
            store(anEarlierRun(), 1, earlier);

            // Act and Assert: the running run is told why, and from when a later run may try.
            assertProposalRefused(errorCode, proposableAgainFrom);

            // Assert: only the first attempt is on record.
            assertThat(storedAttempts()).containsExactly(1);
        }

        @ParameterizedTest(name = "{0}")
        @MethodSource("freeAgain")
        @DisplayName("The run that made the latest attempt can not make the next one")
        void sameRunAfterTheWait_isRefused(EarlierAttempt earlier) {
            // Arrange: the running run itself made the first attempt.
            store(runId, 1, earlier);

            // Act and Assert: only a later run may repeat it.
            assertProposalRefused("KAY_DTY_029", null);

            // Assert: only the first attempt is on record.
            assertThat(storedAttempts()).containsExactly(1);
        }

        @Test
        @DisplayName("A recent refusal of the second attempt holds, although the first was refused long ago")
        void secondAttemptRefusedRecently_decides() {
            // Arrange: the first attempt was refused 30 days ago, the second one yesterday.
            store(anEarlierRun(), 2, EarlierAttempt.judged(DutyActionDecision.REFUSED, Duration.ofDays(1)));
            store(anEarlierRun(), 1, EarlierAttempt.judged(DutyActionDecision.REFUSED, Duration.ofDays(30)));

            // Act and Assert: the wait counts from yesterday's refusal.
            assertProposalRefused("KAY_DTY_028", NOW.minus(Duration.ofDays(1)).plus(WAIT));

            // Assert: no third attempt is on record.
            assertThat(storedAttempts()).containsExactly(1, 2);
        }

        @Test
        @DisplayName("After an expired second attempt the next one is the third")
        void secondAttemptExpired_storesTheThird() {
            // Arrange: the first attempt was refused long ago, the second one expired.
            store(anEarlierRun(), 1, EarlierAttempt.judged(DutyActionDecision.REFUSED, Duration.ofDays(30)));
            store(anEarlierRun(), 2, EarlierAttempt.unjudged(Duration.ofDays(1)));

            // Act: the running run proposes the action again.
            DutyActionProposal stored = proposeSampleAction();

            // Assert: it is the third attempt.
            assertThat(stored.getAttempt()).isEqualTo(3);
            assertThat(storedAttempts()).containsExactly(1, 2, 3);
        }
    }
}
