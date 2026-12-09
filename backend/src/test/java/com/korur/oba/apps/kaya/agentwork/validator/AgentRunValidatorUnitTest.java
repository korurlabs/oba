package com.korur.oba.apps.kaya.agentwork.validator;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.when;

// 2. Third-party
import org.hibernate.exception.ConstraintViolationException;

// 3. Java SDK
import java.sql.SQLException;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kaya.agentwork.constant.AgentRunConstant;
import com.korur.oba.apps.kaya.agentwork.entity.AgentPullRequest;
import com.korur.oba.apps.kaya.agentwork.entity.AgentRun;
import com.korur.oba.apps.kaya.agentwork.enums.AgentRunState;
import com.korur.oba.apps.kaya.agentwork.repository.AgentRunRepository;
import com.korur.oba.apps.kaya.repository.dto.response.RepositoryResponse;
import com.korur.oba.apps.kaya.repository.enums.RepositoryStatus;
import com.korur.oba.connect.github.enums.GithubPullRequestState;
import com.korur.oba.dojo.exception.internal.auth.ForbiddenException;
import com.korur.oba.dojo.exception.internal.business.ConflictException;
import com.korur.oba.dojo.exception.internal.business.NotFoundException;
import com.korur.oba.dojo.exception.internal.business.TooManyRequestsException;
import com.korur.oba.dojo.exception.internal.business.ValidationException;
import com.korur.oba.dojo.logging.service.LoggingService;

@ExtendWith(MockitoExtension.class)
class AgentRunValidatorUnitTest {

    @Mock
    private AgentRunRepository agentRunRepository;
    @Mock
    private LoggingService loggingService;

    private AgentRunValidator validator;

    private final UUID ticketId = UUID.randomUUID();
    private final UUID agentId = UUID.randomUUID();

    @BeforeEach
    void setUp() {
        validator = new AgentRunValidator(agentRunRepository, loggingService);
    }

    /**
     * A store that failed on the one-open-run-per-ticket index, with the constraint violation two causes deep and its
     * name in upper case, becomes the same conflict (error code KAY_AGW_016) as the check before the store, because
     * another run was queued between that check and the store.
     */
    @Test
    void ensureNoParallelRun_openRunIndexDeepInTheCauses_throws409() {
        DataIntegrityViolationException violation = new DataIntegrityViolationException("outer",
                new RuntimeException("wrapped", new ConstraintViolationException("duplicate",
                        new SQLException("duplicate"), AgentRunConstant.OPEN_RUN_UNIQUE_CONSTRAINT.toUpperCase())));

        assertThatThrownBy(() -> validator.ensureNoParallelRun(violation, ticketId, agentId))
                .isInstanceOfSatisfying(ConflictException.class, (ConflictException exception) ->
                        assertThat(exception.getErrorCode()).isEqualTo("KAY_AGW_016"));
    }

    /**
     * A store that failed on another constraint, here a foreign key, is not turned into the open-run conflict: the
     * validator returns without throwing, so the caller re-throws the original failure.
     */
    @Test
    void ensureNoParallelRun_otherConstraint_returnsSoTheCallerRethrows() {
        DataIntegrityViolationException violation = new DataIntegrityViolationException("outer",
                new ConstraintViolationException("fk", new SQLException("fk"), "agent_runs_ticket_id_fk"));

        assertThatCode(() -> validator.ensureNoParallelRun(violation, ticketId, agentId)).doesNotThrowAnyException();
    }

    /**
     * A store failure with no constraint violation among its causes, such as a null value, is not turned into the
     * open-run conflict: the validator returns without throwing, so the caller re-throws the original failure.
     */
    @Test
    void ensureNoParallelRun_noConstraintInTheCauses_returnsSoTheCallerRethrows() {
        DataIntegrityViolationException violation = new DataIntegrityViolationException("not null",
                new SQLException("null value"));

        assertThatCode(() -> validator.ensureNoParallelRun(violation, ticketId, agentId)).doesNotThrowAnyException();
    }

    /**
     * A ticket that created two plan runs in the window, below its cap of three, may create another, so the check
     * passes.
     */
    @Test
    void ensurePlanRunCapNotReached_belowTheCap_passes() {
        assertThatCode(() -> validator.ensurePlanRunCapNotReached(2, 3, Duration.ofHours(1), ticketId, agentId))
                .doesNotThrowAnyException();
    }

    /**
     * A ticket that created three plan runs in the window, its cap, is refused with a too-many-requests error whose
     * retry-after is the given 90-minute wait until the oldest run leaves the window and that carries no error values.
     */
    @Test
    void ensurePlanRunCapNotReached_atTheCap_throws429WithTheWait() {
        assertThatThrownBy(() -> validator.ensurePlanRunCapNotReached(3, 3, Duration.ofMinutes(90), ticketId,
                agentId))
                .isInstanceOfSatisfying(TooManyRequestsException.class, (TooManyRequestsException exception) -> {
                    assertThat(exception.getRetryAfter()).isEqualTo(Duration.ofMinutes(90));
                    assertThat(exception.getErrorValues()).isNull();
                });
    }

