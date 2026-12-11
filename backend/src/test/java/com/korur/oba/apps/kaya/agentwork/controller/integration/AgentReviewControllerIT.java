package com.korur.oba.apps.kaya.agentwork.controller.integration;

// 1. Framework-level
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.beans.factory.annotation.Autowired;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// 2. Third-party

// 3. Java SDK
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

// 4. Internal
import com.korur.oba.apps.kaya.agentwork.enums.AgentReviewEvent;
import com.korur.oba.apps.kaya.agentwork.properties.AgentReviewProperties;
import com.korur.oba.apps.kaya.agentwork.support.AbstractAgentRunIT;
import com.korur.oba.connect.github.client.GithubClient;
import com.korur.oba.connect.github.client.GithubReviewerClient;
import com.korur.oba.connect.github.dto.GithubPullRequestPayload;
import com.korur.oba.connect.github.dto.GithubReviewPayload;
import com.korur.oba.connect.github.enums.GithubPullRequestState;

/**
 * The reviewer agent posts its review over HTTP with its machine token, and the backend posts it to GitHub as the
 * reviewer account only after every check passed. GitHub is played by the GitHub client spies: the tenant's
 * organization stands for the one that owns the GitHub integration, the pull request is stubbed and the reviewer
 * client's post is stubbed and counted. Every refusal is checked to post nothing.
 */
class AgentReviewControllerIT extends AbstractAgentRunIT {

    private static final String AGENT_REVIEWS = "/kaya/delivery/agent-reviews";
    private static final String HEAD_SHA = "0123456789abcdef0123456789abcdef01234567";
    private static final String OLDER_HEAD_SHA = "89abcdef0123456789abcdef0123456789abcdef";
    private static final String REVIEW_URL = "https://github.com/korurlabs/approval-it/pull/1#pullrequestreview-80";

    @Autowired
    private GithubClient githubClient;
    @Autowired
    private GithubReviewerClient githubReviewerClient;
    @Autowired
    private AgentReviewProperties agentReviewProperties;

    private UUID configuredAgentUserId;
    private List<String> configuredRepositories;
    private String reviewerAgentId;
    private String machineToken;
    private String memberLogin;
    private int number;

    @BeforeEach
    void setUpReviewer() throws Exception {
        reviewerAgentId = fireableAgent();
        machineToken = issueMachineToken(reviewerAgentId);
        number = ThreadLocalRandom.current().nextInt(1, 999_999_999);
        memberLogin = "owner-" + uniqueSuffix();
        jdbcTemplate.update("UPDATE shrine.organization_members SET github_login = ? WHERE id = ?", memberLogin,
                tenant.owner().getId());

        configuredAgentUserId = agentReviewProperties.getAgentUserId();
        configuredRepositories = agentReviewProperties.getRepositories();
        agentReviewProperties.setAgentUserId(UUID.fromString(reviewerAgentId));
        agentReviewProperties.setRepositories(List.of(APPROVAL_REPOSITORY));

        doReturn(true).when(githubReviewerClient).isTokenSet();
        doReturn(true).when(githubClient).isEnabledFor(tenant.organization().getId());
        stubPullRequest(GithubPullRequestState.OPEN, memberLogin);
        doReturn(new GithubReviewPayload(80L, "reviewer-agent-1", "User", "APPROVED", "body", HEAD_SHA, REVIEW_URL,
                Instant.parse("2026-12-10T10:00:00Z")))
                .when(githubReviewerClient).createReview(any(), anyInt(), any(), any(), any());
    }

    @AfterEach
    void restoreReviewer() {
        agentReviewProperties.setAgentUserId(configuredAgentUserId);
        agentReviewProperties.setRepositories(configuredRepositories);
    }

    private void stubPullRequest(GithubPullRequestState state, String authorLogin) {
        doReturn(Optional.of(new GithubPullRequestPayload(number, "Build", state, authorLogin, "MEMBER",
                Instant.parse("2026-12-10T08:00:00Z"), "https://github.com/" + APPROVAL_REPOSITORY + "/pull/" + number,
                "feat/x", "main", HEAD_SHA, APPROVAL_REPOSITORY, null, "main", null, null, null)))
                .when(githubClient).getPullRequest(APPROVAL_REPOSITORY, number);
    }

    private String body(String event, String headSha) {
        return "{\"repository\":\"" + APPROVAL_REPOSITORY + "\",\"number\":" + number + ",\"headSha\":\"" + headSha
                + "\",\"event\":\"" + event + "\",\"body\":\"src/App.java:3 looks right\"}";
    }

    private void assertNothingPosted() {
        verify(githubReviewerClient, never()).createReview(any(), anyInt(), any(), any(), any());
    }

