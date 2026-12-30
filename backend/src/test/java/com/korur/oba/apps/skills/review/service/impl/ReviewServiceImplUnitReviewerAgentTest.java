package com.korur.oba.apps.skills.review.service.impl;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

// 2. Third-party

// 3. Java SDK
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.skills.agentwork.properties.AgentReviewProperties;
import com.korur.oba.apps.skills.agentwork.validator.AgentReviewValidator;
import com.korur.oba.apps.skills.identity.service.SkillsUserQueryService;
import com.korur.oba.apps.skills.identity.service.OrganizationAccessQueryService;
import com.korur.oba.apps.skills.release.entity.Release;
import com.korur.oba.apps.skills.release.service.ReleaseQueryService;
import com.korur.oba.apps.skills.release.service.ReleaseService;
import com.korur.oba.apps.skills.review.constant.ReviewConstant;
import com.korur.oba.apps.skills.review.dto.request.AgentChangeReviewDecisionRequest;
import com.korur.oba.apps.skills.review.dto.response.AgentChangeReviewDecisionResponse;
import com.korur.oba.apps.skills.review.entity.Review;
import com.korur.oba.apps.skills.review.enums.ReviewDecision;
import com.korur.oba.apps.skills.review.helper.ReviewAccessHelper;
import com.korur.oba.apps.skills.review.mapper.ReviewMapper;
import com.korur.oba.apps.skills.review.repository.ReviewRepository;
import com.korur.oba.apps.skills.review.service.ReviewQueryService;
import com.korur.oba.apps.skills.review.validator.ReviewValidator;
import com.korur.oba.apps.skills.validation.service.ValidationQueryService;
import com.korur.oba.apps.skills.version.entity.Version;
import com.korur.oba.apps.skills.version.enums.VersionSource;
import com.korur.oba.apps.skills.version.enums.VersionStatus;
import com.korur.oba.apps.skills.version.service.VersionQueryService;
import com.korur.oba.apps.skills.version.service.VersionService;
import com.korur.oba.connect.github.client.GithubClient;
import com.korur.oba.connect.github.client.GithubReviewerClient;
import com.korur.oba.dojo.exception.internal.auth.ForbiddenException;
import com.korur.oba.dojo.exception.internal.business.ConflictException;
import com.korur.oba.dojo.exception.internal.business.ValidationException;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.identity.entity.embedded.UserAgentDetail;
import com.korur.oba.shrine.identity.enums.UserKind;
import com.korur.oba.shrine.organization.service.OrganizationMemberQueryService;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class ReviewServiceImplUnitReviewerAgentTest {

    private static final Instant SUBMITTED_AT = Instant.parse("2026-12-21T09:15:00.123456Z");

    @Mock
    private VersionService versionService;
    @Mock
    private VersionQueryService versionQueryService;
    @Mock
    private ReleaseService releaseService;
    @Mock
    private ReviewRepository reviewRepository;
    @Mock
    private ReviewQueryService reviewQueryService;

    private ReviewServiceImpl service;

    private final UUID organizationId = UUID.randomUUID();
    private final UUID versionId = UUID.randomUUID();
    private final UUID reviewId = UUID.randomUUID();
    private final User reviewer = agent(UUID.randomUUID());
    private Version version;

    @BeforeEach
    void setUp() {
        LoggingService loggingService = new LoggingService();
        AgentReviewProperties properties = new AgentReviewProperties();
        properties.setAgentUserId(reviewer.getId());
        AgentReviewValidator agentReviewValidator = new AgentReviewValidator(mock(GithubClient.class),
                mock(GithubReviewerClient.class), mock(OrganizationMemberQueryService.class), properties,
                loggingService);
        ReviewAccessHelper reviewAccessHelper = new ReviewAccessHelper();
        ReviewMapper reviewMapper = new ReviewMapper(mock(SkillsUserQueryService.class), mock(ReleaseQueryService.class),
                reviewAccessHelper);
        service = new ReviewServiceImpl(mock(OrganizationAccessQueryService.class), versionService, versionQueryService,
                releaseService, mock(ReleaseQueryService.class), mock(ValidationQueryService.class), reviewRepository,
                reviewAccessHelper, reviewMapper, loggingService, reviewQueryService, new ReviewValidator(loggingService),
                agentReviewValidator);
        version = Version.builder().id(versionId).organizationId(organizationId).packId(UUID.randomUUID()).number(4)
                .proposedBy(UUID.randomUUID()).status(VersionStatus.IN_REVIEW).source(VersionSource.MANUAL)
                .executableChange(false).submittedAt(SUBMITTED_AT).build();
        when(versionService.lockForDecision(organizationId, versionId)).thenReturn(version);
        when(reviewQueryService.findAgentRefusal(organizationId, version, reviewer.getId())).thenReturn(Optional.empty());
        when(reviewRepository.save(any(Review.class))).thenAnswer(invocation -> {
            Review saved = invocation.getArgument(0);
            saved.setId(reviewId);
            return saved;
        });
    }

    @Nested
    @DisplayName("decideAsReviewerAgent: the reviewer agent approves or rejects a config change")
    class DecideAsReviewerAgent {

        @Test
        @DisplayName("An approval of a change the agent may decide approves it, releases it and records the agent as "
                + "the reviewer")
        void approveAllowedChange_approvesReleasesAndRecordsTheAgent() {
            // Arrange: the version domain approves the version and the release domain releases it.
            Version approved = copyWithStatus(VersionStatus.APPROVED);
            when(versionService.approve(organizationId, versionId)).thenReturn(approved);
            when(releaseService.releaseVersion(organizationId, approved)).thenReturn(List.of(new Release()));

            // Act: the reviewer agent approves the change it read, with an empty comment.
            AgentChangeReviewDecisionResponse response = service.decideAsReviewerAgent(reviewer,
                    new AgentChangeReviewDecisionRequest(versionId, SUBMITTED_AT, ReviewDecision.APPROVE, ""));

            // Assert: the response names the decision, the new status and the stored review.
            assertEquals(new AgentChangeReviewDecisionResponse(versionId, "APPROVE", "APPROVED", reviewId), response);
            verify(releaseService).releaseVersion(organizationId, approved);
            // Assert: the review row names the agent, and the empty comment is stored as none.
            Review stored = storedReview();
            assertEquals(reviewer.getId(), stored.getReviewerId());
            assertEquals(ReviewDecision.APPROVE, stored.getDecision());
            assertNull(stored.getComment());
        }

        @Test
        @DisplayName("A rejection with a reason sends the change back to its proposer as a draft without a release")
        void rejectWithComment_sendsBackAsDraftWithoutRelease() {
            // Arrange: the version domain turns the version back into a draft.
            when(versionService.reject(organizationId, versionId)).thenReturn(copyWithStatus(VersionStatus.DRAFT));

            // Act: the reviewer agent rejects the change with a reason.
            AgentChangeReviewDecisionResponse response = service.decideAsReviewerAgent(reviewer,
                    new AgentChangeReviewDecisionRequest(versionId, SUBMITTED_AT, ReviewDecision.REJECT, "Keep LoggingService"));

            // Assert: the version is a draft again, the reason is stored, and nothing was approved or released.
            assertEquals("DRAFT", response.status());
            assertEquals("Keep LoggingService", storedReview().getComment());
            verify(versionService, never()).approve(any(), any());
            verifyNoInteractions(releaseService);
        }

        @Test
        @DisplayName("A rejection without a reason is refused before anything is written")
        void rejectWithBlankComment_refusedBeforeAnyWrite() {
            // Act: the reviewer agent rejects the change with a blank comment.
            ValidationException exception = assertThrows(ValidationException.class, () -> service.decideAsReviewerAgent(
                    reviewer, new AgentChangeReviewDecisionRequest(versionId, SUBMITTED_AT, ReviewDecision.REJECT, "  ")));

            // Assert: the comment is named as missing, and the version is neither decided nor reviewed.
            assertEquals("GEN_VAL_001", exception.getErrorCode());
            assertEquals(ReviewConstant.COMMENT_REQUIRED_MESSAGE,
                    exception.getErrorValues().get(ReviewConstant.FIELD_COMMENT));
            verify(versionService, never()).reject(any(), any());
            verifyNoInteractions(reviewRepository);
        }

        @Test
        @DisplayName("A comment is refused, since the agent decides and does not keep a change in review")
        void comment_refusedBeforeAnyWrite() {
            // Act: the reviewer agent sends a comment instead of a decision.
            ValidationException exception = assertThrows(ValidationException.class, () -> service.decideAsReviewerAgent(
                    reviewer, new AgentChangeReviewDecisionRequest(versionId, SUBMITTED_AT, ReviewDecision.COMMENT, "Looks fine")));

            // Assert: the decision is named as not allowed, and no review row is written.
            assertEquals("GEN_VAL_001", exception.getErrorCode());
            assertEquals(ReviewConstant.AGENT_DECISION_NOT_ALLOWED_MESSAGE,
                    exception.getErrorValues().get(ReviewConstant.FIELD_DECISION));
            verifyNoInteractions(reviewRepository);
        }

        @Test
        @DisplayName("A change the agent may not decide is refused with the reason and nothing is written")
        void refusedChange_forbiddenWithTheReason() {
            // Arrange: the change runs code on a developer's machine.
            when(reviewQueryService.findAgentRefusal(organizationId, version, reviewer.getId()))
                    .thenReturn(Optional.of(ReviewConstant.REASON_EXECUTABLE));

            // Act: the reviewer agent approves it.
            ForbiddenException exception = assertThrows(ForbiddenException.class, () -> service.decideAsReviewerAgent(
                    reviewer, new AgentChangeReviewDecisionRequest(versionId, SUBMITTED_AT, ReviewDecision.APPROVE, null)));

            // Assert: the refusal names the reason, and the version is neither approved nor reviewed.
            assertEquals("SKL_CFG_004", exception.getErrorCode());
            assertEquals(ReviewConstant.REASON_EXECUTABLE, exception.getErrorValues().get(ReviewConstant.FIELD_REASON));
            verify(versionService, never()).approve(any(), any());
            verifyNoInteractions(releaseService, reviewRepository);
        }

        @Test
        @DisplayName("A version that no longer waits for a review is a conflict")
        void versionNotInReview_conflict() {
            // Arrange: someone approved the version before the agent's decision.
            version.setStatus(VersionStatus.APPROVED);

            // Act: the reviewer agent approves it.
            ConflictException exception = assertThrows(ConflictException.class, () -> service.decideAsReviewerAgent(
                    reviewer, new AgentChangeReviewDecisionRequest(versionId, SUBMITTED_AT, ReviewDecision.APPROVE, null)));

            // Assert: the conflict says the version is not in review, and no review row is written.
            assertEquals("SKL_CFG_017", exception.getErrorCode());
            verify(versionService, never()).approve(any(), any());
            verifyNoInteractions(reviewRepository);
        }

        @Test
        @DisplayName("A decision on an earlier submit of the version is a conflict, since a rejected version keeps its "
                + "id when it is submitted again with other content")
        void earlierSubmit_conflictWithoutAReview() {
            // Arrange: the version was rejected and submitted again a minute after the submit the agent read.
            version.setSubmittedAt(SUBMITTED_AT.plusSeconds(60));

            // Act: the reviewer agent approves the submit it read.
            ConflictException exception = assertThrows(ConflictException.class, () -> service.decideAsReviewerAgent(
                    reviewer, new AgentChangeReviewDecisionRequest(versionId, SUBMITTED_AT, ReviewDecision.APPROVE, null)));

            // Assert: the conflict names the version, which stays in review, and nothing is approved, released or reviewed.
            assertEquals("SKL_CFG_017", exception.getErrorCode());
            assertEquals(versionId.toString(), exception.getErrorValues().get(ReviewConstant.FIELD_VERSION_ID));
            assertEquals("IN_REVIEW", exception.getErrorValues().get(ReviewConstant.FIELD_STATUS));
            verify(versionService, never()).approve(any(), any());
            verifyNoInteractions(releaseService, reviewRepository);
        }

        @Test
        @DisplayName("A submit time that matches to the microsecond the database keeps decides the version, which is "
                + "locked before it is checked")
        void submitReadToTheMicrosecond_lockedThenDecided() {
            // Arrange: the agent sends the submit time with nanoseconds the database does not keep.
            Instant submittedAtWithNanoseconds = Instant.parse("2026-12-21T09:15:00.123456789Z");
            when(versionService.reject(organizationId, versionId)).thenReturn(copyWithStatus(VersionStatus.DRAFT));

            // Act: the reviewer agent rejects the submit it read.
            AgentChangeReviewDecisionResponse response = service.decideAsReviewerAgent(reviewer,
                    new AgentChangeReviewDecisionRequest(versionId, submittedAtWithNanoseconds, ReviewDecision.REJECT,
                            "Keep LoggingService"));

            // Assert: the version was locked first and then rejected, and the review is stored.
            assertEquals("DRAFT", response.status());
            InOrder lockThenDecide = inOrder(versionService);
            lockThenDecide.verify(versionService).lockForDecision(organizationId, versionId);
            lockThenDecide.verify(versionService).reject(organizationId, versionId);
            assertEquals(reviewId, storedReview().getId());
        }

        @Test
        @DisplayName("A caller that is not the reviewer agent is refused before the version is read")
        void callerNotTheReviewerAgent_forbiddenBeforeTheVersionIsRead() {
            // Arrange: another agent of the same organization.
            User otherAgent = agent(UUID.randomUUID());

            // Act: that agent approves the change.
            ForbiddenException exception = assertThrows(ForbiddenException.class, () -> service.decideAsReviewerAgent(
                    otherAgent, new AgentChangeReviewDecisionRequest(versionId, SUBMITTED_AT, ReviewDecision.APPROVE, null)));

            // Assert: it is refused as not the reviewer agent, and the version is never read.
            assertEquals("SKL_AGW_045", exception.getErrorCode());
            verifyNoInteractions(versionQueryService, versionService, reviewRepository);
        }
    }

    private Review storedReview() {
        ArgumentCaptor<Review> captor = ArgumentCaptor.forClass(Review.class);
        verify(reviewRepository).save(captor.capture());
        return captor.getValue();
    }

    private Version copyWithStatus(VersionStatus status) {
        return Version.builder().id(versionId).organizationId(organizationId).packId(version.getPackId())
                .number(version.getNumber()).proposedBy(version.getProposedBy()).status(status)
                .source(VersionSource.MANUAL).executableChange(false).build();
    }

    private User agent(UUID id) {
        return User.builder().id(id).kind(UserKind.AGENT)
                .agentDetail(UserAgentDetail.builder().organizationId(organizationId).build()).build();
    }
}
