package com.korur.oba.apps.kaya.agentwork.mapper;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

// 3. Java SDK
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kaya.agentwork.constant.AgentRunConstant;
import com.korur.oba.apps.kaya.agentwork.dto.AgentPlanVersionView;
import com.korur.oba.apps.kaya.agentwork.dto.AgentRunSession;
import com.korur.oba.apps.kaya.agentwork.dto.response.AgentChatInputRef;
import com.korur.oba.apps.kaya.agentwork.dto.response.AgentPlanResponse;
import com.korur.oba.apps.kaya.agentwork.dto.response.AgentPlanVersionRef;
import com.korur.oba.apps.kaya.agentwork.dto.response.AgentPlanVersionResponse;
import com.korur.oba.apps.kaya.agentwork.dto.response.AgentPullRequestResponse;
import com.korur.oba.apps.kaya.agentwork.dto.response.AgentRef;
import com.korur.oba.apps.kaya.agentwork.dto.response.AgentReviewResponse;
import com.korur.oba.apps.kaya.agentwork.dto.response.AgentRunListResponse;
import com.korur.oba.apps.kaya.agentwork.dto.response.AgentRunQueueResponse;
import com.korur.oba.apps.kaya.agentwork.dto.response.AgentRunResponse;
import com.korur.oba.apps.kaya.agentwork.dto.response.AgentTicketRef;
import com.korur.oba.apps.kaya.agentwork.entity.AgentChatInput;
import com.korur.oba.apps.kaya.agentwork.entity.AgentPlanVersion;
import com.korur.oba.apps.kaya.agentwork.entity.AgentPullRequest;
import com.korur.oba.apps.kaya.agentwork.entity.AgentRun;
import com.korur.oba.apps.kaya.agentwork.enums.AgentPullRequestCiState;
import com.korur.oba.apps.kaya.agentwork.enums.AgentPullRequestState;
import com.korur.oba.apps.kaya.agentwork.enums.AgentReviewAutoMerge;
import com.korur.oba.apps.kaya.agentwork.enums.AgentRunKind;
import com.korur.oba.apps.kaya.agentwork.enums.AgentRunState;
import com.korur.oba.apps.kaya.agentwork.helper.AgentRunSessionLinker;
import com.korur.oba.apps.kaya.agentwork.mock_data.AgentPullRequestMocks;
import com.korur.oba.apps.kaya.identity.service.KayaUserQueryService;
import com.korur.oba.apps.kaya.plan.dto.response.PlanFeedbackResponse;
import com.korur.oba.apps.kaya.plan.dto.response.embedded.PlanReferenceResponse;
import com.korur.oba.apps.kaya.plan.enums.PlanFeedbackDecision;
import com.korur.oba.apps.kaya.plan.enums.PlanReviewState;
import com.korur.oba.connect.github.dto.GithubReviewPayload;
import com.korur.oba.connect.routine.core.enums.RoutineFireStatus;
import com.korur.oba.shrine.agent.dto.AgentTicketView;
import com.korur.oba.shrine.agent.enums.AgentTicketStage;
import com.korur.oba.shrine.agent.service.AgentTicketReader;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.identity.entity.embedded.UserProfile;

/**
 * The display name of a run's agent and owner reaches comments on public GitHub repositories, so it is
 * never the user's email address. A run response carries the agent name its caller read, and none for a
 * deleted agent. A plan version a brief serves carries every feedback people gave on it, so a plan run that
 * plans again answers all of it. A page of the runs list reads its agents, tickets and sessions once.
 */
@ExtendWith(MockitoExtension.class)
class AgentRunMapperUnitTest {

    private static final String EMAIL = "member@example.com";

    private static final String BUILD_WORKFLOW_PATH = ".agents/workflows/agent-run-build.md";

    @Mock
    private KayaUserQueryService kayaUserQueryService;

    @Mock
    private AgentTicketReader agentTicketReader;

    @Mock
    private AgentRunSessionLinker agentRunSessionLinker;

    private AgentRunMapper agentRunMapper;

    @BeforeEach
    void setUp() {
        agentRunMapper = new AgentRunMapper(kayaUserQueryService, agentTicketReader, agentRunSessionLinker);
    }

    private static User aUserNamed(String firstName, String lastName) {
        UserProfile profile = new UserProfile();
        profile.setFirstName(firstName);
        profile.setLastName(lastName);
        return User.builder().id(UUID.randomUUID()).email(EMAIL).profile(profile).build();
    }

    private static AgentRun aQueuedBuildRun() {
        return AgentRun.builder()
                .id(UUID.randomUUID())
                .organizationId(UUID.randomUUID())
                .ticketId(UUID.randomUUID())
                .agentUserId(UUID.randomUUID())
                .kind(AgentRunKind.BUILD)
                .state(AgentRunState.QUEUED)
                .createdAt(Instant.parse("2026-11-30T09:00:00Z"))
                .build();
    }

    /**
     * A build run that failed after it started, with every field a response can show filled in.
     */
    private static AgentRun aFailedBuildRun() {
        AgentRun run = aQueuedBuildRun();
        run.setState(AgentRunState.FAILED);
        run.setPlanId(UUID.randomUUID());
        run.setSessionUrl("https://claude.ai/code/session_01Fired");
        run.setFailureReason("VERIFICATION_FAILED");
        run.setFailureDetail("mvn clean verify failed: 3 tests");
        run.setStartedAt(Instant.parse("2026-11-30T09:05:00Z"));
        run.setDeadlineAt(Instant.parse("2026-11-30T11:05:00Z"));
        run.setFinishedAt(Instant.parse("2026-11-30T09:40:00Z"));
        run.setReleaseNumber(12);
        run.setServedTitle("Show why a run failed");
        run.setServedDescription("The runs list names the reason.");
        return run;
    }