    /**
     * A pull request whose head repository is the pull request's own repository spelled in another case passes, because
     * the repository names are compared without case.
     */
    @Test
    void ensurePullRequestNotFromFork_headRepositorySpelledInAnotherCase_passes() {
        AgentRun run = AgentRun.builder().id(UUID.randomUUID()).build();

        assertThatCode(() -> validator.ensurePullRequestNotFromFork(run, "korurlabs/sandbox", "korurlabs/Sandbox"))
                .doesNotThrowAnyException();
    }

    /**
     * A pull request whose head branch is in a fork of another owner is refused as forbidden (error code KAY_AGW_002),
     * so a copy of the run's branch in someone's fork cannot be linked to the run.
     */
    @Test
    void ensurePullRequestNotFromFork_forkOfTheRepository_throws403() {
        AgentRun run = AgentRun.builder().id(UUID.randomUUID()).build();

        assertThatThrownBy(() -> validator.ensurePullRequestNotFromFork(run, "outsider/Sandbox", "korurlabs/Sandbox"))
                .isInstanceOfSatisfying(ForbiddenException.class, (ForbiddenException exception) ->
                        assertThat(exception.getErrorCode()).isEqualTo("KAY_AGW_002"));
    }

    /**
     * An open pull request and a draft pull request both pass the check, since a draft is still open for review.
     */
    @Test
    void ensurePullRequestOpen_openOrDraft_passes() {
        AgentRun run = AgentRun.builder().id(UUID.randomUUID()).build();

        assertThatCode(() -> validator.ensurePullRequestOpen(run, GithubPullRequestState.OPEN, "korurlabs/sandbox", 42))
                .doesNotThrowAnyException();
        assertThatCode(() -> validator.ensurePullRequestOpen(run, GithubPullRequestState.DRAFT, "korurlabs/sandbox", 42))
                .doesNotThrowAnyException();
    }

    // A state GitHub did not report is refused like a closed one: the link needs an open pull request.
    /**
     * A closed, a merged and an unreported pull request state are each refused as not found (error code KAY_AGW_013),
     * because a build that ended with no open pull request would leave its ticket with nothing to review or watch.
     */
    @Test
    void ensurePullRequestOpen_closedMergedOrUnknown_throwsNotFound() {
        AgentRun run = AgentRun.builder().id(UUID.randomUUID()).build();

        for (GithubPullRequestState state : new GithubPullRequestState[] {
                GithubPullRequestState.CLOSED, GithubPullRequestState.MERGED, null}) {
            assertThatThrownBy(() -> validator.ensurePullRequestOpen(run, state, "korurlabs/sandbox", 42))
                    .as("state %s", state)
                    .isInstanceOfSatisfying(NotFoundException.class, (NotFoundException exception) ->
                            assertThat(exception.getErrorCode()).isEqualTo("KAY_AGW_013"));
        }
    }

    /**
     * A plan whose repository the caller found among the organization's active listed repositories passes, and the
     * check returns that same listed repository.
     */
    @Test
    void ensureRepositoryAllowed_listedRepository_returnsIt() {
        AgentRun run = AgentRun.builder().id(UUID.randomUUID()).build();
        RepositoryResponse listed = new RepositoryResponse(UUID.randomUUID(), "sandbox",
                "github.com/korurlabs/sandbox", null, RepositoryStatus.ACTIVE, Instant.EPOCH, Instant.EPOCH);

        RepositoryResponse result = validator.ensureRepositoryAllowed(run, "korurlabs/Sandbox", Optional.of(listed));

        assertThat(result).isSameAs(listed);
    }

    // The refusal names the repository as the plan spelled it, so the agent sees what it asked for.
    /**
     * A plan whose repository is not among the organization's listed repositories is refused with a validation error
     * (error code KAY_AGW_009) that names the repository as the plan spelled it.
     */
    @Test
    void ensureRepositoryAllowed_notListed_throwsNamingTheRepository() {
        AgentRun run = AgentRun.builder().id(UUID.randomUUID()).build();

        assertThatThrownBy(() -> validator.ensureRepositoryAllowed(run, "korurlabs/Other", Optional.empty()))
                .isInstanceOfSatisfying(ValidationException.class, (ValidationException exception) -> {
                    assertThat(exception.getErrorCode()).isEqualTo("KAY_AGW_009");
                    assertThat(exception.getErrorValues())
                            .containsEntry(AgentRunConstant.FIELD_REPOSITORY, "korurlabs/Other");
                });
    }

    // A caller holding the ticket row must see a run that is gone since it was loaded, not the loaded copy.
    /**
     * A run whose stored row is gone when it is read again under its ticket's lock is refused as not found (error
     * code KAY_AGW_012), naming the run.
     */
    @Test
    void ensureStillRunning_runGone_throwsNotFound() {
        AgentRun run = AgentRun.builder().id(UUID.randomUUID()).state(AgentRunState.RUNNING).build();

        assertThatThrownBy(() -> validator.ensureStillRunning(run, Optional.empty()))
                .isInstanceOfSatisfying(NotFoundException.class, (NotFoundException exception) ->
                        assertThat(exception.getErrorCode()).isEqualTo("KAY_AGW_012"));
    }