    /** The reviewer agent's approval of a member's pull request is posted once and answered with GitHub's review. */
    @Test
    @DisplayName("The reviewer agent's approval of a member's pull request answers 201 with the posted review")
    void post_reviewerAgentApprovesMembersPullRequest_answers201WithTheReview() throws Exception {
        // Act: the reviewer agent's session posts an approval with its machine token.
        mockMvc.perform(asAgent(machineToken, post(AGENT_REVIEWS), body("APPROVE", HEAD_SHA)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.reviewId").value(80))
                .andExpect(jsonPath("$.data.state").value("APPROVED"))
                .andExpect(jsonPath("$.data.url").value(REVIEW_URL))
                .andExpect(jsonPath("$.data.autoMerge").value("NOT_REQUESTED"));

        // Assert: the review went to GitHub on the head, with the event and the text; no agent run opened the pull
        // request, so auto-merge was not asked for.
        verify(githubReviewerClient).createReview(APPROVAL_REPOSITORY, number, HEAD_SHA, "APPROVE",
                "src/App.java:3 looks right");
    }

    /** No other agent may speak for the reviewer account. */
    @Test
    @DisplayName("Another agent's machine token is refused with 403 KAY_AGW_045 and nothing is posted")
    void post_anotherAgent_answers403AndPostsNothing() throws Exception {
        // Arrange: a second agent of the organization with its own machine token.
        String otherToken = issueMachineToken(fireableAgent());

        // Act and Assert: the other agent is refused.
        mockMvc.perform(asAgent(otherToken, post(AGENT_REVIEWS), body("REQUEST_CHANGES", HEAD_SHA)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error.code").value("KAY_AGW_045"));
        assertNothingPosted();
    }

    /** A person's machine token does not make the person the reviewer agent. */
    @Test
    @DisplayName("A person's machine token is refused with 403 KAY_AGW_045 and nothing is posted")
    void post_person_answers403AndPostsNothing() throws Exception {
        // Arrange: a machine token of a person of the organization.
        String personToken = issueMachineToken(personId());

        // Act and Assert: the person is refused.
        mockMvc.perform(asAgent(personToken, post(AGENT_REVIEWS), body("REQUEST_CHANGES", HEAD_SHA)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error.code").value("KAY_AGW_045"));
        assertNothingPosted();
    }

    /** The reviewer agent's own agent token opens no machine route, so it cannot post. */
    @Test
    @DisplayName("The reviewer agent's agent token is refused with 401 KAY_SEC_003 and nothing is posted")
    void post_agentToken_answers401AndPostsNothing() throws Exception {
        // Arrange: the agent token of the reviewer agent itself.
        String agentToken = issueToken(tenant, reviewerAgentId);

        // Act and Assert: only a machine token opens the route.
        mockMvc.perform(asAgent(agentToken, post(AGENT_REVIEWS), body("REQUEST_CHANGES", HEAD_SHA)))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error.code").value(MACHINE_TOKEN_REFUSED));
        assertNothingPosted();
    }

    /** A head that is no full lower-case SHA is refused before any check. */
    @Test
    @DisplayName("A head that is no full SHA answers 422 GEN_VAL_001 and nothing is posted")
    void post_shortHeadSha_answers422AndPostsNothing() throws Exception {
        // Act and Assert: a short SHA is refused by the request's validation.
        mockMvc.perform(asAgent(machineToken, post(AGENT_REVIEWS), body("APPROVE", "abc123")))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.error.code").value("GEN_VAL_001"));
        assertNothingPosted();
    }

    /** A missing event is refused by the request's validation; an unknown event cannot be read at all. */
    @Test
    @DisplayName("A missing event answers 422 GEN_VAL_001, an unknown event 400 GEN_API_001, and nothing is posted")
    void post_missingOrUnknownEvent_isRefusedAndPostsNothing() throws Exception {
        // Act and Assert: a body without an event fails validation.
        mockMvc.perform(asAgent(machineToken, post(AGENT_REVIEWS), "{\"repository\":\"" + APPROVAL_REPOSITORY
                        + "\",\"number\":" + number + ",\"headSha\":\"" + HEAD_SHA + "\",\"body\":\"text\"}"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.error.code").value("GEN_VAL_001"));
        // Act and Assert: an event GitHub does not have cannot be read.
        mockMvc.perform(asAgent(machineToken, post(AGENT_REVIEWS), body("MERGE", HEAD_SHA)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("GEN_API_001"));
        assertNothingPosted();
    }

    /** Every agent review is a verdict, so GitHub's comment event is no event the reviewer agent may post. */
    @Test
    @DisplayName("A comment, which gives no verdict, answers 400 GEN_API_001 and nothing is posted")
    void post_comment_answers400AndPostsNothing() throws Exception {
        // Act and Assert: the comment event cannot be read into a verdict.
        mockMvc.perform(asAgent(machineToken, post(AGENT_REVIEWS), body("COMMENT", HEAD_SHA)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("GEN_API_001"));
        assertNothingPosted();
    }

    /** A push after the agent read the pull request makes a head it did not review. */
    @Test
    @DisplayName("A moved head answers 409 KAY_AGW_049 naming both commits and nothing is posted")
    void post_headMoved_answers409AndPostsNothing() throws Exception {
        // Act and Assert: the review names an older head than GitHub reports.
        mockMvc.perform(asAgent(machineToken, post(AGENT_REVIEWS), body("REQUEST_CHANGES", OLDER_HEAD_SHA)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("KAY_AGW_049"))
                .andExpect(jsonPath("$.error.errorValues.headSha").value(OLDER_HEAD_SHA))
                .andExpect(jsonPath("$.error.errorValues.currentHeadSha").value(HEAD_SHA));
        assertNothingPosted();
    }

    /** A review is public text in the reviewer account's name, so an outsider's pull request gets none of any kind. */
    @ParameterizedTest(name = "{0}")
    @EnumSource(AgentReviewEvent.class)
    @DisplayName("A review of a pull request whose author is no member answers 403 KAY_AGW_048 and nothing is posted")
    void post_reviewOfOutsidersPullRequest_answers403AndPostsNothing(AgentReviewEvent event) throws Exception {
        // Arrange: the pull request was opened by a login no membership holds.
        stubPullRequest(GithubPullRequestState.OPEN, "outsider-" + uniqueSuffix());

        // Act and Assert: the review is refused, whatever its event.
        mockMvc.perform(asAgent(machineToken, post(AGENT_REVIEWS), body(event.name(), HEAD_SHA)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error.code").value("KAY_AGW_048"));
        assertNothingPosted();
    }
}