    private static AgentTicketView aTicketOf(AgentRun run) {
        return new AgentTicketView(run.getTicketId(), "KZN-311", "Show why runs fail", "Current description",
                AgentTicketStage.IN_PROGRESS, false, UUID.randomUUID(), run.getOrganizationId(), false);
    }

    private static AgentPullRequest aPullRequestOpenedBy(AgentRun run) {
        return AgentPullRequestMocks.openPullRequest(run.getOrganizationId(), run.getTicketId(), run.getId());
    }

    private static PlanFeedbackResponse aFeedbackItem(PlanFeedbackDecision decision, String comment, Integer lineStart,
                                                      Integer lineEnd, String quote) {
        return new PlanFeedbackResponse(UUID.randomUUID(), 1, new PlanReferenceResponse(UUID.randomUUID(), "Ada", null),
                decision, comment, lineStart, lineEnd, quote, Instant.parse("2026-12-01T10:00:00Z"), null, null);
    }

    private static AgentPlanVersion aPlanVersionRow(String[] fileScope) {
        return AgentPlanVersion.builder()
                .id(UUID.randomUUID())
                .planId(UUID.randomUUID())
                .versionNumber(2)
                .repositoryFullName("korurlabs/loop-it")
                .fileScope(fileScope)
                .createdAt(Instant.parse("2026-12-01T09:00:00Z"))
                .build();
    }

    private static AgentChatInput aChatInput(String authorName, String text) {
        return AgentChatInput.builder()
                .id(UUID.randomUUID())
                .authorName(authorName)
                .text(text)
                .createdAt(Instant.parse("2026-12-01T08:00:00Z"))
                .build();
    }

    @Nested
    @DisplayName("Mapping a run to the full response a reader of its session gets")
    class ToResponse {

        @Test
        @DisplayName("The full response carries every field of the run, its agent name, session and workflow")
        void failedRunWithSession_carriesEveryField() {
            // Arrange: a run that failed with a reason and a detail, recorded by a Kaya session that waits.
            AgentRun run = aFailedBuildRun();

            // Act: the run is mapped as a reader of its session sees it.
            AgentRunResponse response = agentRunMapper.toResponse(run, "Builder",
                    new AgentRunSession("kaya-session", true));

            // Assert: every field of the run is shown, with the agent name, the session and the build workflow.
            assertThat(response.id()).isEqualTo(run.getId());
            assertThat(response.ticketId()).isEqualTo(run.getTicketId());
            assertThat(response.agentUserId()).isEqualTo(run.getAgentUserId());
            assertThat(response.agentName()).isEqualTo("Builder");
            assertThat(response.kind()).isEqualTo(AgentRunKind.BUILD);
            assertThat(response.state()).isEqualTo(AgentRunState.FAILED);
            assertThat(response.planId()).isEqualTo(run.getPlanId());
            assertThat(response.sessionUrl()).isEqualTo("https://claude.ai/code/session_01Fired");
            assertThat(response.kayaSessionId()).isEqualTo("kaya-session");
            assertThat(response.waiting()).isTrue();
            assertThat(response.failureReason()).isEqualTo("VERIFICATION_FAILED");
            assertThat(response.createdAt()).isEqualTo(run.getCreatedAt());
            assertThat(response.startedAt()).isEqualTo(run.getStartedAt());
            assertThat(response.deadlineAt()).isEqualTo(run.getDeadlineAt());
            assertThat(response.finishedAt()).isEqualTo(run.getFinishedAt());
            assertThat(response.workflowPath()).isEqualTo(BUILD_WORKFLOW_PATH);
            assertThat(response.releaseNumber()).isEqualTo(12);
            assertThat(response.failureDetail()).isEqualTo("mvn clean verify failed: 3 tests");
        }

        @Test
        @DisplayName("A run that no Kaya session recorded has no Kaya session id and is not waiting")
        void noKayaSession_isNotWaiting() {
            // Arrange: a queued run no Kaya session recorded.
            AgentRun run = aQueuedBuildRun();

            // Act: the run is mapped without a session.
            AgentRunResponse response = agentRunMapper.toResponse(run, "Builder", null);

            // Assert: no session is named and the run does not wait.
            assertThat(response.kayaSessionId()).isNull();
            assertThat(response.waiting()).isFalse();
        }

        @Test
        @DisplayName("A run of a deleted agent carries no agent name but keeps the agent's id")
        void deletedAgent_carriesNoNameButKeepsTheAgentId() {
            // Arrange: a run whose agent was deleted, so the caller found no name.
            AgentRun run = aQueuedBuildRun();

            // Act: the run is mapped without an agent name.
            AgentRunResponse response = agentRunMapper.toResponse(run, null, null);

            // Assert: the name is missing and the agent's id stays.
            assertThat(response.agentName()).isNull();
            assertThat(response.agentUserId()).isEqualTo(run.getAgentUserId());
        }
    }

    @Nested
    @DisplayName("Mapping a run to the response without its session link")
    class ToNextResponse {

