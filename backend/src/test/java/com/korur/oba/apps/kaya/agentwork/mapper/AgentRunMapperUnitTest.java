package com.korur.oba.apps.kaya.agentwork.mapper;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

// 3. Java SDK
import java.time.Instant;
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kaya.agentwork.constant.AgentRunConstant;
import com.korur.oba.apps.kaya.agentwork.dto.AgentPlanVersionView;
import com.korur.oba.apps.kaya.agentwork.dto.response.AgentPlanVersionRef;
import com.korur.oba.apps.kaya.agentwork.dto.AgentRunSession;
import com.korur.oba.apps.kaya.agentwork.dto.response.AgentPullRequestResponse;
import com.korur.oba.apps.kaya.agentwork.dto.response.AgentRunListResponse;
import com.korur.oba.apps.kaya.agentwork.dto.response.AgentRunQueueResponse;
import com.korur.oba.apps.kaya.agentwork.dto.response.AgentRunResponse;
import com.korur.oba.apps.kaya.agentwork.entity.AgentPlanVersion;
import com.korur.oba.apps.kaya.agentwork.entity.AgentPullRequest;
import com.korur.oba.apps.kaya.agentwork.entity.AgentRun;
import com.korur.oba.apps.kaya.agentwork.enums.AgentRunKind;
import com.korur.oba.apps.kaya.agentwork.enums.AgentRunState;
import com.korur.oba.apps.kaya.agentwork.mock_data.AgentPullRequestMocks;
import com.korur.oba.apps.kaya.plan.dto.response.PlanFeedbackResponse;
import com.korur.oba.apps.kaya.plan.dto.response.embedded.PlanReferenceResponse;
import com.korur.oba.apps.kaya.plan.enums.PlanFeedbackDecision;
import com.korur.oba.apps.kaya.plan.enums.PlanReviewState;
import com.korur.oba.connect.routine.core.enums.RoutineFireStatus;
import com.korur.oba.shrine.agent.dto.AgentTicketView;
import com.korur.oba.shrine.agent.enums.AgentTicketStage;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.identity.entity.embedded.UserProfile;

/**
 * The display name of a run's agent and owner reaches comments on public GitHub repositories, so it is
 * never the user's email address. A run response carries the agent name its caller read, and none for a
 * deleted agent. A plan version a brief serves carries every feedback people gave on it, so a plan run that
 * plans again answers all of it.
 */
class AgentRunMapperUnitTest {

    private static final String EMAIL = "member@example.com";

    private AgentRunMapper agentRunMapper;

    @BeforeEach
    void setUp() {
        agentRunMapper = new AgentRunMapperImpl();
    }

    private static User userNamed(String firstName, String lastName) {
        UserProfile profile = new UserProfile();
        profile.setFirstName(firstName);
        profile.setLastName(lastName);
        return User.builder().id(UUID.randomUUID()).email(EMAIL).profile(profile).build();
    }

    /**
     * A user with a first and a last name shows both, joined by a space, with the spaces around each name trimmed.
     */
    @Test
    void toDisplayName_firstAndLastName_joinsThem() {
        assertThat(agentRunMapper.toDisplayName(userNamed(" Ada ", "Lovelace"))).isEqualTo("Ada Lovelace");
    }

    /**
     * A user whose first name is blank shows only the last name.
     */
    @Test
    void toDisplayName_onlyLastName_returnsTheLastName() {
        assertThat(agentRunMapper.toDisplayName(userNamed(" ", "Lovelace"))).isEqualTo("Lovelace");
    }

    /**
     * A user whose profile has no first name and a blank last name shows the generic label
     * {@link AgentRunConstant#UNNAMED_USER_DISPLAY_NAME}, with no email address and no at sign in it, because the name
     * reaches comments on public GitHub repositories.
     */
    @Test
    void toDisplayName_profileWithoutName_returnsTheGenericLabelAndNoEmail() {
        String displayName = agentRunMapper.toDisplayName(userNamed(null, "  "));

        assertThat(displayName).isEqualTo(AgentRunConstant.UNNAMED_USER_DISPLAY_NAME);
        assertThat(displayName).doesNotContain(EMAIL).doesNotContain("@");
    }