    // The refusal names the state another call stored, not the state the caller loaded.
    /**
     * An end that updated no row is refused as not running (error code KAY_AGW_019) with the run's state as stored
     * now, read again because the loaded run still says RUNNING.
     */
    @Test
    void ensureEnded_noRowUpdated_throwsNamingTheStoredState() {
        AgentRun run = AgentRun.builder().id(UUID.randomUUID()).state(AgentRunState.RUNNING).build();
        AgentRun stored = AgentRun.builder().id(run.getId()).state(AgentRunState.CANCELLED).build();
        when(agentRunRepository.findById(run.getId())).thenReturn(Optional.of(stored));

        assertThatThrownBy(() -> validator.ensureEnded(0, run))
                .isInstanceOfSatisfying(ConflictException.class, (ConflictException exception) -> {
                    assertThat(exception.getErrorCode()).isEqualTo("KAY_AGW_019");
                    assertThat(exception.getErrorValues())
                            .containsEntry(AgentRunConstant.FIELD_STATE, AgentRunState.CANCELLED.name());
                });
    }

    @Nested
    @DisplayName("Ensuring a plan names a file scope unless its ticket is worked without a pull request")
    class EnsureFileScopeGiven {

        private final AgentRun run = AgentRun.builder().id(UUID.randomUUID()).state(AgentRunState.RUNNING).build();

        @Test
        @DisplayName("An empty scope on a drill ticket passes")
        void emptyScopeOnDrillTicket_passes() {
            // Arrange: an empty file scope.
            List<String> paths = List.of();

            // Act and assert: the drill's plan is accepted.
            assertThatCode(() -> validator.ensureFileScopeGiven(run, paths, true)).doesNotThrowAnyException();
        }

        @Test
        @DisplayName("An empty scope on a ticket worked with a pull request is refused with KAY_AGW_043 naming the run")
        void emptyScopeOnOtherTicket_throws422NamingTheRun() {
            // Arrange: an empty file scope.
            List<String> paths = List.of();

            // Act and assert: the plan is refused, naming the run.
            assertThatThrownBy(() -> validator.ensureFileScopeGiven(run, paths, false))
                    .isInstanceOfSatisfying(ValidationException.class, (ValidationException exception) -> {
                        assertThat(exception.getErrorCode()).isEqualTo("KAY_AGW_043");
                        assertThat(exception.getErrorValues())
                                .containsEntry(AgentRunConstant.FIELD_RUN_ID, run.getId().toString());
                    });
        }

        @Test
        @DisplayName("A scope with entries passes on a ticket worked with a pull request")
        void scopeWithEntriesOnOtherTicket_passes() {
            // Arrange: a scope of one directory.
            List<String> paths = List.of("backend/src/");

            // Act and assert: the plan is accepted.
            assertThatCode(() -> validator.ensureFileScopeGiven(run, paths, false)).doesNotThrowAnyException();
        }

        @Test
        @DisplayName("A scope with entries passes on a drill ticket")
        void scopeWithEntriesOnDrillTicket_passes() {
            // Arrange: a drill that runs a repository script names it.
            List<String> paths = List.of("scripts/restore.sh");

            // Act and assert: the plan is accepted.
            assertThatCode(() -> validator.ensureFileScopeGiven(run, paths, true)).doesNotThrowAnyException();
        }
    }

    @Nested
    @DisplayName("Asking whether the run that opened an agent's pull request still exists")
    class IsRunOfThePullRequestFound {

        @Test
        @DisplayName("A pull request whose opening run exists has an agent to write in the name of")
        void openingRunExists_isTrue() {
            // Arrange: an agent's pull request and the run that opened it.
            AgentRun openingRun = AgentRun.builder().id(UUID.randomUUID()).agentUserId(agentId).build();
            AgentPullRequest pullRequest = anAgentPullRequestOpenedBy(openingRun.getId());

            // Act: ask whether the opening run exists.
            boolean runFound = validator.isRunOfThePullRequestFound(openingRun, pullRequest);

            // Assert: it does.
            assertThat(runFound).isTrue();
        }

        @Test
        @DisplayName("A pull request whose opening run is gone has no agent to write in the name of")
        void openingRunGone_isFalse() {
            // Arrange: an agent's pull request whose opening run is gone.
            AgentPullRequest pullRequest = anAgentPullRequestOpenedBy(UUID.randomUUID());

            // Act: ask whether the opening run exists.
            boolean runFound = validator.isRunOfThePullRequestFound(null, pullRequest);

            // Assert: it does not.
            assertThat(runFound).isFalse();
        }
    }

    /** An agent's pull request on the ticket, opened by the given run. */
    private AgentPullRequest anAgentPullRequestOpenedBy(UUID openingRunId) {
        return AgentPullRequest.builder().id(UUID.randomUUID()).agentRunId(openingRunId).ticketId(ticketId).number(7)
                .build();
    }
}