        @Test
        @DisplayName("The response without the session link keeps the reason and every other field but leaves the "
                + "link and the detail out")
        void failedRunWithSession_leavesTheLinkAndTheDetailOut() {
            // Arrange: a run that failed with a reason and a detail, with a session link, recorded by a Kaya session.
            AgentRun run = aFailedBuildRun();

            // Act: the run is mapped as a reader who may not read its session sees it.
            AgentRunResponse response = agentRunMapper.toNextResponse(run, "Builder",
                    new AgentRunSession("kaya-session", true));

            // Assert: the link and the detail, both written by or opening the agent's session, are left out.
            assertThat(response.sessionUrl()).isNull();
            assertThat(response.failureDetail()).isNull();
            // Assert: every other field is shown as in the full response.
            assertThat(response.id()).isEqualTo(run.getId());
            assertThat(response.ticketId()).isEqualTo(run.getTicketId());
            assertThat(response.agentUserId()).isEqualTo(run.getAgentUserId());
            assertThat(response.agentName()).isEqualTo("Builder");
            assertThat(response.kind()).isEqualTo(AgentRunKind.BUILD);
            assertThat(response.state()).isEqualTo(AgentRunState.FAILED);
            assertThat(response.planId()).isEqualTo(run.getPlanId());
            assertThat(response.kayaSessionId()).isEqualTo("kaya-session");
            assertThat(response.waiting()).isTrue();
            assertThat(response.failureReason()).isEqualTo("VERIFICATION_FAILED");
            assertThat(response.createdAt()).isEqualTo(run.getCreatedAt());
            assertThat(response.startedAt()).isEqualTo(run.getStartedAt());
            assertThat(response.deadlineAt()).isEqualTo(run.getDeadlineAt());
            assertThat(response.finishedAt()).isEqualTo(run.getFinishedAt());
            assertThat(response.workflowPath()).isEqualTo(BUILD_WORKFLOW_PATH);
            assertThat(response.releaseNumber()).isEqualTo(12);
        }

        @Test
        @DisplayName("A run that no Kaya session recorded has no Kaya session id and is not waiting")
        void noKayaSession_isNotWaiting() {
            // Arrange: a queued run no Kaya session recorded.
            AgentRun run = aQueuedBuildRun();

            // Act: the run is mapped without a session.
            AgentRunResponse response = agentRunMapper.toNextResponse(run, "Builder", null);

            // Assert: no session is named and the run does not wait.
            assertThat(response.kayaSessionId()).isNull();
            assertThat(response.waiting()).isFalse();
        }
    }

    @Nested
    @DisplayName("Mapping a page of runs to the rows of the runs list")
    class ToListResponses {

        @Test
        @DisplayName("A failed build with a ticket, session and pull request shows every field of its row")
        void failedBuildWithTicketSessionAndPullRequest_showsEveryField() {
            // Arrange: a build run failed after it opened a pull request whose checks failed.
            AgentRun run = aFailedBuildRun();
            AgentTicketView ticket = aTicketOf(run);
            AgentPullRequest pullRequest = aPullRequestOpenedBy(run);
            pullRequest.setCiState(AgentPullRequestCiState.RED);
            List<AgentRun> runs = List.of(run);
            when(kayaUserQueryService.getDisplayNames(run.getOrganizationId(), Set.of(run.getAgentUserId())))
                    .thenReturn(Map.of(run.getAgentUserId(), "Builder"));
            when(agentTicketReader.findAllByIds(run.getOrganizationId(), Set.of(run.getTicketId())))
                    .thenReturn(Map.of(run.getTicketId(), ticket));
            when(agentRunSessionLinker.sessionsOf(run.getOrganizationId(), runs))
                    .thenReturn(Map.of(run.getId(), new AgentRunSession("kaya-session", true)));

            // Act: the page is mapped with the pull requests of its tickets.
            List<AgentRunListResponse> rows = agentRunMapper.toListResponses(runs, List.of(pullRequest));

            // Assert: the row shows the run, its agent, its ticket's current key, board and title, and the pull request.
            assertThat(rows).hasSize(1);
            AgentRunListResponse row = rows.getFirst();
            assertThat(row.id()).isEqualTo(run.getId());
            assertThat(row.kind()).isEqualTo(AgentRunKind.BUILD);
            assertThat(row.state()).isEqualTo(AgentRunState.FAILED);
            assertThat(row.agentUserId()).isEqualTo(run.getAgentUserId());
            assertThat(row.agentName()).isEqualTo("Builder");
            assertThat(row.ticketId()).isEqualTo(run.getTicketId());
            assertThat(row.ticketKey()).isEqualTo("KZN-311");
            assertThat(row.boardId()).isEqualTo(ticket.boardId());
            assertThat(row.createdAt()).isEqualTo(run.getCreatedAt());
            assertThat(row.startedAt()).isEqualTo(run.getStartedAt());
            assertThat(row.finishedAt()).isEqualTo(run.getFinishedAt());
            assertThat(row.kayaSessionId()).isEqualTo("kaya-session");
            assertThat(row.waiting()).isTrue();
            assertThat(row.pullRequestUrl()).isEqualTo("https://github.com/korurlabs/loop-it/pull/7");
            assertThat(row.queue()).isNull();
            assertThat(row.failureReason()).isEqualTo("VERIFICATION_FAILED");
            assertThat(row.ticketTitle()).isEqualTo("Show why runs fail");
            assertThat(row.pullRequestNumber()).isEqualTo(7);
            assertThat(row.pullRequestState()).isEqualTo(AgentPullRequestState.OPEN);
            assertThat(row.pullRequestCiState()).isEqualTo(AgentPullRequestCiState.RED);
        }