    /**
     * A user without a profile shows the generic label {@link AgentRunConstant#UNNAMED_USER_DISPLAY_NAME} instead of
     * the email address.
     */
    @Test
    void toDisplayName_noProfile_returnsTheGenericLabelAndNoEmail() {
        User user = User.builder().id(UUID.randomUUID()).email(EMAIL).profile(null).build();

        assertThat(agentRunMapper.toDisplayName(user)).isEqualTo(AgentRunConstant.UNNAMED_USER_DISPLAY_NAME);
    }

    // An identity provider can copy the email address into the name when the account has no name.
    /**
     * A first name that is the email address is skipped: alone it shows the generic label, and with a last name only
     * the last name shows.
     */
    @Test
    void toDisplayName_emailAsFirstName_skipsItAndNeverShowsTheEmail() {
        assertThat(agentRunMapper.toDisplayName(userNamed(EMAIL, null)))
                .isEqualTo(AgentRunConstant.UNNAMED_USER_DISPLAY_NAME);
        assertThat(agentRunMapper.toDisplayName(userNamed(EMAIL, "Lovelace"))).isEqualTo("Lovelace");
    }

    private static AgentRun run(UUID agentUserId) {
        return AgentRun.builder()
                .id(UUID.randomUUID())
                .ticketId(UUID.randomUUID())
                .agentUserId(agentUserId)
                .kind(AgentRunKind.BUILD)
                .state(AgentRunState.QUEUED)
                .createdAt(Instant.parse("2026-11-30T09:00:00Z"))
                .build();
    }

    /**
     * A run response carries the agent name its caller passed, the run's agent id, id and kind, and the Kaya session id
     * with the session's waiting flag.
     */
    @Test
    void toResponse_runWithItsAgentsName_carriesTheNameAndTheRun() {
        UUID agentId = UUID.randomUUID();
        AgentRun run = run(agentId);

        AgentRunResponse response = agentRunMapper.toResponse(run, "Builder", new AgentRunSession("kaya-session", true));

        assertThat(response.agentUserId()).isEqualTo(agentId);
        assertThat(response.agentName()).isEqualTo("Builder");
        assertThat(response.id()).isEqualTo(run.getId());
        assertThat(response.kind()).isEqualTo(AgentRunKind.BUILD);
        assertThat(response.kayaSessionId()).isEqualTo("kaya-session");
        assertThat(response.waiting()).isTrue();
    }

    /**
     * The run a session may start next leaves out its session link, which names the only session that may start it,
     * and keeps the rest of the run.
     */
    @Test
    void toNextResponse_runWithASessionLink_leavesTheLinkOut() {
        AgentRun run = run(UUID.randomUUID());
        run.setSessionUrl("https://claude.ai/code/session_01Fired");

        AgentRunResponse response = agentRunMapper.toNextResponse(run, "Builder", null);

        assertThat(response.sessionUrl()).isNull();
        assertThat(response.id()).isEqualTo(run.getId());
        assertThat(response.agentName()).isEqualTo("Builder");
        assertThat(response.workflowPath()).isEqualTo(".agents/workflows/agent-run-build.md");
    }

    /**
     * A run that no Kaya session recorded has no Kaya session id and is not waiting.
     */
    @Test
    void toResponse_noKayaSession_isNotWaiting() {
        AgentRunResponse response = agentRunMapper.toResponse(run(UUID.randomUUID()), null, null);

        assertThat(response.kayaSessionId()).isNull();
        assertThat(response.waiting()).isFalse();
    }

