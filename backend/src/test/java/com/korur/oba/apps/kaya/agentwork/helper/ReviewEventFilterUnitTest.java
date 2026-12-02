package com.korur.oba.apps.kaya.agentwork.helper;

// 1. Framework-level

// 2. Third-party
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

// 3. Java SDK
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kaya.agentwork.service.AgentRunQueryService;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.organization.entity.OrganizationMember;
import com.korur.oba.shrine.organization.service.OrganizationMemberQueryService;

import static com.korur.oba.apps.kaya.agentwork.mock_data.AgentPullRequestMocks.MARKER;
import static com.korur.oba.apps.kaya.agentwork.mock_data.AgentPullRequestMocks.issueComment;
import static com.korur.oba.apps.kaya.agentwork.mock_data.AgentPullRequestMocks.review;
import static com.korur.oba.apps.kaya.agentwork.mock_data.AgentPullRequestMocks.reviewComment;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ReviewEventFilterUnitTest {

    @Mock
    private AgentRunQueryService agentRunQueryService;

    @Mock
    private OrganizationMemberQueryService organizationMemberQueryService;

    private ReviewEventFilter reviewEventFilter;

    @BeforeEach
    void setUp() {
        reviewEventFilter = new ReviewEventFilter(agentRunQueryService, organizationMemberQueryService);
    }

    @Test
    void countsReview_bodyOrChangesRequested_counts() {
        assertTrue(reviewEventFilter.countsReview(review("COMMENTED", "Rename it", "User")));
        assertTrue(reviewEventFilter.countsReview(review("changes_requested", "", "User")));
        assertTrue(reviewEventFilter.countsReview(review("CHANGES_REQUESTED", null, "User")));
    }

    @Test
    void countsReview_approvalWithoutBody_doesNotCount() {
        assertFalse(reviewEventFilter.countsReview(review("approved", " ", "User")));
    }

    @Test
    void countsReview_markedOrByBot_doesNotCount() {
        assertFalse(reviewEventFilter.countsReview(review("changes_requested", "Agent x for y\n" + MARKER, "User")));
        assertFalse(reviewEventFilter.countsReview(review("changes_requested", "Rename it", "Bot")));
    }

    @Test
    void countsReviewComment_markerAnywhereInTheBody_doesNotCount() {
        assertTrue(reviewEventFilter.countsReviewComment(reviewComment("Off by one", "User")));
        assertFalse(reviewEventFilter.countsReviewComment(reviewComment("Fixed.\n\n" + MARKER, "User")));
    }

    @Test
    void countsIssueComment_visibleAgentLineWithoutMarker_counts() {
        assertTrue(reviewEventFilter.countsIssueComment(issueComment("ada-dev", "Agent Builder for Ada: done", "User")));
        assertFalse(reviewEventFilter.countsIssueComment(issueComment("ci[bot]", "Deployed", "Bot")));
    }

    @Test
    void isAgentPossible_authorOwnsAnAgentOfThePullRequest_returnsTrue() {
        UUID organizationId = UUID.randomUUID();
        UUID ownerId = UUID.randomUUID();
        when(organizationMemberQueryService.findMemberByGithubLogin(organizationId, "ada-dev"))
                .thenReturn(Optional.of(member(ownerId)));

        assertTrue(reviewEventFilter.isAgentPossible(organizationId, "ada-dev", Set.of(ownerId)));
    }

    @Test
    void isAgentPossible_authorOwnsNoAgentOfThePullRequest_returnsFalse() {
        UUID organizationId = UUID.randomUUID();
        when(organizationMemberQueryService.findMemberByGithubLogin(organizationId, "grace-dev"))
                .thenReturn(Optional.of(member(UUID.randomUUID())));

        assertFalse(reviewEventFilter.isAgentPossible(organizationId, "grace-dev", Set.of(UUID.randomUUID())));
        assertFalse(reviewEventFilter.isAgentPossible(organizationId, null, Set.of(UUID.randomUUID())));
        assertFalse(reviewEventFilter.isAgentPossible(organizationId, "grace-dev", Set.of()));
    }

    private static OrganizationMember member(UUID userId) {
        return OrganizationMember.builder().user(User.builder().id(userId).build()).build();
    }
}