        @Test
        @DisplayName("Two runs of one agent read the agent once, and the ticket a queued build is held for with theirs")
        void twoRunsOfOneAgent_readTheAgentAndTheTicketsOnce() {
            // Arrange: a failed build and a queued build of the same agent; the queued one is held for another ticket.
            AgentRun failedRun = aFailedBuildRun();
            AgentRun queuedRun = aQueuedBuildRun();
            queuedRun.setOrganizationId(failedRun.getOrganizationId());
            queuedRun.setAgentUserId(failedRun.getAgentUserId());
            queuedRun.setFireStatus(RoutineFireStatus.RATE_LIMITED);
            queuedRun.setFireCount(1);
            UUID heldForTicketId = UUID.randomUUID();
            queuedRun.setWaitingForTicketId(heldForTicketId);
            AgentTicketView heldForTicket = new AgentTicketView(heldForTicketId, "KZN-312", "Title", null,
                    AgentTicketStage.IN_PROGRESS, false, UUID.randomUUID(), failedRun.getOrganizationId(), false);
            List<AgentRun> runs = List.of(failedRun, queuedRun);
            UUID organizationId = failedRun.getOrganizationId();
            when(kayaUserQueryService.getDisplayNames(organizationId, Set.of(failedRun.getAgentUserId())))
                    .thenReturn(Map.of(failedRun.getAgentUserId(), "Builder"));
            when(agentTicketReader.findAllByIds(organizationId,
                    Set.of(failedRun.getTicketId(), queuedRun.getTicketId(), heldForTicketId)))
                    .thenReturn(Map.of(heldForTicketId, heldForTicket));

            // Act: the page is mapped without pull requests.
            List<AgentRunListResponse> rows = agentRunMapper.toListResponses(runs, List.of());

            // Assert: both rows carry the agent's name and only the queued one says why it waits.
            assertThat(rows).extracting(AgentRunListResponse::id).containsExactly(failedRun.getId(), queuedRun.getId());
            assertThat(rows).extracting(AgentRunListResponse::agentName).containsExactly("Builder", "Builder");
            assertThat(rows.get(0).queue()).isNull();
            AgentRunQueueResponse queue = rows.get(1).queue();
            assertThat(queue.fireStatus()).isEqualTo(RoutineFireStatus.RATE_LIMITED);
            assertThat(queue.fireCount()).isEqualTo(1);
            assertThat(queue.waitingForTicketId()).isEqualTo(heldForTicketId);
            assertThat(queue.waitingForTicketKey()).isEqualTo("KZN-312");
            verify(kayaUserQueryService).getDisplayNames(organizationId, Set.of(failedRun.getAgentUserId()));
            verify(agentTicketReader).findAllByIds(organizationId,
                    Set.of(failedRun.getTicketId(), queuedRun.getTicketId(), heldForTicketId));
            verify(agentRunSessionLinker).sessionsOf(organizationId, runs);
        }

        @Test
        @DisplayName("A queued run of a removed ticket without session or pull request names none of them")
        void queuedRunWithoutTicketSessionOrPullRequest_namesNoneOfThem() {
            // Arrange: a queued build of a deleted agent whose ticket row was removed, held for no ticket.
            AgentRun run = aQueuedBuildRun();
            run.setTicketId(null);

            // Act: the page is mapped; no lookup finds anything.
            List<AgentRunListResponse> rows = agentRunMapper.toListResponses(List.of(run), List.of());

            // Assert: nothing is named for the agent, the ticket, the session or a pull request.
            AgentRunListResponse row = rows.getFirst();
            assertThat(row.ticketId()).isNull();
            assertThat(row.ticketKey()).isNull();
            assertThat(row.boardId()).isNull();
            assertThat(row.ticketTitle()).isNull();
            assertThat(row.kayaSessionId()).isNull();
            assertThat(row.waiting()).isFalse();
            assertThat(row.agentName()).isNull();
            assertThat(row.failureReason()).isNull();
            assertThat(row.pullRequestUrl()).isNull();
            assertThat(row.pullRequestNumber()).isNull();
            assertThat(row.pullRequestState()).isNull();
            assertThat(row.pullRequestCiState()).isNull();
            assertThat(row.queue().waitingForTicketId()).isNull();
            assertThat(row.queue().waitingForTicketKey()).isNull();
        }

        @Test
        @DisplayName("A run that opened no pull request shows none, even when its ticket has one")
        void runThatOpenedNoPullRequest_showsNoneEvenWhenItsTicketHasOne() {
            // Arrange: an ended plan run; another run of the same ticket opened a pull request.
            AgentRun planRun = aFailedBuildRun();
            planRun.setKind(AgentRunKind.PLAN);
            AgentPullRequest pullRequestOfAnotherRun = AgentPullRequestMocks.openPullRequest(
                    planRun.getOrganizationId(), planRun.getTicketId(), UUID.randomUUID());

            // Act: the page is mapped with the ticket's pull request.
            List<AgentRunListResponse> rows = agentRunMapper.toListResponses(List.of(planRun),
                    List.of(pullRequestOfAnotherRun));

            // Assert: the plan run's row names no pull request.
            AgentRunListResponse row = rows.getFirst();
            assertThat(row.pullRequestUrl()).isNull();
            assertThat(row.pullRequestNumber()).isNull();
            assertThat(row.pullRequestState()).isNull();
            assertThat(row.pullRequestCiState()).isNull();
        }

        @Test
        @DisplayName("An empty page has no rows")
        void emptyPage_hasNoRows() {
            // Act: an empty page is mapped.
            List<AgentRunListResponse> rows = agentRunMapper.toListResponses(List.of(), List.of());

            // Assert: no rows.
            assertThat(rows).isEmpty();
        }
    }