    /**
     * A row of the runs list carries the run's id and creation time, the agent name, the ticket's id, key and board,
     * the Kaya session with its waiting flag, the pull request URL, and why the queued run has not started yet.
     */
    @Test
    void toListResponse_runWithTicketSessionAndPullRequest_carriesThemAll() {
        User agent = userNamed("Builder", null);
        AgentRun run = run(agent.getId());
        AgentTicketView ticket = new AgentTicketView(run.getTicketId(), "KZN-311", "Title", null,
                AgentTicketStage.IN_PROGRESS, false, UUID.randomUUID(), run.getOrganizationId(), false);

        AgentRunQueueResponse queue = new AgentRunQueueResponse(RoutineFireStatus.FIRED, 1, null, null);

        AgentRunListResponse response = agentRunMapper.toListResponse(run, "Builder", ticket,
                new AgentRunSession("kaya-session", true), "https://github.com/acme/app/pull/7", queue);

        assertThat(response.id()).isEqualTo(run.getId());
        assertThat(response.agentName()).isEqualTo("Builder");
        assertThat(response.ticketId()).isEqualTo(run.getTicketId());
        assertThat(response.ticketKey()).isEqualTo("KZN-311");
        assertThat(response.boardId()).isEqualTo(ticket.boardId());
        assertThat(response.kayaSessionId()).isEqualTo("kaya-session");
        assertThat(response.waiting()).isTrue();
        assertThat(response.pullRequestUrl()).isEqualTo("https://github.com/acme/app/pull/7");
        assertThat(response.createdAt()).isEqualTo(run.getCreatedAt());
        assertThat(response.queue()).isEqualTo(queue);
    }

    /**
     * A row whose ticket row was removed, with no Kaya session and no agent name, leaves the ticket key, board, session
     * id and agent name null and is not waiting.
     */
    @Test
    void toListResponse_removedTicketAndNoSession_leavesThemNull() {
        AgentRun run = run(UUID.randomUUID());

        AgentRunListResponse response = agentRunMapper.toListResponse(run, null, null, null, null, null);

        assertThat(response.ticketKey()).isNull();
        assertThat(response.boardId()).isNull();
        assertThat(response.kayaSessionId()).isNull();
        assertThat(response.waiting()).isFalse();
        assertThat(response.agentName()).isNull();
    }

    /**
     * A run of a deleted agent carries no agent name but still carries the agent's id.
     */
    @Test
    void toResponse_deletedAgent_carriesNoNameButKeepsTheAgentId() {
        UUID deletedAgentId = UUID.randomUUID();

        AgentRunResponse response = agentRunMapper.toResponse(run(deletedAgentId), null, null);

        assertThat(response.agentName()).isNull();
        assertThat(response.agentUserId()).isEqualTo(deletedAgentId);
    }

    private static PlanFeedbackResponse feedback(PlanFeedbackDecision decision, String comment, Integer lineStart,
                                                 Integer lineEnd, String quote) {
        return new PlanFeedbackResponse(UUID.randomUUID(), 1, new PlanReferenceResponse(UUID.randomUUID(), "Ada"),
                decision, comment, lineStart, lineEnd, quote, Instant.parse("2026-12-01T10:00:00Z"), null, null);
    }

    /**
     * A plan version a brief serves carries its CHANGES_REQUESTED review state and every feedback item in order, the
     * line comment with its line range and quote included, so a plan run that plans again can answer all of it.
     */
    @Test
    void toPlanVersionRef_versionWithCommentsAndADecision_carriesItsReviewStateAndAllFeedback() {
        PlanFeedbackResponse lineComment = feedback(PlanFeedbackDecision.COMMENT, "Name the lookup.", 2, 3,
                "Change the lookup.");
        PlanFeedbackResponse sentBack = feedback(PlanFeedbackDecision.REQUEST_CHANGES, "Keep the old lookup.", null,
                null, null);
        AgentPlanVersion row = AgentPlanVersion.builder().id(UUID.randomUUID()).versionNumber(1)
                .fileScope(new String[] {"src/"}).build();

        AgentPlanVersionRef ref = agentRunMapper.toPlanVersionRef(new AgentPlanVersionView(row, "# Plan",
                "a".repeat(64), PlanReviewState.CHANGES_REQUESTED, sentBack, List.of(lineComment, sentBack)));

        assertThat(ref.reviewState()).isEqualTo(PlanReviewState.CHANGES_REQUESTED);
        assertThat(ref.feedback()).containsExactly(lineComment, sentBack);
        assertThat(ref.feedback().get(0).lineStart()).isEqualTo(2);
        assertThat(ref.feedback().get(0).lineEnd()).isEqualTo(3);
        assertThat(ref.feedback().get(0).quote()).isEqualTo("Change the lookup.");
    }

