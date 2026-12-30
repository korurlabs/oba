package com.korur.oba.apps.skills.agentwork.validator;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.catchThrowable;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

// 2. Third-party
import org.hibernate.exception.ConstraintViolationException;

// 3. Java SDK
import java.sql.SQLException;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.skills.agentwork.constant.AgentRunConstant;
import com.korur.oba.apps.skills.agentwork.constant.AgentRunExceptionLogConstant;
import com.korur.oba.apps.skills.agentwork.entity.AgentPullRequest;
import com.korur.oba.apps.skills.agentwork.entity.AgentRun;
import com.korur.oba.apps.skills.agentwork.enums.AgentRunKind;
import com.korur.oba.apps.skills.agentwork.enums.AgentRunState;
import com.korur.oba.apps.skills.agentwork.repository.AgentRunRepository;
import com.korur.oba.apps.skills.duty.entity.Duty;
import com.korur.oba.apps.skills.duty.enums.DutyStatus;
import com.korur.oba.apps.skills.repository.dto.response.RepositoryResponse;
import com.korur.oba.apps.skills.repository.enums.RepositoryStatus;
import com.korur.oba.connect.github.enums.GithubPullRequestState;
import com.korur.oba.dojo.exception.internal.auth.ForbiddenException;
import com.korur.oba.dojo.exception.internal.business.ConflictException;
import com.korur.oba.dojo.exception.internal.business.NotFoundException;
import com.korur.oba.dojo.exception.internal.business.TooManyRequestsException;
import com.korur.oba.dojo.exception.internal.business.ValidationException;
import com.korur.oba.dojo.exception.internal.infrastructure.InternalServerErrorException;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.agent.dto.AgentTicketOrigin;
import com.korur.oba.shrine.agent.dto.AgentTicketView;
import com.korur.oba.shrine.agent.enums.AgentTicketStage;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.identity.entity.embedded.UserAgentDetail;
import com.korur.oba.shrine.identity.enums.AgentFlow;
import com.korur.oba.shrine.identity.enums.UserKind;
import com.korur.oba.shrine.organization.enums.OrganizationStatus;

@ExtendWith(MockitoExtension.class)
class AgentRunValidatorUnitTest {

    @Mock
    private AgentRunRepository agentRunRepository;
    @Mock
    private LoggingService loggingService;

    private AgentRunValidator validator;

    private final UUID ticketId = UUID.randomUUID();
    private final UUID agentId = UUID.randomUUID();
    private final UUID organizationId = UUID.randomUUID();
    private final Instant dutyRunStartedAt = Instant.parse("2026-12-29T08:00:00Z");
    private final LocalDate today = LocalDate.of(2026, 12, 29);

    @BeforeEach
    void setUp() {
        validator = new AgentRunValidator(agentRunRepository, loggingService);
    }