    @Nested
    @DisplayName("Explaining why a queued run has not started yet")
    class ToQueueResponse {

        @Test
        @DisplayName("A build held for another ticket names that ticket by key, with the latest fire answer and count")
        void buildHeldForAnotherTicket_namesThatTicketByKey() {
            // Arrange
            // A queued build was rate-limited once and is held for a ticket that changes the same files.
            AgentRun run = aQueuedBuildRun();
            run.setFireStatus(RoutineFireStatus.RATE_LIMITED);
            run.setFireCount(1);
            UUID heldForTicketId = UUID.randomUUID();
            run.setWaitingForTicketId(heldForTicketId);
            AgentTicketView heldForTicket = new AgentTicketView(heldForTicketId, "KZN-312", "Title", null,
                    AgentTicketStage.IN_PROGRESS, false, UUID.randomUUID(), UUID.randomUUID(), false);

            // Act: the queue of the run is mapped with the ticket it is held for.
            AgentRunQueueResponse queue = agentRunMapper.toQueueResponse(run, heldForTicket);

            // Assert: the queue names the fire answer, the count and the ticket by id and key.
            assertThat(queue.fireStatus()).isEqualTo(RoutineFireStatus.RATE_LIMITED);
            assertThat(queue.fireCount()).isEqualTo(1);
            assertThat(queue.waitingForTicketId()).isEqualTo(heldForTicketId);
            assertThat(queue.waitingForTicketKey()).isEqualTo("KZN-312");
        }

        @Test
        @DisplayName("A run held for no ticket and never fired names no ticket and no fire answer")
        void noWaitingTicket_leavesTheKeyNull() {
            // Arrange: a queued run that was never fired and waits for no ticket.
            AgentRun run = aQueuedBuildRun();

            // Act: the queue of the run is mapped without a ticket.
            AgentRunQueueResponse queue = agentRunMapper.toQueueResponse(run, null);

            // Assert: no ticket is named, no fire answer is given and no fire was counted.
            assertThat(queue.waitingForTicketId()).isNull();
            assertThat(queue.waitingForTicketKey()).isNull();
            assertThat(queue.fireStatus()).isNull();
            assertThat(queue.fireCount()).isZero();
        }
    }

    @Nested
    @DisplayName("Answering the submit of a plan version")
    class ToPlanVersionResponse {

        @Test
        @DisplayName("The answer names the stored version, its plan, number, content hash and review state")
        void storedVersion_namesEveryField() {
            // Arrange: a stored version waiting for review.
            AgentPlanVersion row = aPlanVersionRow(new String[] {"src/"});
            AgentPlanVersionView plan = new AgentPlanVersionView(row, "# Plan", "a".repeat(64), PlanReviewState.OPEN,
                    null, List.of());

            // Act: the version is mapped to the answer of its submit.
            AgentPlanVersionResponse answer = agentRunMapper.toPlanVersionResponse(plan);

            // Assert: every field of the stored version is named.
            assertThat(answer.id()).isEqualTo(row.getId());
            assertThat(answer.planId()).isEqualTo(row.getPlanId());
            assertThat(answer.versionNumber()).isEqualTo(2);
            assertThat(answer.sha256()).isEqualTo("a".repeat(64));
            assertThat(answer.reviewState()).isEqualTo(PlanReviewState.OPEN);
        }
    }

    @Nested
    @DisplayName("Answering the review the reviewer agent posted")
    class ToReviewResponse {

        @Test
        @DisplayName("The answer names the review GitHub stored, its state and link, and what became of auto-merge")
        void storedReview_namesEveryField() {
            // Arrange: an approving review GitHub stored for the reviewer agent.
            GithubReviewPayload review = new GithubReviewPayload(42L, "reviewer-agent-1", "User", "APPROVED",
                    "Looks good", AgentPullRequestMocks.HEAD_SHA,
                    "https://github.com/korurlabs/loop-it/pull/7#review-42", Instant.parse("2026-12-01T12:00:00Z"));

            // Act: the review is mapped with auto-merge turned on.
            AgentReviewResponse answer = agentRunMapper.toReviewResponse(review, AgentReviewAutoMerge.ENABLED);

            // Assert: the review's id, state and link, and the auto-merge outcome are named.
            assertThat(answer.reviewId()).isEqualTo(42L);
            assertThat(answer.state()).isEqualTo("APPROVED");
            assertThat(answer.url()).isEqualTo("https://github.com/korurlabs/loop-it/pull/7#review-42");
            assertThat(answer.autoMerge()).isEqualTo(AgentReviewAutoMerge.ENABLED);
        }
    }

    @Nested
    @DisplayName("Showing a plan version on the ticket's runs")
    class ToPlanResponse {

