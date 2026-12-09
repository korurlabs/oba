package com.korur.oba.apps.kaya.agentwork.mapper;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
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
import com.korur.oba.apps.kaya.agentwork.dto.response.AgentRunListResponse;
import com.korur.oba.apps.kaya.agentwork.dto.response.AgentRunResponse;
import com.korur.oba.apps.kaya.agentwork.entity.AgentPlanVersion;
import com.korur.oba.apps.kaya.agentwork.entity.AgentRun;
import com.korur.oba.apps.kaya.agentwork.enums.AgentRunKind;
import com.korur.oba.apps.kaya.agentwork.enums.AgentRunState;
import com.korur.oba.apps.kaya.plan.dto.response.PlanFeedbackResponse;
import com.korur.oba.apps.kaya.plan.dto.response.embedded.PlanReferenceResponse;
import com.korur.oba.apps.kaya.plan.enums.PlanFeedbackDecision;
import com.korur.oba.apps.kaya.plan.enums.PlanReviewState;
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
     * the Kaya session with its waiting flag, and the pull request URL.
     */
    @Test
    void toListResponse_runWithTicketSessionAndPullRequest_carriesThemAll() {
        User agent = userNamed("Builder", null);
        AgentRun run = run(agent.getId());
        AgentTicketView ticket = new AgentTicketView(run.getTicketId(), "KZN-311", "Title", null,
                AgentTicketStage.IN_PROGRESS, false, UUID.randomUUID(), run.getOrganizationId(), false, null);

        AgentRunListResponse response = agentRunMapper.toListResponse(run, "Builder", ticket,
                new AgentRunSession("kaya-session", true), "https://github.com/acme/app/pull/7");

        assertThat(response.id()).isEqualTo(run.getId());
        assertThat(response.agentName()).isEqualTo("Builder");
        assertThat(response.ticketId()).isEqualTo(run.getTicketId());
        assertThat(response.ticketKey()).isEqualTo("KZN-311");
        assertThat(response.boardId()).isEqualTo(ticket.boardId());
        assertThat(response.kayaSessionId()).isEqualTo("kaya-session");
        assertThat(response.waiting()).isTrue();
        assertThat(response.pullRequestUrl()).isEqualTo("https://github.com/acme/app/pull/7");
        assertThat(response.createdAt()).isEqualTo(run.getCreatedAt());
    }

    /**
     * A row whose ticket row was removed, with no Kaya session and no agent name, leaves the ticket key, board, session
     * id and agent name null and is not waiting.
     */
    @Test
    void toListResponse_removedTicketAndNoSession_leavesThemNull() {
        AgentRun run = run(UUID.randomUUID());

        AgentRunListResponse response = agentRunMapper.toListResponse(run, null, null, null, null);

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
}