    /**
     * A store that failed on the one-open-run-per-ticket index, with the constraint violation two causes deep and its
     * name in upper case, becomes the same conflict (error code SKL_AGW_016) as the check before the store, because
     * another run was queued between that check and the store.
     */
    @Test
    void ensureNoParallelRun_openRunIndexDeepInTheCauses_throws409() {
        DataIntegrityViolationException violation = new DataIntegrityViolationException("outer",
                new RuntimeException("wrapped", new ConstraintViolationException("duplicate",
                        new SQLException("duplicate"), AgentRunConstant.OPEN_RUN_UNIQUE_CONSTRAINT.toUpperCase())));

        assertThatThrownBy(() -> validator.ensureNoParallelRun(violation, ticketId, agentId))
                .isInstanceOfSatisfying(ConflictException.class, (ConflictException exception) ->
                        assertThat(exception.getErrorCode()).isEqualTo("SKL_AGW_016"));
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
     * A pull request whose head branch is in a fork of another owner is refused as forbidden (error code SKL_AGW_002),
     * so a copy of the run's branch in someone's fork cannot be linked to the run.
     */
    @Test
    void ensurePullRequestNotFromFork_forkOfTheRepository_throws403() {
        AgentRun run = AgentRun.builder().id(UUID.randomUUID()).build();

        assertThatThrownBy(() -> validator.ensurePullRequestNotFromFork(run, "outsider/Sandbox", "korurlabs/Sandbox"))
                .isInstanceOfSatisfying(ForbiddenException.class, (ForbiddenException exception) ->
                        assertThat(exception.getErrorCode()).isEqualTo("SKL_AGW_002"));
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
     * A closed, a merged and an unreported pull request state are each refused as not found (error code SKL_AGW_013),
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
                            assertThat(exception.getErrorCode()).isEqualTo("SKL_AGW_013"));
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
     * (error code SKL_AGW_009) that names the repository as the plan spelled it.
     */
    @Test
    void ensureRepositoryAllowed_notListed_throwsNamingTheRepository() {
        AgentRun run = AgentRun.builder().id(UUID.randomUUID()).build();

        assertThatThrownBy(() -> validator.ensureRepositoryAllowed(run, "korurlabs/Other", Optional.empty()))
                .isInstanceOfSatisfying(ValidationException.class, (ValidationException exception) -> {
                    assertThat(exception.getErrorCode()).isEqualTo("SKL_AGW_009");
                    assertThat(exception.getErrorValues())
                            .containsEntry(AgentRunConstant.FIELD_REPOSITORY, "korurlabs/Other");
                });
    }

    // A caller holding the ticket row must see a run that is gone since it was loaded, not the loaded copy.
    /**
     * A run whose stored row is gone when it is read again under its ticket's lock is refused as not found (error
     * code SKL_AGW_012), naming the run.
     */
    @Test
    void ensureStillRunning_runGone_throwsNotFound() {
        AgentRun run = AgentRun.builder().id(UUID.randomUUID()).state(AgentRunState.RUNNING).build();

        assertThatThrownBy(() -> validator.ensureStillRunning(run, Optional.empty()))
                .isInstanceOfSatisfying(NotFoundException.class, (NotFoundException exception) ->
                        assertThat(exception.getErrorCode()).isEqualTo("SKL_AGW_012"));
    }

    // The refusal names the state another call stored, not the state the caller loaded.
    /**
     * An end that updated no row is refused as not running (error code SKL_AGW_019) with the run's state as stored
     * now, read again because the loaded run still says RUNNING.
     */
    @Test
    void ensureEnded_noRowUpdated_throwsNamingTheStoredState() {
        AgentRun run = AgentRun.builder().id(UUID.randomUUID()).state(AgentRunState.RUNNING).build();
        AgentRun stored = AgentRun.builder().id(run.getId()).state(AgentRunState.CANCELLED).build();
        when(agentRunRepository.findById(run.getId())).thenReturn(Optional.of(stored));

        assertThatThrownBy(() -> validator.ensureEnded(0, run))
                .isInstanceOfSatisfying(ConflictException.class, (ConflictException exception) -> {
                    assertThat(exception.getErrorCode()).isEqualTo("SKL_AGW_019");
                    assertThat(exception.getErrorValues())
                            .containsEntry(AgentRunConstant.FIELD_STATE, AgentRunState.CANCELLED.name());
                });
    }

    @Nested
    @DisplayName("Ensuring every file scope entry of a plan is a path inside the repository")
    class EnsureFileScope {

        private final AgentRun run = AgentRun.builder().id(UUID.randomUUID()).state(AgentRunState.RUNNING).build();

        @Test
        @DisplayName("Files and directory prefixes pass, up to the longest allowed path")
        void filesAndDirectoryPrefixes_pass() {
            // Arrange: files, directories with and without a trailing slash, and a path of the longest length.
            List<String> paths = List.of("README.md", "backend/src/main/App.java", "backend/src/", "backend/src",
                    ".github/", "docs/v1..v2.md", "a".repeat(AgentRunConstant.MAX_FILE_SCOPE_PATH_LENGTH));

            // Act: the file scope is checked.
            Throwable refusal = catchThrowable(() -> validator.ensureFileScope(run, paths));

            // Assert: the plan is accepted.
            assertThat(refusal).isNull();
        }

        @ParameterizedTest
        @ValueSource(strings = {"", "   ", "/", "/backend", "backend\\src", "backend/\nsrc", "backend//src",
                "backend//", "./backend", "backend/./src", "..", "../other", "backend/../other", "backend/.."})
        @DisplayName("An entry that leaves the repository or is spelled in a second way is refused with SKL_AGW_006")
        void entryNotInNormalForm_isRefusedByName(String badEntry) {
            // Arrange: the bad entry stands after a good one.
            List<String> paths = List.of("backend/src/", badEntry);

            // Act: the file scope is checked.
            Throwable refusal = catchThrowable(() -> validator.ensureFileScope(run, paths));

            // Assert: the plan is refused, naming the bad entry.
            assertThat(refusal).isInstanceOfSatisfying(ValidationException.class, (ValidationException exception) -> {
                assertThat(exception.getErrorCode()).isEqualTo("SKL_AGW_006");
                assertThat(exception.getErrorValues()).containsEntry(AgentRunConstant.FIELD_PATH, badEntry);
            });
        }

        @Test
        @DisplayName("An entry one character over the longest allowed path is refused with SKL_AGW_006")
        void entryOverTheLengthLimit_isRefused() {
            // Arrange: a path of one character more than allowed.
            List<String> paths = List.of("a".repeat(AgentRunConstant.MAX_FILE_SCOPE_PATH_LENGTH + 1));

            // Act: the file scope is checked.
            Throwable refusal = catchThrowable(() -> validator.ensureFileScope(run, paths));

            // Assert: the plan is refused.
            assertThat(refusal).isInstanceOfSatisfying(ValidationException.class, (ValidationException exception) ->
                    assertThat(exception.getErrorCode()).isEqualTo("SKL_AGW_006"));
        }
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
        @DisplayName("An empty scope on a ticket worked with a pull request is refused with SKL_AGW_043 naming the run")
        void emptyScopeOnOtherTicket_throws422NamingTheRun() {
            // Arrange: an empty file scope.
            List<String> paths = List.of();

            // Act and assert: the plan is refused, naming the run.
            assertThatThrownBy(() -> validator.ensureFileScopeGiven(run, paths, false))
                    .isInstanceOfSatisfying(ValidationException.class, (ValidationException exception) -> {
                        assertThat(exception.getErrorCode()).isEqualTo("SKL_AGW_043");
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

    // A run that works for a duty and names no ticket.
    private AgentRun aDutyRun() {
        return AgentRun.builder().id(UUID.randomUUID()).organizationId(organizationId).dutyId(UUID.randomUUID())
                .kind(AgentRunKind.DUTY).state(AgentRunState.QUEUED).build();
    }

    @Nested
    @DisplayName("Refusing the start of a run its duty no longer wants")
    class DutyNotWanted {

        @Test
        @DisplayName("The refusal is SKL_AGW_052 without values, and the log names the run and its duty")
        void dutyRun_isRefusedAndLogged() {
            // Arrange: a run whose duty no longer wants it.
            AgentRun dutyRun = aDutyRun();

            // Act: the refusal is asked for.
            ConflictException refusal = validator.dutyNotWanted(dutyRun);

            // Assert: the session gets the code only, and the ids are in the log.
            assertThat(refusal.getErrorCode()).isEqualTo("SKL_AGW_052");
            assertThat(refusal.getErrorValues()).isNull();
            verify(loggingService).info(any(), eq(LogLayer.VALIDATOR),
                    eq(AgentRunExceptionLogConstant.RUN_OF_DUTY_NOT_STARTED), eq(dutyRun.getId()),
                    eq(dutyRun.getDutyId()));
        }
    }

    @Nested
    @DisplayName("Checking that a run is still queued once its duty is locked")
    class EnsureStillQueued {

        @Test
        @DisplayName("A run that is still queued may start")
        void runStillQueued_passes() {
            // Arrange: a queued duty run.
            AgentRun dutyRun = aDutyRun();

            // Act: the stored state is checked.
            Throwable refusal = catchThrowable(
                    () -> validator.ensureStillQueued(dutyRun, Optional.of(AgentRunState.QUEUED)));

            // Assert: the start goes on.
            assertThat(refusal).isNull();
        }

        @ParameterizedTest
        @EnumSource(value = AgentRunState.class, mode = EnumSource.Mode.EXCLUDE, names = "QUEUED")
        @DisplayName("A run that left the queue is refused with SKL_AGW_017 without values, and the log names its state")
        void runLeftTheQueue_isRefusedAndLogged(AgentRunState storedState) {
            // Arrange: a run that was read as queued and has left the queue since.
            AgentRun dutyRun = aDutyRun();

            // Act: the stored state is checked.
            Throwable refusal = catchThrowable(
                    () -> validator.ensureStillQueued(dutyRun, Optional.of(storedState)));

            // Assert: the session gets the code only, and the stored state is in the log.
            assertThat(refusal).isInstanceOfSatisfying(ConflictException.class, (ConflictException exception) -> {
                assertThat(exception.getErrorCode()).isEqualTo("SKL_AGW_017");
                assertThat(exception.getErrorValues()).isNull();
            });
            verify(loggingService).info(any(), eq(LogLayer.VALIDATOR),
                    eq(AgentRunExceptionLogConstant.RUN_NOT_QUEUED), eq(dutyRun.getId()), eq(storedState));
        }

        @Test
        @DisplayName("A run that is gone is refused with SKL_AGW_012")
        void runGone_isNotFound() {
            // Arrange: a run that is no longer stored.
            AgentRun dutyRun = aDutyRun();

            // Act: the stored state is checked.
            Throwable refusal = catchThrowable(() -> validator.ensureStillQueued(dutyRun, Optional.empty()));

            // Assert: the run is not found.
            assertThat(refusal).isInstanceOfSatisfying(NotFoundException.class, (NotFoundException exception) ->
                    assertThat(exception.getErrorCode()).isEqualTo("SKL_AGW_012"));
        }
    }

    @Nested
    @DisplayName("Finding the duty of a duty run")
    class EnsureDutyOfRun {

        @Test
        @DisplayName("The duty of the run is returned")
        void dutyFound_isReturned() {
            // Arrange: a duty run and its duty.
            AgentRun dutyRun = aDutyRun();
            Duty duty = Duty.builder().id(dutyRun.getDutyId()).build();

            // Act: the duty is asked for.
            Duty dutyOfTheRun = validator.ensureDutyOfRun(Optional.of(duty), dutyRun);

            // Assert: it is the run's duty.
            assertThat(dutyOfTheRun).isSameAs(duty);
        }

        @Test
        @DisplayName("A missing duty is a server failure without values, and the log names the run and the duty")
        void dutyMissing_isAServerFailureAndLogged() {
            // Arrange: a duty run whose duty is missing.
            AgentRun dutyRun = aDutyRun();

            // Act: the duty is asked for.
            Throwable failure = catchThrowable(() -> validator.ensureDutyOfRun(Optional.empty(), dutyRun));

            // Assert: the caller gets the general server error, and the ids are in the log.
            assertThat(failure).isInstanceOfSatisfying(InternalServerErrorException.class,
                    (InternalServerErrorException exception) -> {
                        assertThat(exception.getErrorCode()).isEqualTo("GEN_INT_001");
                        assertThat(exception.getErrorValues()).isNull();
                    });
            verify(loggingService).error(any(), eq(LogLayer.VALIDATOR),
                    eq(AgentRunExceptionLogConstant.RUN_DUTY_MISSING), eq(dutyRun.getId()), eq(dutyRun.getDutyId()));
        }
    }

    @Nested
    @DisplayName("Ensuring a run is a duty run")
    class EnsureDutyRun {

        @Test
        @DisplayName("A duty run passes")
        void dutyRun_passes() {
            // Arrange: a duty run.
            AgentRun dutyRun = aDutyRun();

            // Act: the run is checked.
            Throwable refusal = catchThrowable(() -> validator.ensureDutyRun(dutyRun));

            // Assert: it may go on.
            assertThat(refusal).isNull();
        }

        @ParameterizedTest
        @EnumSource(value = AgentRunKind.class, mode = EnumSource.Mode.EXCLUDE, names = "DUTY")
        @DisplayName("A run that works on a ticket is refused with SKL_AGW_053 without values")
        void ticketRun_isRefused(AgentRunKind kind) {
            // Arrange: a run of a kind that works on a ticket.
            AgentRun ticketRun = AgentRun.builder().id(UUID.randomUUID()).ticketId(ticketId).kind(kind).build();

            // Act: the run is checked.
            Throwable refusal = catchThrowable(() -> validator.ensureDutyRun(ticketRun));

            // Assert: the session gets the code only.
            assertThat(refusal).isInstanceOfSatisfying(ConflictException.class, (ConflictException exception) -> {
                assertThat(exception.getErrorCode()).isEqualTo("SKL_AGW_053");
                assertThat(exception.getErrorValues()).isNull();
            });
        }
    }

    @Nested
    @DisplayName("Ensuring the duty of a run is still active for its agent")
    class EnsureDutyActiveForRun {

        @Test
        @DisplayName("An active duty of the run's agent passes")
        void activeDutyOfTheAgent_passes() {
            // Arrange: a duty run and its duty, active for the agent of the run.
            AgentRun dutyRun = aDutyRunOfTheAgent();
            Duty duty = Duty.builder().id(dutyRun.getDutyId()).agentUserId(agentId).status(DutyStatus.ACTIVE).build();

            // Act: the duty is checked.
            Throwable refusal = catchThrowable(() -> validator.ensureDutyActiveForRun(Optional.of(duty), dutyRun));

            // Assert: the run may write for it.
            assertThat(refusal).isNull();
        }

        @ParameterizedTest(name = "{0}, given to another agent: {1}")
        @CsvSource({"STOPPED, false", "PAUSED, false", "ACTIVE, true"})
        @DisplayName("A stopped, paused or reassigned duty is refused with SKL_AGW_054")
        void dutyNoLongerActiveForTheAgent_isRefused(DutyStatus status, boolean givenToAnotherAgent) {
            // Arrange: a duty run whose duty was stopped, paused or given to another agent.
            AgentRun dutyRun = aDutyRunOfTheAgent();
            UUID dutyAgentId = agentId;
            if (givenToAnotherAgent) {
                dutyAgentId = UUID.randomUUID();
            }
            Duty duty = Duty.builder().id(dutyRun.getDutyId()).agentUserId(dutyAgentId).status(status).build();

            // Act: the duty is checked.
            Throwable refusal = catchThrowable(() -> validator.ensureDutyActiveForRun(Optional.of(duty), dutyRun));

            // Assert: the session gets the code only, without the ids.
            assertThat(refusal).isInstanceOfSatisfying(ConflictException.class, (ConflictException exception) -> {
                assertThat(exception.getErrorCode()).isEqualTo("SKL_AGW_054");
                assertThat(exception.getErrorValues()).isNull();
            });
        }

        @Test
        @DisplayName("A duty that is gone is refused with SKL_AGW_054")
        void dutyGone_isRefused() {
            // Arrange: a duty run whose duty is no longer stored.
            AgentRun dutyRun = aDutyRunOfTheAgent();

            // Act: the duty is checked.
            Throwable refusal = catchThrowable(() -> validator.ensureDutyActiveForRun(Optional.empty(), dutyRun));

            // Assert: the session gets the code only, without the ids.
            assertThat(refusal).isInstanceOfSatisfying(ConflictException.class, (ConflictException exception) -> {
                assertThat(exception.getErrorCode()).isEqualTo("SKL_AGW_054");
                assertThat(exception.getErrorValues()).isNull();
            });
        }

        // A duty run that names the agent which works on it.
        private AgentRun aDutyRunOfTheAgent() {
            AgentRun dutyRun = aDutyRun();
            dutyRun.setAgentUserId(agentId);
            return dutyRun;
        }
    }

    @Nested
    @DisplayName("Ensuring a plan names the repository of the duty that started its ticket")
    class EnsureRepositoryOfStartingDuty {

        private final UUID startingDutyId = UUID.randomUUID();

        @Test
        @DisplayName("A plan for the repository of the duty passes")
        void repositoryOfTheDuty_passes() {
            // Arrange: a plan that names the repository the duty works in.
            AgentRun planRun = aPlanRun();
            RepositoryResponse planRepository = aListedRepository();
            Duty duty = Duty.builder().id(startingDutyId).repositoryId(planRepository.id()).build();

            // Act: the repository of the plan is checked.
            Throwable refusal = catchThrowable(() -> validator.ensureRepositoryOfStartingDuty(planRun,
                    planRepository, startingDutyId, Optional.of(duty)));

            // Assert: the plan may be stored.
            assertThat(refusal).isNull();
        }

        @Test
        @DisplayName("A plan for another repository is refused with SKL_AGW_055")
        void anotherRepository_isRefused() {
            // Arrange: a plan that names another repository than the one the duty works in.
            AgentRun planRun = aPlanRun();
            RepositoryResponse planRepository = aListedRepository();
            Duty duty = Duty.builder().id(startingDutyId).repositoryId(UUID.randomUUID()).build();

            // Act: the repository of the plan is checked.
            Throwable refusal = catchThrowable(() -> validator.ensureRepositoryOfStartingDuty(planRun,
                    planRepository, startingDutyId, Optional.of(duty)));

            // Assert: the session gets the code only.
            assertThat(refusal).isInstanceOfSatisfying(ValidationException.class, (ValidationException exception) -> {
                assertThat(exception.getErrorCode()).isEqualTo("SKL_AGW_055");
                assertThat(exception.getErrorValues()).isNull();
            });
        }

        @Test
        @DisplayName("A plan whose starting duty is gone is refused with SKL_AGW_055")
        void dutyGone_isRefused() {
            // Arrange: a plan on a ticket whose starting duty is no longer stored.
            AgentRun planRun = aPlanRun();
            RepositoryResponse planRepository = aListedRepository();

            // Act: the repository of the plan is checked.
            Throwable refusal = catchThrowable(() -> validator.ensureRepositoryOfStartingDuty(planRun,
                    planRepository, startingDutyId, Optional.empty()));

            // Assert: the session gets the code only.
            assertThat(refusal).isInstanceOfSatisfying(ValidationException.class, (ValidationException exception) -> {
                assertThat(exception.getErrorCode()).isEqualTo("SKL_AGW_055");
                assertThat(exception.getErrorValues()).isNull();
            });
        }

        // A plan run of the ticket.
        private AgentRun aPlanRun() {
            return AgentRun.builder().id(UUID.randomUUID()).ticketId(ticketId).kind(AgentRunKind.PLAN).build();
        }

        // An active repository of the organization's list.
        private RepositoryResponse aListedRepository() {
            return new RepositoryResponse(UUID.randomUUID(), "sandbox", "github.com/korurlabs/sandbox", null,
                    RepositoryStatus.ACTIVE, Instant.EPOCH, Instant.EPOCH);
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

    @Nested
    @DisplayName("Asking whether a push comes from the session of the run that owns the branch")
    class IsPushFromRunSession {

        private final AgentRun run = AgentRun.builder().id(UUID.randomUUID()).organizationId(organizationId)
                .agentUserId(agentId).sessionId("session-build").build();

        /** Protects the push of the run's own session, which must keep working. */
        @Test
        @DisplayName("The session the run recorded at its start may push")
        void sameSession_isTrue() {
            // Act and assert: the run's own session id is accepted.
            assertThat(validator.isPushFromRunSession("session-build", run, true, "o/r", "b")).isTrue();
        }

        /** Protects the branch from another session of the same agent, such as a plan run's. */
        @Test
        @DisplayName("Another session of the same agent may not push")
        void otherSession_isFalse() {
            // Act and assert: another session id is refused, whatever the setting.
            assertThat(validator.isPushFromRunSession("session-plan", run, false, "o/r", "b")).isFalse();
        }

        /** Protects older oba versions while the session id is not required yet, and logs them. */
        @Test
        @DisplayName("A request without a session id is decided as before while not required, with a warning")
        void noSessionWhileNotRequired_isTrueAndWarns() {
            // Act and assert: accepted, and the warning names the agent and the branch.
            assertThat(validator.isPushFromRunSession(null, run, false, "o/r", "b")).isTrue();
            verify(loggingService).warn(any(), eq(LogLayer.VALIDATOR),
                    eq(AgentRunExceptionLogConstant.PUSH_WITHOUT_SESSION_ID), eq(organizationId), eq(agentId),
                    eq("o/r"), eq("b"), eq(false));
        }

        /** Protects the switch: once required, a request without a session id is refused. */
        @Test
        @DisplayName("A request without a session id is refused once the session id is required")
        void noSessionWhileRequired_isFalse() {
            // Act and assert: refused.
            assertThat(validator.isPushFromRunSession(null, run, true, "o/r", "b")).isFalse();
        }
    }

    @Nested
    @DisplayName("Refusing a start from another session than the one the run's fire started")
    class EnsureStartedByFiredSession {

        private final User routineAgent = anAgentThatRunsIn(AgentFlow.ROUTINE);
        private final AgentRun run = AgentRun.builder().id(UUID.randomUUID()).agentUserId(agentId)
                .firedSessionId("session_01Fired").build();
        private final AgentRun runWithoutFiredSession = AgentRun.builder().id(UUID.randomUUID()).agentUserId(agentId)
                .build();

        /** Protects runs fired before Skills stored the session id while the check is off, and logs each start. */
        @Test
        @DisplayName("While not required, a run without a fired session id starts from any session, with a warning")
        void noFiredSessionIdWhileNotRequired_passesAndWarns() {
            // Act and assert: allowed, and its own warning names the run and the agent only.
            assertThatCode(() -> validator.ensureStartedByFiredSession(routineAgent, runWithoutFiredSession,
                    "cse_01Any", false)).doesNotThrowAnyException();
            verify(loggingService).warn(any(), eq(LogLayer.VALIDATOR),
                    eq(AgentRunExceptionLogConstant.RUN_WITHOUT_FIRED_SESSION), eq(runWithoutFiredSession.getId()),
                    eq(agentId), eq(false));
        }

        /** Protects a queued run whose fire has not named its session yet, which next serves to every session. */
        @Test
        @DisplayName("Once required, a routine agent's run without a fired session id is refused with SKL_AGW_044")
        void noFiredSessionIdWhileRequired_throwsConflictNamingTheRun() {
            // Act and assert: refused like another session, with its own warning.
            assertThatThrownBy(() -> validator.ensureStartedByFiredSession(routineAgent, runWithoutFiredSession,
                    "cse_01Plan", true))
                    .isInstanceOfSatisfying(ConflictException.class, (ConflictException exception) -> {
                        assertThat(exception.getErrorCode()).isEqualTo("SKL_AGW_044");
                        assertThat(exception.getErrorValues()).containsEntry(AgentRunConstant.FIELD_RUN_ID,
                                runWithoutFiredSession.getId().toString());
                    });
            verify(loggingService).warn(any(), eq(LogLayer.VALIDATOR),
                    eq(AgentRunExceptionLogConstant.RUN_WITHOUT_FIRED_SESSION), eq(runWithoutFiredSession.getId()),
                    eq(agentId), eq(true));
        }

        /** Protects the runs of an agent Oba runs itself, which no fire ever names a session for. */
        @Test
        @DisplayName("An API agent's run starts without a fired session id, also once required, without a warning")
        void apiAgentWhileRequired_passesWithoutAWarning() {
            // Arrange: an agent that Oba runs itself, without a routine.
            User apiAgent = anAgentThatRunsIn(AgentFlow.API);

            // Act and assert: allowed, and nothing is logged.
            assertThatCode(() -> validator.ensureStartedByFiredSession(apiAgent, runWithoutFiredSession,
                    "session-own", true)).doesNotThrowAnyException();
            verifyNoInteractions(loggingService);
        }

        /** Protects the real start: the cloud session reads its id as cse_, the fire stored it as session_. */
        @Test
        @DisplayName("The fired session reporting its id in the cloud form may start the run")
        void firedSessionInTheCloudForm_passes() {
            // Act and assert: cse_01Fired is session_01Fired.
            assertThatCode(() -> validator.ensureStartedByFiredSession(routineAgent, run, "cse_01Fired", true))
                    .doesNotThrowAnyException();
        }

        /** Protects a session that reports its id in the routine API's form. */
        @Test
        @DisplayName("The fired session reporting its id in the routine API's form may start the run")
        void firedSessionInTheFireForm_passes() {
            // Act and assert: the id exactly as the fire stored it.
            assertThatCode(() -> validator.ensureStartedByFiredSession(routineAgent, run, "session_01Fired", true))
                    .doesNotThrowAnyException();
        }

        /** Protects every run while the id match is unproven: another session starts it, with a warning. */
        @Test
        @DisplayName("Another session may start the run while not required, with a warning naming no session")
        void anotherSessionWhileNotRequired_passesAndWarns() {
            // Act and assert: allowed, and the warning names the run and the agent only.
            assertThatCode(() -> validator.ensureStartedByFiredSession(routineAgent, run, "cse_01Plan", false))
                    .doesNotThrowAnyException();
            verify(loggingService).warn(any(), eq(LogLayer.VALIDATOR),
                    eq(AgentRunExceptionLogConstant.RUN_NOT_FIRED_SESSION), eq(run.getId()), eq(agentId), eq(false));
        }

        /** Protects the queued build run from another session of the same agent once the check is required. */
        @Test
        @DisplayName("Another session may not start the run once required: SKL_AGW_044 naming the run")
        void anotherSessionWhileRequired_throwsConflictNamingTheRun() {
            // Act and assert: refused with SKL_AGW_044 naming the run, and logged.
            assertThatThrownBy(() -> validator.ensureStartedByFiredSession(routineAgent, run, "cse_01Plan", true))
                    .isInstanceOfSatisfying(ConflictException.class, (ConflictException exception) -> {
                        assertThat(exception.getErrorCode()).isEqualTo("SKL_AGW_044");
                        assertThat(exception.getErrorValues())
                                .containsEntry(AgentRunConstant.FIELD_RUN_ID, run.getId().toString());
                    });
            verify(loggingService).warn(any(), eq(LogLayer.VALIDATOR),
                    eq(AgentRunExceptionLogConstant.RUN_NOT_FIRED_SESSION), eq(run.getId()), eq(agentId), eq(true));
        }
    }

    @Nested
    @DisplayName("Refusing a plan run of a ticket that used its plan runs of the day")
    class EnsurePlanRunLimitNotReached {

        private static final Instant NOW = Instant.parse("2026-11-30T10:00:00Z");
        private static final Duration WINDOW = Duration.ofHours(24);

        /**
         * A ticket with two PLAN runs in the window, below its limit of three, passes, and its oldest plan run is not
         * read, because only a refusal names a wait.
         */
        @Test
        @DisplayName("A ticket below its plan run limit may plan again, and its oldest plan run is not read")
        void belowTheLimit_passesWithoutReadingTheOldestPlanRun() {
            // Arrange: the ticket created two plan runs in the last 24 hours.
            when(agentRunRepository.countByTicketIdAndKindAndCreatedAtAfter(ticketId, AgentRunKind.PLAN,
                    NOW.minus(WINDOW))).thenReturn(2L);

            // Act: ask for a third plan run.
            Throwable refusal = catchThrowable(() -> validator.ensurePlanRunLimitNotReached(ticketId, agentId, 3,
                    WINDOW, NOW));

            // Assert: it is allowed, and the oldest plan run was never looked up.
            assertThat(refusal).isNull();
            verify(agentRunRepository, never())
                    .findFirstByTicketIdAndKindAndCreatedAtAfterOrderByCreatedAtAsc(any(), any(), any());
        }

        /**
         * A ticket with three PLAN runs in the window, its limit, is refused with GEN_API_004, no error values, and a
         * Retry-After of 4 hours, the time until its oldest plan run, created 20 hours ago, leaves the 24-hour window.
         */
        @Test
        @DisplayName("A ticket at its limit is refused with the wait until its oldest plan run leaves the window")
        void atTheLimit_isRefusedWithTheWaitUntilTheOldestLeaves() {
            // Arrange: the ticket created three plan runs in the last 24 hours, the oldest 20 hours ago.
            when(agentRunRepository.countByTicketIdAndKindAndCreatedAtAfter(ticketId, AgentRunKind.PLAN,
                    NOW.minus(WINDOW))).thenReturn(3L);
            when(agentRunRepository.findFirstByTicketIdAndKindAndCreatedAtAfterOrderByCreatedAtAsc(ticketId,
                    AgentRunKind.PLAN, NOW.minus(WINDOW))).thenReturn(Optional.of(aPlanRunCreatedAt(
                    NOW.minus(Duration.ofHours(20)))));

            // Act: ask for a fourth plan run.
            Throwable refusal = catchThrowable(() -> validator.ensurePlanRunLimitNotReached(ticketId, agentId, 3,
                    WINDOW, NOW));

            // Assert: it is refused, with four hours to wait.
            assertThat(refusal).isInstanceOfSatisfying(TooManyRequestsException.class,
                    (TooManyRequestsException exception) -> {
                        assertThat(exception.getErrorCode()).isEqualTo("GEN_API_004");
                        assertThat(exception.getRetryAfter()).isEqualTo(Duration.ofHours(4));
                        assertThat(exception.getErrorValues()).isNull();
                    });
        }

        /**
         * A ticket at its limit whose oldest plan run is no longer found in the window, because it left the window
         * between the count and the read, is refused with the least wait, AgentRunConstant.MIN_RETRY_AFTER.
         */
        @Test
        @DisplayName("A ticket at its limit whose oldest plan run just left the window is refused with the least wait")
        void atTheLimitWithTheOldestGone_isRefusedWithTheLeastWait() {
            // Arrange: the ticket counts three plan runs, but the oldest is no longer in the window when it is read.
            when(agentRunRepository.countByTicketIdAndKindAndCreatedAtAfter(ticketId, AgentRunKind.PLAN,
                    NOW.minus(WINDOW))).thenReturn(3L);
            when(agentRunRepository.findFirstByTicketIdAndKindAndCreatedAtAfterOrderByCreatedAtAsc(ticketId,
                    AgentRunKind.PLAN, NOW.minus(WINDOW))).thenReturn(Optional.empty());

            // Act: ask for a fourth plan run.
            Throwable refusal = catchThrowable(() -> validator.ensurePlanRunLimitNotReached(ticketId, agentId, 3,
                    WINDOW, NOW));

            // Assert: the refusal names the least wait.
            assertThat(refusal).isInstanceOfSatisfying(TooManyRequestsException.class,
                    (TooManyRequestsException exception) ->
                            assertThat(exception.getRetryAfter()).isEqualTo(AgentRunConstant.MIN_RETRY_AFTER));
        }

        /**
         * A ticket at its limit whose oldest plan run leaves the window sooner than the least wait, here half a second,
         * is refused with AgentRunConstant.MIN_RETRY_AFTER, so a client never retries at once.
         */
        @Test
        @DisplayName("A ticket at its limit whose oldest plan run leaves within the least wait gets the least wait")
        void oldestLeavingWithinTheLeastWait_isRefusedWithTheLeastWait() {
            // Arrange: the ticket created three plan runs, the oldest of which leaves the window in half a second.
            when(agentRunRepository.countByTicketIdAndKindAndCreatedAtAfter(ticketId, AgentRunKind.PLAN,
                    NOW.minus(WINDOW))).thenReturn(3L);
            when(agentRunRepository.findFirstByTicketIdAndKindAndCreatedAtAfterOrderByCreatedAtAsc(ticketId,
                    AgentRunKind.PLAN, NOW.minus(WINDOW))).thenReturn(Optional.of(aPlanRunCreatedAt(
                    NOW.minus(WINDOW).plus(Duration.ofMillis(500)))));

            // Act: ask for a fourth plan run.
            Throwable refusal = catchThrowable(() -> validator.ensurePlanRunLimitNotReached(ticketId, agentId, 3,
                    WINDOW, NOW));

            // Assert: the refusal names the least wait, not the half second.
            assertThat(refusal).isInstanceOfSatisfying(TooManyRequestsException.class,
                    (TooManyRequestsException exception) ->
                            assertThat(exception.getRetryAfter()).isEqualTo(AgentRunConstant.MIN_RETRY_AFTER));
        }

        /** A PLAN run of the ticket, created at the given time. */
        private AgentRun aPlanRunCreatedAt(Instant createdAt) {
            return AgentRun.builder().id(UUID.randomUUID()).ticketId(ticketId).kind(AgentRunKind.PLAN)
                    .state(AgentRunState.FAILED).createdAt(createdAt).build();
        }
    }

    @Nested
    @DisplayName("Asking whether an assignment of an agent was made by a person")
    class IsAssignedByAPerson {

        /**
         * An assignment made by a person passes, so the assigned agent may still be started.
         */
        @Test
        @DisplayName("A person's assignment may start the agent")
        void personsAssignment_isTrue() {
            // Arrange: the assignment was made by a person.
            UserKind actorKind = UserKind.HUMAN;

            // Act: ask whether a person made the assignment.
            boolean assignedByAPerson = validator.isAssignedByAPerson(actorKind, organizationId, ticketId, agentId);

            // Assert: a person did.
            assertThat(assignedByAPerson).isTrue();
        }

        /**
         * An assignment made by an agent does not pass, so it starts no agent and agents cannot keep each other
         * busy.
         */
        @Test
        @DisplayName("An agent's assignment starts no agent")
        void agentsAssignment_isFalse() {
            // Arrange: the assignment was made by an agent.
            UserKind actorKind = UserKind.AGENT;

            // Act: ask whether a person made the assignment.
            boolean assignedByAPerson = validator.isAssignedByAPerson(actorKind, organizationId, ticketId, agentId);

            // Assert: no person did.
            assertThat(assignedByAPerson).isFalse();
        }
    }

    @Nested
    @DisplayName("Asking whether an assigned agent may be started now")
    class IsAssignedAgentStartable {

        /**
         * An agent for which the routine service found an owner to run for passes.
         */
        @Test
        @DisplayName("An agent with an owner to run for may be started now")
        void ownerFound_isTrue() {
            // Arrange: the routine service found the owner the agent runs for.
            UUID ownerUserId = UUID.randomUUID();

            // Act: ask whether the agent may be started now.
            boolean agentStartable = validator.isAssignedAgentStartable(ownerUserId, organizationId, ticketId,
                    agentId);

            // Assert: it may.
            assertThat(agentStartable).isTrue();
        }

        /**
         * A user for which the routine service found no owner to run for, such as a person or an agent without a
         * routine, does not pass.
         */
        @Test
        @DisplayName("A user without an owner to run for cannot be started")
        void noOwner_isFalse() {
            // Arrange: the routine service found no owner to run for.
            UUID ownerUserId = null;

            // Act: ask whether the agent may be started now.
            boolean agentStartable = validator.isAssignedAgentStartable(ownerUserId, organizationId, ticketId,
                    agentId);

            // Assert: it may not.
            assertThat(agentStartable).isFalse();
        }
    }

    @Nested
    @DisplayName("Asking whether the person who assigned an agent that cannot start expected a plan run")
    class IsAssignerExpectingAPlanRun {

        /**
         * The assigner of an API agent, which an assignment never starts, expected no plan run, so the check is false.
         */
        @Test
        @DisplayName("The assigner of an API agent expects no plan run")
        void apiAgent_isFalse() {
            // Arrange: the assigned agent runs as an API agent.
            User agent = anAgentThatRunsIn(AgentFlow.API);

            // Act: ask whether the assigner expected a plan run.
            boolean assignerExpectsAPlanRun = validator.isAssignerExpectingAPlanRun(agent);

            // Assert: they did not.
            assertThat(assignerExpectsAPlanRun).isFalse();
        }

        /**
         * The assigner of a ROUTINE agent, which an assignment starts, expected a plan run, so the check is true.
         */
        @Test
        @DisplayName("The assigner of a ROUTINE agent expects a plan run")
        void routineAgent_isTrue() {
            // Arrange: the assigned agent runs through its routine.
            User agent = anAgentThatRunsIn(AgentFlow.ROUTINE);

            // Act: ask whether the assigner expected a plan run.
            boolean assignerExpectsAPlanRun = validator.isAssignerExpectingAPlanRun(agent);

            // Assert: they did.
            assertThat(assignerExpectsAPlanRun).isTrue();
        }

        /**
         * The assigner of a user that is no agent of the organization, passed as null, is treated as expecting a
         * plan run, so the check is true and only a found API agent stays silent.
         */
        @Test
        @DisplayName("The assigner of a user that is no agent of the organization is treated as expecting a plan run")
        void agentNotFound_isTrue() {
            // Arrange: the assigned user is no agent of the organization.
            User agent = null;

            // Act: ask whether the assigner expected a plan run.
            boolean assignerExpectsAPlanRun = validator.isAssignerExpectingAPlanRun(agent);

            // Assert: they did.
            assertThat(assignerExpectsAPlanRun).isTrue();
        }
    }

    @Nested
    @DisplayName("Asking whether the ticket an agent was assigned to is live in the organization")
    class IsTicketToPlanFound {

        /**
         * A live ticket of the assignment's organization passes.
         */
        @Test
        @DisplayName("A live ticket of the organization has something to plan")
        void ticketFound_isTrue() {
            // Arrange: the ticket is live in the organization.
            AgentTicketView ticket = aTicketIn(AgentTicketStage.TODO);

            // Act: ask whether the ticket was found.
            boolean ticketFound = validator.isTicketToPlanFound(ticket, organizationId, ticketId, agentId);

            // Assert: it was.
            assertThat(ticketFound).isTrue();
        }

        /**
         * A ticket that is deleted or of another organization, passed as null, does not pass.
         */
        @Test
        @DisplayName("A deleted ticket, or one of another organization, has nothing to plan")
        void ticketUnknown_isFalse() {
            // Arrange: the ticket is deleted or belongs to another organization.
            AgentTicketView ticket = null;

            // Act: ask whether the ticket was found.
            boolean ticketFound = validator.isTicketToPlanFound(ticket, organizationId, ticketId, agentId);

            // Assert: it was not.
            assertThat(ticketFound).isFalse();
        }
    }

    @Nested
    @DisplayName("Asking whether the ticket an agent was assigned to is in TODO")
    class IsTicketInTodo {

        /**
         * A ticket in TODO passes, because a plan run starts from TODO.
         */
        @Test
        @DisplayName("A plan run may start from a TODO ticket")
        void todoTicket_isTrue() {
            // Arrange: the ticket is in TODO.
            AgentTicketView ticket = aTicketIn(AgentTicketStage.TODO);

            // Act: ask whether the ticket is in TODO.
            boolean ticketInTodo = validator.isTicketInTodo(ticket, agentId);

            // Assert: it is.
            assertThat(ticketInTodo).isTrue();
        }

        /**
         * A ticket in any stage other than TODO does not pass, because a plan is made before the work begins.
         */
        @ParameterizedTest
        @EnumSource(value = AgentTicketStage.class, names = "TODO", mode = EnumSource.Mode.EXCLUDE)
        @DisplayName("A plan run never starts from a ticket outside TODO")
        void ticketOutsideTodo_isFalse(AgentTicketStage stage) {
            // Arrange: the ticket is in another stage than TODO.
            AgentTicketView ticket = aTicketIn(stage);

            // Act: ask whether the ticket is in TODO.
            boolean ticketInTodo = validator.isTicketInTodo(ticket, agentId);

            // Assert: it is not.
            assertThat(ticketInTodo).isFalse();
        }
    }

    @Nested
    @DisplayName("Asking whether the ticket an agent was assigned to still waits for a plan")
    class IsTicketWaitingForAPlan {

        /**
         * A ticket without an approved plan passes, because it still waits for one.
         */
        @Test
        @DisplayName("A ticket without an approved plan still waits for one")
        void noApprovedPlan_isTrue() {
            // Arrange: a TODO ticket without an approved plan.
            AgentTicketView ticket = aTicketIn(AgentTicketStage.TODO);

            // Act: ask whether the ticket still waits for a plan.
            boolean ticketWaitsForAPlan = validator.isTicketWaitingForAPlan(false, ticket, agentId);

            // Assert: it does.
            assertThat(ticketWaitsForAPlan).isTrue();
        }

        /**
         * A ticket with an approved plan does not pass, because an approved plan is built, not planned again.
         */
        @Test
        @DisplayName("A ticket with an approved plan is built, not planned again")
        void approvedPlan_isFalse() {
            // Arrange: a TODO ticket with an approved plan.
            AgentTicketView ticket = aTicketIn(AgentTicketStage.TODO);

            // Act: ask whether the ticket still waits for a plan.
            boolean ticketWaitsForAPlan = validator.isTicketWaitingForAPlan(true, ticket, agentId);

            // Assert: it does not.
            assertThat(ticketWaitsForAPlan).isFalse();
        }
    }

    // A duty run that is running: it names the agent which works on it and the moment it started.
    private AgentRun aRunningDutyRun() {
        return AgentRun.builder().id(UUID.randomUUID()).organizationId(organizationId).dutyId(UUID.randomUUID())
                .kind(AgentRunKind.DUTY).state(AgentRunState.RUNNING).agentUserId(agentId).startedAt(dutyRunStartedAt)
                .build();
    }

    // A ticket a duty run may start, as far as its origin goes: the run's agent made it after the run started,
    // it never had an assignee and it follows no earlier ticket.
    private AgentTicketOrigin anAllowedOrigin() {
        return new AgentTicketOrigin(agentId, dutyRunStartedAt.plusSeconds(60), false, false);
    }

    @Nested
    @DisplayName("Ensuring a duty has a ticket start left")
    class EnsureDutyHasTicketStartsLeft {

        @Test
        @DisplayName("A duty with one start fewer than its maximum may start a ticket")
        void oneBelowTheMaximum_passes() {
            // Arrange: a duty that may start three tickets.
            Duty duty = Duty.builder().id(UUID.randomUUID()).maxTicketStartsPerWeek(3).build();

            // Act: the duty is checked after two starts.
            Throwable refusal = catchThrowable(
                    () -> validator.ensureDutyHasTicketStartsLeft(duty, UUID.randomUUID(), 2));

            // Assert: it may start one more.
            assertThat(refusal).isNull();
        }

        @ParameterizedTest(name = "maximum {0}, started {1}")
        @CsvSource({"3, 3", "3, 4", "0, 0"})
        @DisplayName("A duty that used its maximum, also a maximum of none, is refused with SKL_DTY_009")
        void noStartLeft_isRefused(int maximum, long startsInWindow) {
            // Arrange: a duty with this maximum.
            Duty duty = Duty.builder().id(UUID.randomUUID()).maxTicketStartsPerWeek(maximum).build();

            // Act: the duty is checked after that many starts.
            Throwable refusal = catchThrowable(
                    () -> validator.ensureDutyHasTicketStartsLeft(duty, UUID.randomUUID(), startsInWindow));

            // Assert: the session gets the code only.
            assertThat(refusal).isInstanceOfSatisfying(ConflictException.class, (ConflictException exception) -> {
                assertThat(exception.getErrorCode()).isEqualTo("SKL_DTY_009");
                assertThat(exception.getErrorValues()).isNull();
            });
        }
    }

    @Nested
    @DisplayName("Ensuring the ticket to start is found")
    class EnsureTicketToStartFound {

        @Test
        @DisplayName("A live ticket passes")
        void liveTicket_passes() {
            // Arrange: the ticket exists and is not deleted.
            boolean live = true;

            // Act: the ticket is checked.
            Throwable refusal = catchThrowable(
                    () -> validator.ensureTicketToStartFound(live, UUID.randomUUID(), ticketId));

            // Assert: the start goes on.
            assertThat(refusal).isNull();
        }

        @Test
        @DisplayName("A ticket that is not found is refused with SKL_AGW_039 without values")
        void ticketNotFound_isRefused() {
            // Arrange: the ticket does not exist or was deleted.
            boolean live = false;

            // Act: the ticket is checked.
            Throwable refusal = catchThrowable(
                    () -> validator.ensureTicketToStartFound(live, UUID.randomUUID(), ticketId));

            // Assert: the session gets the code only.
            assertThat(refusal).isInstanceOfSatisfying(NotFoundException.class, (NotFoundException exception) -> {
                assertThat(exception.getErrorCode()).isEqualTo("SKL_AGW_039");
                assertThat(exception.getErrorValues()).isNull();
            });
        }
    }

    @Nested
    @DisplayName("Ensuring the agent of the duty run made the ticket")
    class EnsureTicketMadeByAgentOfRun {

        @Test
        @DisplayName("A ticket the agent of the run made passes, and its origin is returned")
        void ticketOfTheAgent_returnsTheOrigin() {
            // Arrange: a ticket that the agent of the run made.
            AgentTicketOrigin origin = anAllowedOrigin();

            // Act: the creator of the ticket is checked.
            AgentTicketOrigin checkedOrigin = validator.ensureTicketMadeByAgentOfRun(Optional.of(origin),
                    aRunningDutyRun(), ticketId);

            // Assert: the same origin comes back.
            assertThat(checkedOrigin).isSameAs(origin);
        }

        @Test
        @DisplayName("A ticket that another user made is refused with SKL_DTY_010")
        void ticketOfAnotherUser_isRefused() {
            // Arrange: a ticket that someone else made.
            AgentTicketOrigin origin = new AgentTicketOrigin(UUID.randomUUID(), dutyRunStartedAt.plusSeconds(60),
                    false, false);

            // Act: the creator of the ticket is checked.
            Throwable refusal = catchThrowable(() -> validator.ensureTicketMadeByAgentOfRun(Optional.of(origin),
                    aRunningDutyRun(), ticketId));

            // Assert: the session gets the code only.
            assertThat(refusal).isInstanceOfSatisfying(ConflictException.class, (ConflictException exception) -> {
                assertThat(exception.getErrorCode()).isEqualTo("SKL_DTY_010");
                assertThat(exception.getErrorValues()).isNull();
            });
        }

        @Test
        @DisplayName("A ticket that a system actor made has no creator and is refused with SKL_DTY_010")
        void ticketWithoutACreator_isRefused() {
            // Arrange: a ticket without a creator.
            AgentTicketOrigin origin = new AgentTicketOrigin(null, dutyRunStartedAt.plusSeconds(60), false, false);

            // Act: the creator of the ticket is checked.
            Throwable refusal = catchThrowable(() -> validator.ensureTicketMadeByAgentOfRun(Optional.of(origin),
                    aRunningDutyRun(), ticketId));

            // Assert: the session gets the code only.
            assertThat(refusal).isInstanceOfSatisfying(ConflictException.class, (ConflictException exception) -> {
                assertThat(exception.getErrorCode()).isEqualTo("SKL_DTY_010");
                assertThat(exception.getErrorValues()).isNull();
            });
        }

        @Test
        @DisplayName("A ticket whose origin is gone is refused with SKL_DTY_010")
        void noOrigin_isRefused() {
            // Arrange: the ticket is gone, so it has no origin.
            Optional<AgentTicketOrigin> origin = Optional.empty();

            // Act: the creator of the ticket is checked.
            Throwable refusal = catchThrowable(
                    () -> validator.ensureTicketMadeByAgentOfRun(origin, aRunningDutyRun(), ticketId));

            // Assert: the session gets the code only.
            assertThat(refusal).isInstanceOfSatisfying(ConflictException.class, (ConflictException exception) -> {
                assertThat(exception.getErrorCode()).isEqualTo("SKL_DTY_010");
                assertThat(exception.getErrorValues()).isNull();
            });
        }
    }

    @Nested
    @DisplayName("Ensuring the ticket to start never had a run")
    class EnsureTicketNeverHadRun {

        @Test
        @DisplayName("A ticket without a run passes")
        void noRun_passes() {
            // Arrange: the ticket has no run.
            Optional<AgentRun> newestRun = Optional.empty();

            // Act: the runs of the ticket are checked.
            Throwable refusal = catchThrowable(
                    () -> validator.ensureTicketNeverHadRun(newestRun, UUID.randomUUID(), ticketId));

            // Assert: the start goes on.
            assertThat(refusal).isNull();
        }

        @ParameterizedTest
        @EnumSource(AgentRunState.class)
        @DisplayName("A ticket with an earlier run, in any state, is refused with SKL_DTY_012")
        void earlierRun_isRefused(AgentRunState state) {
            // Arrange: the ticket had a run that is now in this state.
            AgentRun earlierRun = AgentRun.builder().id(UUID.randomUUID()).ticketId(ticketId).state(state).build();

            // Act: the runs of the ticket are checked.
            Throwable refusal = catchThrowable(
                    () -> validator.ensureTicketNeverHadRun(Optional.of(earlierRun), UUID.randomUUID(), ticketId));

            // Assert: the session gets the code only.
            assertThat(refusal).isInstanceOfSatisfying(ConflictException.class, (ConflictException exception) -> {
                assertThat(exception.getErrorCode()).isEqualTo("SKL_DTY_012");
                assertThat(exception.getErrorValues()).isNull();
            });
        }
    }

    @Nested
    @DisplayName("Ensuring the ticket to start is a new one of the duty run")
    class EnsureNewTicketOfDutyRun {

        @Test
        @DisplayName("A ticket made after the run started passes")
        void createdAfterTheStart_passes() {
            // Arrange: a new ticket, made during the run.
            AgentTicketOrigin origin = anAllowedOrigin();

            // Act: the ticket is checked.
            Throwable refusal = catchThrowable(
                    () -> validator.ensureNewTicketOfDutyRun(origin, aRunningDutyRun(), ticketId));

            // Assert: it may be started.
            assertThat(refusal).isNull();
        }

        @Test
        @DisplayName("A ticket made at the instant the run started passes")
        void createdAtTheStart_passes() {
            // Arrange: a ticket made at the very instant the run started.
            AgentTicketOrigin origin = new AgentTicketOrigin(agentId, dutyRunStartedAt, false, false);

            // Act: the ticket is checked.
            Throwable refusal = catchThrowable(
                    () -> validator.ensureNewTicketOfDutyRun(origin, aRunningDutyRun(), ticketId));

            // Assert: it may be started.
            assertThat(refusal).isNull();
        }

        @Test
        @DisplayName("A ticket made before the run started is refused with SKL_DTY_010")
        void createdBeforeTheStart_isRefused() {
            // Arrange: a ticket that is older than the run.
            AgentTicketOrigin origin = new AgentTicketOrigin(agentId, dutyRunStartedAt.minusMillis(1), false, false);

            // Act: the ticket is checked.
            Throwable refusal = catchThrowable(
                    () -> validator.ensureNewTicketOfDutyRun(origin, aRunningDutyRun(), ticketId));

            // Assert: the session gets the code only.
            assertThat(refusal).isInstanceOfSatisfying(ConflictException.class, (ConflictException exception) -> {
                assertThat(exception.getErrorCode()).isEqualTo("SKL_DTY_010");
                assertThat(exception.getErrorValues()).isNull();
            });
        }

        @Test
        @DisplayName("A run without a start time starts no ticket and is refused with SKL_DTY_010")
        void runWithoutAStartTime_isRefused() {
            // Arrange: a duty run that names no start time, and a ticket that is otherwise new.
            AgentRun dutyRun = aRunningDutyRun();
            dutyRun.setStartedAt(null);
            AgentTicketOrigin origin = anAllowedOrigin();

            // Act: the ticket is checked.
            Throwable refusal = catchThrowable(
                    () -> validator.ensureNewTicketOfDutyRun(origin, dutyRun, ticketId));

            // Assert: the session gets the code only.
            assertThat(refusal).isInstanceOfSatisfying(ConflictException.class, (ConflictException exception) -> {
                assertThat(exception.getErrorCode()).isEqualTo("SKL_DTY_010");
                assertThat(exception.getErrorValues()).isNull();
            });
        }

        @Test
        @DisplayName("A ticket that ever had an assignee is refused with SKL_DTY_010")
        void everAssigned_isRefused() {
            // Arrange: a ticket that someone was assigned to.
            AgentTicketOrigin origin = new AgentTicketOrigin(agentId, dutyRunStartedAt.plusSeconds(60), true, false);

            // Act: the ticket is checked.
            Throwable refusal = catchThrowable(
                    () -> validator.ensureNewTicketOfDutyRun(origin, aRunningDutyRun(), ticketId));

            // Assert: the session gets the code only.
            assertThat(refusal).isInstanceOfSatisfying(ConflictException.class, (ConflictException exception) -> {
                assertThat(exception.getErrorCode()).isEqualTo("SKL_DTY_010");
                assertThat(exception.getErrorValues()).isNull();
            });
        }

        @Test
        @DisplayName("A ticket that follows an earlier ticket is refused with SKL_DTY_010")
        void successor_isRefused() {
            // Arrange: a ticket that follows an earlier one.
            AgentTicketOrigin origin = new AgentTicketOrigin(agentId, dutyRunStartedAt.plusSeconds(60), false, true);

            // Act: the ticket is checked.
            Throwable refusal = catchThrowable(
                    () -> validator.ensureNewTicketOfDutyRun(origin, aRunningDutyRun(), ticketId));

            // Assert: the session gets the code only.
            assertThat(refusal).isInstanceOfSatisfying(ConflictException.class, (ConflictException exception) -> {
                assertThat(exception.getErrorCode()).isEqualTo("SKL_DTY_010");
                assertThat(exception.getErrorValues()).isNull();
            });
        }
    }

    @Nested
    @DisplayName("Ensuring the ticket to start is in TODO")
    class EnsureTicketToStartInTodo {

        @Test
        @DisplayName("A ticket in TODO passes")
        void ticketInTodo_passes() {
            // Arrange: a ticket that waits to be worked on.
            AgentTicketView ticket = aTicketIn(AgentTicketStage.TODO);

            // Act: the stage is checked.
            Throwable refusal = catchThrowable(() -> validator.ensureTicketToStartInTodo(Optional.of(ticket),
                    UUID.randomUUID(), ticketId));

            // Assert: it may be started.
            assertThat(refusal).isNull();
        }

        @ParameterizedTest
        @EnumSource(value = AgentTicketStage.class, mode = EnumSource.Mode.EXCLUDE, names = "TODO")
        @DisplayName("A ticket in any other stage is refused with SKL_DTY_011")
        void ticketOutsideTodo_isRefused(AgentTicketStage stage) {
            // Arrange: a ticket in another stage than TODO.
            AgentTicketView ticket = aTicketIn(stage);

            // Act: the stage is checked.
            Throwable refusal = catchThrowable(() -> validator.ensureTicketToStartInTodo(Optional.of(ticket),
                    UUID.randomUUID(), ticketId));

            // Assert: the session gets the code only.
            assertThat(refusal).isInstanceOfSatisfying(ConflictException.class, (ConflictException exception) -> {
                assertThat(exception.getErrorCode()).isEqualTo("SKL_DTY_011");
                assertThat(exception.getErrorValues()).isNull();
            });
        }

        @Test
        @DisplayName("A ticket that is gone is refused with SKL_DTY_011")
        void noTicket_isRefused() {
            // Arrange: the ticket can no longer be read.
            Optional<AgentTicketView> ticket = Optional.empty();

            // Act: the stage is checked.
            Throwable refusal = catchThrowable(
                    () -> validator.ensureTicketToStartInTodo(ticket, UUID.randomUUID(), ticketId));

            // Assert: the session gets the code only.
            assertThat(refusal).isInstanceOfSatisfying(ConflictException.class, (ConflictException exception) -> {
                assertThat(exception.getErrorCode()).isEqualTo("SKL_DTY_011");
                assertThat(exception.getErrorValues()).isNull();
            });
        }
    }

    @Nested
    @DisplayName("Asking whether the organization of a duty is active")
    class IsOrganizationOfDutyActive {

        @Test
        @DisplayName("A duty of an active organization may run")
        void activeOrganization_isTrue() {
            // Arrange: a duty that could start.
            Duty duty = aDutyDueToday().build();

            // Act: ask whether its active organization is active.
            boolean active = validator.isOrganizationOfDutyActive(OrganizationStatus.ACTIVE, duty);

            // Assert: it is.
            assertThat(active).isTrue();
        }

        @ParameterizedTest
        @NullSource
        @EnumSource(value = OrganizationStatus.class, names = "DISABLED")
        @DisplayName("A duty of a disabled or deleted organization never runs")
        void disabledOrDeletedOrganization_isFalse(OrganizationStatus status) {
            // Arrange: a duty that could start.
            Duty duty = aDutyDueToday().build();

            // Act: ask whether its organization is active.
            boolean active = validator.isOrganizationOfDutyActive(status, duty);

            // Assert: it is not.
            assertThat(active).isFalse();
        }
    }

    @Nested
    @DisplayName("Asking whether the daily start of a duty is due")
    class IsDailyStartDue {

        @ParameterizedTest
        @CsvSource({"06:30:00, 06:29:59, false", "06:30:00, 06:30:00, true", "00:00:00, 00:00:00, true",
                "06:30:00, 00:00:00, false"})
        @DisplayName("A duty is due from exactly its start time on, also at midnight, and not one second earlier")
        void timeAroundTheStartTime_isDueFromTheStartTimeOn(LocalTime startTime, LocalTime time, boolean expected) {
            // Arrange: a duty with that start time.
            Duty duty = aDutyDueToday().startTime(startTime).build();

            // Act: ask at that time of the day.
            boolean due = validator.isDailyStartDue(duty, today.atTime(time));

            // Assert: the start time itself is the first moment it is due.
            assertThat(due).isEqualTo(expected);
        }

        @ParameterizedTest
        @CsvSource({"2026-12-28, true", "2026-12-29, true", "2026-12-30, false", ", false"})
        @DisplayName("A duty is due from its first day on, and never without one")
        void firstDay_decidesWhetherItIsDue(LocalDate dueFrom, boolean expected) {
            // Arrange: a duty that is due from that day.
            Duty duty = aDutyDueToday().dueFrom(dueFrom).build();

            // Act: ask today, after the start time.
            boolean due = validator.isDailyStartDue(duty, today.atTime(12, 0));

            // Assert: only a first day that has come makes it due.
            assertThat(due).isEqualTo(expected);
        }

        @ParameterizedTest
        @CsvSource({", true", "2026-12-28, true", "2026-12-29, false", "2026-12-30, false"})
        @DisplayName("A day is settled once: a duty settled today is not due again until tomorrow")
        void settledDay_decidesWhetherItIsDue(LocalDate lastRunDay, boolean expected) {
            // Arrange: a duty whose last settled day is that day.
            Duty duty = aDutyDueToday().lastRunDay(lastRunDay).build();

            // Act: ask today, after the start time.
            boolean due = validator.isDailyStartDue(duty, today.atTime(12, 0));

            // Assert: a settled day of today or later stops the start.
            assertThat(due).isEqualTo(expected);
        }

        @ParameterizedTest
        @EnumSource(value = DutyStatus.class, names = {"STOPPED", "PAUSED"})
        @DisplayName("A stopped or paused duty is never due")
        void dutyThatIsNotActive_isFalse(DutyStatus status) {
            // Arrange: a duty that would be due if it were active.
            Duty duty = aDutyDueToday().status(status).build();

            // Act: ask today, after the start time.
            boolean due = validator.isDailyStartDue(duty, today.atTime(12, 0));

            // Assert: it is not due.
            assertThat(due).isFalse();
        }
    }

    @Nested
    @DisplayName("Asking whether a duty has a run of the day left")
    class IsDailyRunLeft {

        @Test
        @DisplayName("A duty with one run fewer than its daily maximum may run once more")
        void belowTheMaximum_isTrue() {
            // Arrange: a duty with at most three runs a day.
            Duty duty = aDutyDueToday().maxRunsPerDay(3).build();

            // Act: ask after two runs.
            boolean runLeft = validator.isDailyRunLeft(duty, 2);

            // Assert: one is left.
            assertThat(runLeft).isTrue();
        }

        @ParameterizedTest
        @ValueSource(longs = {3, 4})
        @DisplayName("A duty at or above its daily maximum gets no run")
        void atOrAboveTheMaximum_isFalse(long runsOfTheDay) {
            // Arrange: a duty with at most three runs a day.
            Duty duty = aDutyDueToday().maxRunsPerDay(3).build();

            // Act: ask after that many runs.
            boolean runLeft = validator.isDailyRunLeft(duty, runsOfTheDay);

            // Assert: none is left.
            assertThat(runLeft).isFalse();
        }
    }

    @Nested
    @DisplayName("Asking whether a duty has no open run")
    class IsDutyWithoutOpenRun {

        @Test
        @DisplayName("A duty without a queued or running run may get one")
        void noOpenRun_isTrue() {
            // Arrange: a duty that could start.
            Duty duty = aDutyDueToday().build();

            // Act: ask with no open run.
            boolean withoutOpenRun = validator.isDutyWithoutOpenRun(duty, List.of());

            // Assert: it has none.
            assertThat(withoutOpenRun).isTrue();
        }

        @ParameterizedTest
        @EnumSource(value = AgentRunState.class, names = {"QUEUED", "RUNNING"})
        @DisplayName("A duty with a queued or running run gets no other one")
        void openRun_isFalse(AgentRunState state) {
            // Arrange: a duty with a run in that state.
            Duty duty = aDutyDueToday().build();
            AgentRun openRun = AgentRun.builder().id(UUID.randomUUID()).state(state).build();

            // Act: ask with that open run.
            boolean withoutOpenRun = validator.isDutyWithoutOpenRun(duty, List.of(openRun));

            // Assert: it has one.
            assertThat(withoutOpenRun).isFalse();
        }
    }

    @Nested
    @DisplayName("Asking whether the agent of a duty can be started")
    class IsAgentOfDutyStartable {

        @Test
        @DisplayName("An agent with a person it runs for can be started")
        void agentWithOwner_isTrue() {
            // Arrange: a duty whose agent has an owner.
            Duty duty = aDutyDueToday().agentUserId(agentId).build();

            // Act: ask with that owner.
            boolean startable = validator.isAgentOfDutyStartable(UUID.randomUUID(), duty);

            // Assert: it can be started.
            assertThat(startable).isTrue();
        }

        @Test
        @DisplayName("An agent without a person it runs for can not be started")
        void agentWithoutOwner_isFalse() {
            // Arrange: a duty whose agent has nobody to run for.
            Duty duty = aDutyDueToday().agentUserId(agentId).build();

            // Act: ask without an owner.
            boolean startable = validator.isAgentOfDutyStartable(null, duty);

            // Assert: it can not be started.
            assertThat(startable).isFalse();
        }
    }

    @Nested
    @DisplayName("Asking whether the ended day of a duty is still to be checked")
    class IsEndedDayUnchecked {

        @ParameterizedTest
        @CsvSource(value = {"null, true", "-2, true", "-1, false", "0, false"}, nullValues = "null")
        @DisplayName("The ended day is unchecked until the checked day of the duty reaches yesterday")
        void checkedDay_decidesWhetherTheEndedDayIsUnchecked(Long daysFromToday, boolean expected) {
            // Arrange: a duty at work that was checked up to that day, or never.
            Duty.DutyBuilder<?, ?> builder = aDutyDueToday();
            if (daysFromToday != null) {
                builder.lastCheckedDay(today.plusDays(daysFromToday));
            }
            Duty duty = builder.build();

            // Act: ask on today.
            boolean unchecked = validator.isEndedDayUnchecked(duty, today);

            // Assert: the answer follows the checked day.
            assertThat(unchecked).isEqualTo(expected);
        }

        @ParameterizedTest
        @CsvSource(value = {"null, false", "0, true", "1, false"}, nullValues = "null")
        @DisplayName("A duty is looked at from its first due day on")
        void firstDay_decidesWhetherTheEndedDayIsUnchecked(Long daysFromToday, boolean expected) {
            // Arrange: a duty with that first due day, or none.
            Duty duty = aDutyDueToday().dueFrom(null).build();
            if (daysFromToday != null) {
                duty.setDueFrom(today.plusDays(daysFromToday));
            }

            // Act: ask on today.
            boolean unchecked = validator.isEndedDayUnchecked(duty, today);

            // Assert: the answer follows the first due day.
            assertThat(unchecked).isEqualTo(expected);
        }

        @ParameterizedTest
        @EnumSource(value = DutyStatus.class, names = {"STOPPED", "PAUSED"})
        @DisplayName("A stopped or paused duty has no day to check")
        void dutyThatIsNotActive_isFalse(DutyStatus status) {
            // Arrange: a duty that is not at work.
            Duty duty = aDutyDueToday().status(status).build();

            // Act: ask on today.
            boolean unchecked = validator.isEndedDayUnchecked(duty, today);

            // Assert: there is nothing to check.
            assertThat(unchecked).isFalse();
        }
    }

    @Nested
    @DisplayName("Asking whether a day passed without a run of the duty")
    class IsDayWithoutRun {

        private final LocalDate yesterday = today.minusDays(1);

        @Test
        @DisplayName("A day the duty was due on that shows no run is a day without a run")
        void noRun_isTrue() {
            // Arrange: a duty due since long ago whose last run was before the day.
            Duty duty = aDutyDueToday().dueFrom(today.minusDays(5)).lastRunDay(today.minusDays(2)).build();

            // Act: ask about yesterday with no run counted.
            boolean withoutRun = validator.isDayWithoutRun(duty, yesterday, 0L);

            // Assert: the day had no run.
            assertThat(withoutRun).isTrue();
        }

        @Test
        @DisplayName("A day with a counted run is not a day without a run")
        void runOfTheDay_isFalse() {
            // Arrange: a duty due since long ago.
            Duty duty = aDutyDueToday().dueFrom(today.minusDays(5)).build();

            // Act: ask with one run counted.
            boolean withoutRun = validator.isDayWithoutRun(duty, yesterday, 1L);

            // Assert: the day had its run.
            assertThat(withoutRun).isFalse();
        }

        @Test
        @DisplayName("A day that is the last run day of the duty had a run, also when none is counted")
        void lastRunDayIsTheDay_isFalse() {
            // Arrange: a run of the day that was stored after midnight, so the count misses it.
            Duty duty = aDutyDueToday().dueFrom(today.minusDays(5)).lastRunDay(yesterday).build();

            // Act: ask with no run counted.
            boolean withoutRun = validator.isDayWithoutRun(duty, yesterday, 0L);

            // Assert: the day had its run.
            assertThat(withoutRun).isFalse();
        }

        @Test
        @DisplayName("A day before the first due day is no missed day")
        void dayBeforeTheFirstDueDay_isFalse() {
            // Arrange: a duty that is due from today.
            Duty duty = aDutyDueToday().build();

            // Act: ask about yesterday.
            boolean withoutRun = validator.isDayWithoutRun(duty, yesterday, 0L);

            // Assert: nothing was missed.
            assertThat(withoutRun).isFalse();
        }

        @Test
        @DisplayName("The first due day itself can be a day without a run")
        void firstDueDay_isTrue() {
            // Arrange: a duty that was first due yesterday.
            Duty duty = aDutyDueToday().dueFrom(yesterday).build();

            // Act: ask about that day.
            boolean withoutRun = validator.isDayWithoutRun(duty, yesterday, 0L);

            // Assert: the day had no run.
            assertThat(withoutRun).isTrue();
        }
    }

    // An active duty that is due from today at 06:30 and has no settled day yet.
    private Duty.DutyBuilder<?, ?> aDutyDueToday() {
        return Duty.builder().id(UUID.randomUUID()).organizationId(organizationId).status(DutyStatus.ACTIVE)
                .startTime(LocalTime.of(6, 30)).dueFrom(today).maxRunsPerDay(1);
    }

    /** A live ticket of the organization in the given stage. */
    private AgentTicketView aTicketIn(AgentTicketStage stage) {
        return new AgentTicketView(ticketId, "KZN-7", "Add export", null, stage, false, UUID.randomUUID(),
                organizationId, false);
    }

    /** An agent's pull request on the ticket, opened by the given run. */
    private AgentPullRequest anAgentPullRequestOpenedBy(UUID openingRunId) {
        return AgentPullRequest.builder().id(UUID.randomUUID()).agentRunId(openingRunId).ticketId(ticketId).number(7)
                .build();
    }

    /** An agent of the organization that runs in the given flow. */
    private User anAgentThatRunsIn(AgentFlow flow) {
        return User.builder().id(agentId).kind(UserKind.AGENT)
                .agentDetail(UserAgentDetail.builder().organizationId(organizationId).flow(flow).build())
                .build();
    }
}