        @Test
        @DisplayName("A decided version shows every field, who decided it, when and why, and the text its run read")
        void decidedVersion_showsEveryField() {
            // Arrange
            // A version sent back by Ada Lovelace, stored by a plan run that read the ticket's earlier text.
            AgentPlanVersion row = aPlanVersionRow(new String[] {"src/", "docs/"});
            PlanFeedbackResponse sentBack = aFeedbackItem(PlanFeedbackDecision.REQUEST_CHANGES, "Keep the old lookup.",
                    null, null, null);
            AgentPlanVersionView plan = new AgentPlanVersionView(row, "# Plan", "b".repeat(64),
                    PlanReviewState.CHANGES_REQUESTED, sentBack, List.of(sentBack));
            User decider = aUserNamed("Ada", "Lovelace");
            AgentRun planRun = aFailedBuildRun();

            // Act: the version is mapped with its decider and its plan run, after the ticket changed.
            AgentPlanResponse shown = agentRunMapper.toPlanResponse(plan, decider, planRun, true);

            // Assert: every field is shown, with the decision and the ticket text the run read.
            assertThat(shown.id()).isEqualTo(row.getId());
            assertThat(shown.planId()).isEqualTo(row.getPlanId());
            assertThat(shown.versionNumber()).isEqualTo(2);
            assertThat(shown.repositoryFullName()).isEqualTo("korurlabs/loop-it");
            assertThat(shown.content()).isEqualTo("# Plan");
            assertThat(shown.sha256()).isEqualTo("b".repeat(64));
            assertThat(shown.fileScope()).containsExactly("src/", "docs/");
            assertThat(shown.reviewState()).isEqualTo(PlanReviewState.CHANGES_REQUESTED);
            assertThat(shown.decidedByFirstName()).isEqualTo("Ada");
            assertThat(shown.decidedByLastName()).isEqualTo("Lovelace");
            assertThat(shown.decidedAt()).isEqualTo(sentBack.createdAt());
            assertThat(shown.decisionComment()).isEqualTo("Keep the old lookup.");
            assertThat(shown.createdAt()).isEqualTo(row.getCreatedAt());
            assertThat(shown.ticketChanged()).isTrue();
            assertThat(shown.servedTitle()).isEqualTo("Show why a run failed");
            assertThat(shown.servedDescription()).isEqualTo("The runs list names the reason.");
        }

        @Test
        @DisplayName("An undecided version whose plan run is gone names no decider, decision or served text")
        void undecidedVersionWithoutPlanRun_namesNoDecisionOrServedText() {
            // Arrange: an undecided version stored without a file scope, whose plan run is gone.
            AgentPlanVersion row = aPlanVersionRow(null);
            AgentPlanVersionView plan = new AgentPlanVersionView(row, "# Plan", "b".repeat(64), PlanReviewState.OPEN,
                    null, List.of());

            // Act: the version is mapped without a decider and without a plan run.
            AgentPlanResponse shown = agentRunMapper.toPlanResponse(plan, null, null, false);

            // Assert: the scope is empty and no decision or served text is named.
            assertThat(shown.fileScope()).isEmpty();
            assertThat(shown.decidedByFirstName()).isNull();
            assertThat(shown.decidedByLastName()).isNull();
            assertThat(shown.decidedAt()).isNull();
            assertThat(shown.decisionComment()).isNull();
            assertThat(shown.servedTitle()).isNull();
            assertThat(shown.servedDescription()).isNull();
            assertThat(shown.ticketChanged()).isFalse();
        }

        @Test
        @DisplayName("A decider without a profile is named by neither first nor last name")
        void deciderWithoutProfile_namesNoDecider() {
            // Arrange: a version approved by a user who has no profile.
            PlanFeedbackResponse approval = aFeedbackItem(PlanFeedbackDecision.APPROVE, null, null, null, null);
            AgentPlanVersionView plan = new AgentPlanVersionView(aPlanVersionRow(null), "# Plan", "b".repeat(64),
                    PlanReviewState.APPROVED, approval, List.of(approval));
            User decider = User.builder().id(UUID.randomUUID()).email(EMAIL).profile(null).build();

            // Act: the version is mapped with that decider.
            AgentPlanResponse shown = agentRunMapper.toPlanResponse(plan, decider, null, false);

            // Assert: no name is shown, but the decision time is.
            assertThat(shown.decidedByFirstName()).isNull();
            assertThat(shown.decidedByLastName()).isNull();
            assertThat(shown.decidedAt()).isEqualTo(approval.createdAt());
        }
    }

    @Nested
    @DisplayName("Showing the pull request of a ticket's runs")
    class ToPullRequestResponse {

        @Test
        @DisplayName("The pull request shows every field, the pushes used, the limit and the conflict head")
        void pullRequestWithPushesAndConflict_showsEveryField() {
            // Arrange: a pull request with three pushes, green checks and a reported merge conflict.
            AgentPullRequest pullRequest = aPullRequestOpenedBy(aQueuedBuildRun());
            pullRequest.setAuthorLogin("oba-agent-1");
            pullRequest.setCiState(AgentPullRequestCiState.GREEN);
            pullRequest.setFixRunsUsed(3);
            pullRequest.setConflictHeadSha(AgentPullRequestMocks.OTHER_SHA);

            // Act: the pull request is mapped with a limit of ten pushes.
            AgentPullRequestResponse shown = agentRunMapper.toPullRequestResponse(pullRequest, 10);

            // Assert: every field is shown, with both counts and the conflict head.
            assertThat(shown.repositoryFullName()).isEqualTo(AgentPullRequestMocks.REPOSITORY);
            assertThat(shown.number()).isEqualTo(7);
            assertThat(shown.url()).isEqualTo("https://github.com/korurlabs/loop-it/pull/7");
            assertThat(shown.headBranch()).isEqualTo(AgentPullRequestMocks.HEAD_BRANCH);
            assertThat(shown.headSha()).isEqualTo(AgentPullRequestMocks.HEAD_SHA);
            assertThat(shown.authorLogin()).isEqualTo("oba-agent-1");
            assertThat(shown.state()).isEqualTo(AgentPullRequestState.OPEN);
            assertThat(shown.ciState()).isEqualTo(AgentPullRequestCiState.GREEN);
            assertThat(shown.fixRunsUsed()).isEqualTo(3);
            assertThat(shown.maxFixRuns()).isEqualTo(10);
            assertThat(shown.conflictHeadSha()).isEqualTo(AgentPullRequestMocks.OTHER_SHA);
        }

