package com.korur.oba.apps.kaya.agentwork.validator;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

// 2. Third-party
import org.hibernate.exception.ConstraintViolationException;

// 3. Java SDK
import java.sql.SQLException;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kaya.agentwork.constant.AgentRunConstant;
import com.korur.oba.apps.kaya.agentwork.entity.AgentRun;
import com.korur.oba.apps.kaya.agentwork.enums.AgentReviewCommentKind;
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
    private LoggingService loggingService;

    private AgentRunValidator validator;

    private final UUID ticketId = UUID.randomUUID();
    private final UUID agentId = UUID.randomUUID();

    @BeforeEach
    void setUp() {
        validator = new AgentRunValidator(loggingService);
    }

    @Test
    void ensureNoParallelRun_openRunIndexDeepInTheCauses_throws409() {
        DataIntegrityViolationException violation = new DataIntegrityViolationException("outer",
                new RuntimeException("wrapped", new ConstraintViolationException("duplicate",
                        new SQLException("duplicate"), AgentRunConstant.OPEN_RUN_UNIQUE_CONSTRAINT.toUpperCase())));

        assertThatThrownBy(() -> validator.ensureNoParallelRun(violation, ticketId, agentId))
                .isInstanceOfSatisfying(ConflictException.class, (ConflictException exception) ->
                        assertThat(exception.getErrorCode()).isEqualTo("KAY_AGW_016"));
    }

    @Test
    void ensureNoParallelRun_otherConstraint_returnsSoTheCallerRethrows() {
        DataIntegrityViolationException violation = new DataIntegrityViolationException("outer",
                new ConstraintViolationException("fk", new SQLException("fk"), "agent_runs_ticket_id_fk"));

        assertThatCode(() -> validator.ensureNoParallelRun(violation, ticketId, agentId)).doesNotThrowAnyException();
    }

    @Test
    void ensureNoParallelRun_noConstraintInTheCauses_returnsSoTheCallerRethrows() {
        DataIntegrityViolationException violation = new DataIntegrityViolationException("not null",
                new SQLException("null value"));

        assertThatCode(() -> validator.ensureNoParallelRun(violation, ticketId, agentId)).doesNotThrowAnyException();
    }

    @Test
    void ensurePlanRunCapNotReached_belowTheCap_passes() {
        assertThatCode(() -> validator.ensurePlanRunCapNotReached(2, 3, Duration.ofHours(1), ticketId, agentId))
                .doesNotThrowAnyException();
    }

    @Test
    void ensurePlanRunCapNotReached_atTheCap_throws429WithTheWait() {
        assertThatThrownBy(() -> validator.ensurePlanRunCapNotReached(3, 3, Duration.ofMinutes(90), ticketId,
                agentId))
                .isInstanceOfSatisfying(TooManyRequestsException.class, (TooManyRequestsException exception) ->
                        assertThat(exception.getRetryAfter())
                                .isEqualTo(Duration.ofMinutes(90)));
    }

    @Test
    void ensurePullRequestNotFromFork_headRepositorySpelledInAnotherCase_passes() {
        AgentRun run = AgentRun.builder().id(UUID.randomUUID()).build();

        assertThatCode(() -> validator.ensurePullRequestNotFromFork(run, "korurlabs/sandbox", "korurlabs/Sandbox"))
                .doesNotThrowAnyException();
    }

    @Test
    void ensurePullRequestNotFromFork_forkOfTheRepository_throws403() {
        AgentRun run = AgentRun.builder().id(UUID.randomUUID()).build();

        assertThatThrownBy(() -> validator.ensurePullRequestNotFromFork(run, "outsider/Sandbox", "korurlabs/Sandbox"))
                .isInstanceOfSatisfying(ForbiddenException.class, (ForbiddenException exception) ->
                        assertThat(exception.getErrorCode()).isEqualTo("KAY_AGW_002"));
    }

    @Test
    void ensurePullRequestOpen_openOrDraft_passes() {
        AgentRun run = AgentRun.builder().id(UUID.randomUUID()).build();

        assertThatCode(() -> validator.ensurePullRequestOpen(run, GithubPullRequestState.OPEN, "korurlabs/sandbox", 42))
                .doesNotThrowAnyException();
        assertThatCode(() -> validator.ensurePullRequestOpen(run, GithubPullRequestState.DRAFT, "korurlabs/sandbox", 42))
                .doesNotThrowAnyException();
    }

    // A state GitHub did not report is refused like a closed one: the link needs an open pull request.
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

    // The refusal names the comment as a send names it, since one ID may name a comment of each kind.
    @Test
    void commentNotCounting_namesTheCommentByItsKindAndId() {
        ValidationException refused = validator.commentNotCounting(ticketId, AgentReviewCommentKind.ISSUE_COMMENT,
                11L);

        assertThat(refused.getErrorCode()).isEqualTo("KAY_AGW_008");
        assertThat(refused.getErrorValues())
                .containsEntry(AgentRunConstant.FIELD_TICKET_ID, ticketId.toString())
                .containsEntry(AgentRunConstant.FIELD_COMMENT_KIND, "ISSUE_COMMENT")
                .containsEntry(AgentRunConstant.FIELD_COMMENT_ID, "11");
    }

    @Test
    void ensureRepositoryAllowed_listedRepository_returnsIt() {
        AgentRun run = AgentRun.builder().id(UUID.randomUUID()).build();
        RepositoryResponse listed = new RepositoryResponse(UUID.randomUUID(), "sandbox",
                "github.com/korurlabs/sandbox", null, RepositoryStatus.ACTIVE, Instant.EPOCH, Instant.EPOCH);

        RepositoryResponse result = validator.ensureRepositoryAllowed(run, "korurlabs/Sandbox", Optional.of(listed));

        assertThat(result).isSameAs(listed);
    }

    // The refusal names the repository as the plan spelled it, so the agent sees what it asked for.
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
}