    /**
     * An older version, which has no review state of its own, carries no review state in a brief but still carries the
     * approval it got as its feedback.
     */
    @Test
    void toPlanVersionRef_olderVersionApproved_carriesNoReviewStateButItsApproval() {
        PlanFeedbackResponse approval = feedback(PlanFeedbackDecision.APPROVE, null, null, null, null);
        AgentPlanVersion row = AgentPlanVersion.builder().id(UUID.randomUUID()).versionNumber(1).build();

        AgentPlanVersionRef ref = agentRunMapper.toPlanVersionRef(new AgentPlanVersionView(row, "# Plan",
                "a".repeat(64), null, approval, List.of(approval)));

        assertThat(ref.reviewState()).isNull();
        assertThat(ref.feedback()).containsExactly(approval);
    }

    /**
     * Why a QUEUED run has not started yet: the answer to its latest fire, the fires counted against its limit, and
     * the ticket a build is held for.
     */
    @Nested
    @DisplayName("Explaining why a queued run has not started yet")
    class ToQueueResponse {

        /**
         * A build held for another ticket names that ticket by id and key, next to its fire answer and count.
         */
        @Test
        @DisplayName("A build held for another ticket names that ticket by key, with the latest fire answer and count")
        void buildHeldForAnotherTicket_namesThatTicketByKey() {
            // Arrange
            // A queued build was rate-limited once and is held for a ticket that changes the same files.
            AgentRun run = run(UUID.randomUUID());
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

        /**
         * A run held for no ticket, and never fired, names no ticket and no fire answer.
         */
        @Test
        @DisplayName("A run held for no ticket and never fired names no ticket and no fire answer")
        void noWaitingTicket_leavesTheKeyNull() {
            // Arrange: a queued run that was never fired and waits for no ticket.
            AgentRun run = run(UUID.randomUUID());

            // Act: the queue of the run is mapped without a ticket.
            AgentRunQueueResponse queue = agentRunMapper.toQueueResponse(run, null);

            // Assert: no ticket is named, no fire answer is given and no fire was counted.
            assertThat(queue.waitingForTicketId()).isNull();
            assertThat(queue.waitingForTicketKey()).isNull();
            assertThat(queue.fireStatus()).isNull();
            assertThat(queue.fireCount()).isZero();
        }
    }

    /**
     * The pull request of a ticket's runs, with how many of the pushes it may get were used.
     */
    @Nested
    @DisplayName("Showing the pull request of a ticket's runs")
    class ToPullRequestResponse {

        /**
         * The pull request carries the pushes GitHub reported and the configured limit, so a person sees how close
         * the agent is to handing the ticket back.
         */
        @Test
        @DisplayName("The pull request shows the pushes used and the pushes it may get")
        void pullRequestWithPushes_showsBothCounts() {
            // Arrange: a pull request that got three pushes since it was linked.
            AgentPullRequest pullRequest = AgentPullRequestMocks.openPullRequest(UUID.randomUUID(), UUID.randomUUID(),
                    UUID.randomUUID());
            pullRequest.setFixRunsUsed(3);

            // Act: the pull request is mapped with a limit of ten pushes.
            AgentPullRequestResponse shown = agentRunMapper.toPullRequestResponse(pullRequest, 10);

            // Assert: both counts are shown, next to the pull request itself.
            assertThat(shown.fixRunsUsed()).isEqualTo(3);
            assertThat(shown.maxFixRuns()).isEqualTo(10);
            assertThat(shown.number()).isEqualTo(7);
        }
    }
}