        @Test
        @DisplayName("A pull request without a conflict report shows no conflict head")
        void pullRequestWithoutConflict_showsNoConflictHead() {
            // Arrange: a freshly linked pull request.
            AgentPullRequest pullRequest = aPullRequestOpenedBy(aQueuedBuildRun());

            // Act: the pull request is mapped.
            AgentPullRequestResponse shown = agentRunMapper.toPullRequestResponse(pullRequest, 10);

            // Assert: no conflict head is shown.
            assertThat(shown.conflictHeadSha()).isNull();
        }
    }

    @Nested
    @DisplayName("Serving a plan version in a brief")
    class ToPlanVersionRef {

        @Test
        @DisplayName("A version sent back serves every field and all feedback in order, line comments included")
        void versionWithCommentsAndADecision_servesEveryFieldAndAllFeedback() {
            // Arrange: a version with a line comment and a request for changes.
            PlanFeedbackResponse lineComment = aFeedbackItem(PlanFeedbackDecision.COMMENT, "Name the lookup.", 2, 3,
                    "Change the lookup.");
            PlanFeedbackResponse sentBack = aFeedbackItem(PlanFeedbackDecision.REQUEST_CHANGES, "Keep the old lookup.",
                    null, null, null);
            AgentPlanVersion row = aPlanVersionRow(new String[] {"src/"});

            // Act: the version is mapped as a brief serves it.
            AgentPlanVersionRef ref = agentRunMapper.toPlanVersionRef(new AgentPlanVersionView(row, "# Plan",
                    "a".repeat(64), PlanReviewState.CHANGES_REQUESTED, sentBack, List.of(lineComment, sentBack)));

            // Assert: every field is served, with the line comment's range and quote.
            assertThat(ref.versionNumber()).isEqualTo(2);
            assertThat(ref.repository()).isEqualTo("korurlabs/loop-it");
            assertThat(ref.content()).isEqualTo("# Plan");
            assertThat(ref.sha256()).isEqualTo("a".repeat(64));
            assertThat(ref.fileScope()).containsExactly("src/");
            assertThat(ref.reviewState()).isEqualTo(PlanReviewState.CHANGES_REQUESTED);
            assertThat(ref.feedback()).containsExactly(lineComment, sentBack);
            assertThat(ref.feedback().getFirst().lineStart()).isEqualTo(2);
            assertThat(ref.feedback().getFirst().lineEnd()).isEqualTo(3);
            assertThat(ref.feedback().getFirst().quote()).isEqualTo("Change the lookup.");
        }

        @Test
        @DisplayName("An older version without a review state of its own still serves the approval it got")
        void olderVersionApproved_servesNoReviewStateButItsApproval() {
            // Arrange: an older approved version, stored without a file scope.
            PlanFeedbackResponse approval = aFeedbackItem(PlanFeedbackDecision.APPROVE, null, null, null, null);
            AgentPlanVersion row = aPlanVersionRow(null);

            // Act: the version is mapped as a brief serves it.
            AgentPlanVersionRef ref = agentRunMapper.toPlanVersionRef(new AgentPlanVersionView(row, "# Plan",
                    "a".repeat(64), null, approval, List.of(approval)));

            // Assert: no review state, an empty scope, and the approval as its feedback.
            assertThat(ref.reviewState()).isNull();
            assertThat(ref.fileScope()).isEmpty();
            assertThat(ref.feedback()).containsExactly(approval);
        }
    }

    @Nested
    @DisplayName("Serving the earlier plan versions of a ticket in a brief")
    class ToPlanVersionRefs {

        @Test
        @DisplayName("Every version is served, in the order given")
        void twoVersions_areServedInOrder() {
            // Arrange: the first and the second version of a ticket's plan.
            AgentPlanVersion first = aPlanVersionRow(null);
            first.setVersionNumber(1);
            AgentPlanVersion second = aPlanVersionRow(null);
            List<AgentPlanVersionView> plans = List.of(
                    new AgentPlanVersionView(first, "# One", "a".repeat(64), null, null, List.of()),
                    new AgentPlanVersionView(second, "# Two", "b".repeat(64), PlanReviewState.OPEN, null, List.of()));

            // Act: the versions are mapped as a brief serves them.
            List<AgentPlanVersionRef> refs = agentRunMapper.toPlanVersionRefs(plans);

            // Assert: both versions are served, first one first.
            assertThat(refs).extracting(AgentPlanVersionRef::versionNumber).containsExactly(1, 2);
            assertThat(refs).extracting(AgentPlanVersionRef::content).containsExactly("# One", "# Two");
        }
    }

    @Nested
    @DisplayName("Serving what a person asked of the agent")
    class ToChatInputRef {

        @Test
        @DisplayName("A chat input serves its author's name, its text and when it was given")
        void chatInput_servesEveryField() {
            // Arrange: Ada asked the agent to keep the old lookup.
            AgentChatInput input = aChatInput("Ada", "Keep the old lookup.");

            // Act: the input is mapped as a brief serves it.
            AgentChatInputRef ref = agentRunMapper.toChatInputRef(input);

            // Assert: the author, the text and the time are served.
            assertThat(ref.authorName()).isEqualTo("Ada");
            assertThat(ref.text()).isEqualTo("Keep the old lookup.");
            assertThat(ref.givenAt()).isEqualTo(input.getCreatedAt());
        }
    }

    @Nested
    @DisplayName("Serving the chat inputs of a ticket")
    class ToChatInputRefs {

        @Test
        @DisplayName("Every chat input is served, in the order given")
        void twoInputs_areServedInOrder() {
            // Arrange: two inputs, oldest first.
            List<AgentChatInput> inputs = List.of(aChatInput("Ada", "First"), aChatInput("Bo", "Second"));

            // Act: the inputs are mapped as a brief serves them.
            List<AgentChatInputRef> refs = agentRunMapper.toChatInputRefs(inputs);

            // Assert: both inputs are served in the same order.
            assertThat(refs).extracting(AgentChatInputRef::text).containsExactly("First", "Second");
            assertThat(refs).extracting(AgentChatInputRef::authorName).containsExactly("Ada", "Bo");
        }
    }

    @Nested
    @DisplayName("Serving the ticket of a started run")
    class ToTicketRef {

        @Test
        @DisplayName("The ticket serves its id, key and board with the title and description the run served")
        void startedRun_servesTheTextTheRunServed() {
            // Arrange: a started run whose ticket text changed since it started.
            AgentRun run = aFailedBuildRun();
            AgentTicketView ticket = aTicketOf(run);

            // Act: the ticket is mapped with the run.
            AgentTicketRef ref = agentRunMapper.toTicketRef(ticket, run);

            // Assert: the run's served text is used, never the ticket's current text.
            assertThat(ref.id()).isEqualTo(ticket.id());
            assertThat(ref.key()).isEqualTo("KZN-311");
            assertThat(ref.title()).isEqualTo("Show why a run failed");
            assertThat(ref.description()).isEqualTo("The runs list names the reason.");
            assertThat(ref.boardId()).isEqualTo(ticket.boardId());
        }
    }

    @Nested
    @DisplayName("Naming a user in a run's public comments")
    class ToDisplayName {

        @Test
        @DisplayName("A user with a first and a last name shows both, joined by a space, trimmed")
        void firstAndLastName_joinsThem() {
            // Act: the name of a user with both names, padded with spaces, is built.
            String displayName = agentRunMapper.toDisplayName(aUserNamed(" Ada ", "Lovelace"));

            // Assert: both names show, trimmed.
            assertThat(displayName).isEqualTo("Ada Lovelace");
        }

        @Test
        @DisplayName("A user with only a first name shows it, as an agent keeps its name there")
        void onlyFirstName_returnsTheFirstName() {
            // Act: the name of an agent with only a first name is built.
            String displayName = agentRunMapper.toDisplayName(aUserNamed("Builder", null));

            // Assert: the first name shows alone.
            assertThat(displayName).isEqualTo("Builder");
        }

        @Test
        @DisplayName("A user whose first name is blank shows only the last name")
        void onlyLastName_returnsTheLastName() {
            // Act: the name of a user with a blank first name is built.
            String displayName = agentRunMapper.toDisplayName(aUserNamed(" ", "Lovelace"));

            // Assert: only the last name shows.
            assertThat(displayName).isEqualTo("Lovelace");
        }

        @Test
        @DisplayName("A user without a name shows the generic label and never the email address")
        void profileWithoutName_returnsTheGenericLabelAndNoEmail() {
            // Act: the name of a user with no first name and a blank last name is built.
            String displayName = agentRunMapper.toDisplayName(aUserNamed(null, "  "));

            // Assert: the generic label shows, with no email address or at sign in it.
            assertThat(displayName).isEqualTo(AgentRunConstant.UNNAMED_USER_DISPLAY_NAME);
            assertThat(displayName).doesNotContain(EMAIL).doesNotContain("@");
        }

        @Test
        @DisplayName("A user without a profile shows the generic label instead of the email address")
        void noProfile_returnsTheGenericLabel() {
            // Arrange: a user who has no profile.
            User user = User.builder().id(UUID.randomUUID()).email(EMAIL).profile(null).build();

            // Act: the user's name is built.
            String displayName = agentRunMapper.toDisplayName(user);

            // Assert: the generic label shows.
            assertThat(displayName).isEqualTo(AgentRunConstant.UNNAMED_USER_DISPLAY_NAME);
        }

        @Test
        @DisplayName("A first name that is an email address is skipped and never shown")
        void emailAsFirstName_skipsItAndNeverShowsTheEmail() {
            // Arrange
            // An identity provider can copy the email address into the name when the account has no name.
            User withoutLastName = aUserNamed(EMAIL, null);
            User withLastName = aUserNamed(EMAIL, "Lovelace");

            // Act: both users' names are built.
            String aloneName = agentRunMapper.toDisplayName(withoutLastName);
            String withLastNameName = agentRunMapper.toDisplayName(withLastName);

            // Assert: alone it shows the generic label, and next to a last name only the last name shows.
            assertThat(aloneName).isEqualTo(AgentRunConstant.UNNAMED_USER_DISPLAY_NAME);
            assertThat(withLastNameName).isEqualTo("Lovelace");
        }
    }

    @Nested
    @DisplayName("Offering an agent to pick")
    class ToAgentRef {

        @Test
        @DisplayName("An agent is offered by its id and the name its runs show")
        void agent_isOfferedByIdAndDisplayName() {
            // Arrange: an agent named Builder.
            User agent = aUserNamed("Builder", null);

            // Act: the agent is mapped to a pick.
            AgentRef ref = agentRunMapper.toAgentRef(agent);

            // Assert: the pick carries the agent's id and name.
            assertThat(ref.id()).isEqualTo(agent.getId());
            assertThat(ref.name()).isEqualTo("Builder");
        }
    }
}
