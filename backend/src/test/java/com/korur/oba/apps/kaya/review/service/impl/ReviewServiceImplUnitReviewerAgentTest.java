package com.korur.oba.apps.kaya.review.service.impl;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

// 2. Third-party

// 3. Java SDK
import java.util.List;
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kaya.agentwork.properties.AgentReviewProperties;
import com.korur.oba.apps.kaya.agentwork.validator.AgentReviewValidator;
import com.korur.oba.apps.kaya.identity.service.KayaUserQueryService;
import com.korur.oba.apps.kaya.identity.service.OrganizationAccessQueryService;
import com.korur.oba.apps.kaya.release.entity.Release;
import com.korur.oba.apps.kaya.release.service.ReleaseQueryService;
import com.korur.oba.apps.kaya.release.service.ReleaseService;
import com.korur.oba.apps.kaya.review.constant.ReviewConstant;
import com.korur.oba.apps.kaya.review.dto.request.AgentChangeReviewDecisionRequest;
import com.korur.oba.apps.kaya.review.dto.response.AgentChangeReviewDecisionResponse;
import com.korur.oba.apps.kaya.review.entity.Review;
import com.korur.oba.apps.kaya.review.enums.ReviewDecision;
import com.korur.oba.apps.kaya.review.helper.ReviewAccessHelper;
import com.korur.oba.apps.kaya.review.mapper.ReviewMapper;
import com.korur.oba.apps.kaya.review.repository.ReviewRepository;
import com.korur.oba.apps.kaya.review.service.ReviewQueryService;
import com.korur.oba.apps.kaya.review.validator.ReviewValidator;
import com.korur.oba.apps.kaya.validation.service.ValidationQueryService;
import com.korur.oba.apps.kaya.version.entity.Version;
import com.korur.oba.apps.kaya.version.enums.VersionSource;
import com.korur.oba.apps.kaya.version.enums.VersionStatus;
import com.korur.oba.apps.kaya.version.service.VersionQueryService;
import com.korur.oba.apps.kaya.version.service.VersionService;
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
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class ReviewServiceImplUnitReviewerAgentTest {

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
        ReviewMapper reviewMapper = new ReviewMapper(mock(KayaUserQueryService.class), mock(ReleaseQueryService.class),
                reviewAccessHelper);
        service = new ReviewServiceImpl(mock(OrganizationAccessQueryService.class), versionService, versionQueryService,
                releaseService, mock(ReleaseQueryService.class), mock(ValidationQueryService.class), reviewRepository,
                reviewAccessHelper, reviewMapper, loggingService, reviewQueryService, new ReviewValidator(loggingService),
                agentReviewValidator);
        version = Version.builder().id(versionId).organizationId(organizationId).packId(UUID.randomUUID()).number(4)
                .proposedBy(UUID.randomUUID()).status(VersionStatus.IN_REVIEW).source(VersionSource.MANUAL)
                .executableChange(false).build();
        when(versionQueryService.getEntityById(organizationId, versionId)).thenReturn(version);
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

            // Act
            AgentChangeReviewDecisionResponse response = service.decideAsReviewerAgent(reviewer,
                    new AgentChangeReviewDecisionRequest(versionId, ReviewDecision.APPROVE, ""));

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
            // Arrange
            when(versionService.reject(organizationId, versionId)).thenReturn(copyWithStatus(VersionStatus.DRAFT));

            // Act
            AgentChangeReviewDecisionResponse response = service.decideAsReviewerAgent(reviewer,
                    new AgentChangeReviewDecisionRequest(versionId, ReviewDecision.REJECT, "Keep LoggingService"));

            // Assert
            assertEquals("DRAFT", response.status());
            assertEquals("Keep LoggingService", storedReview().getComment());
            verify(versionService, never()).approve(any(), any());
            verifyNoInteractions(releaseService);
        }

        @Test
        @DisplayName("A rejection without a reason is refused before anything is written")
        void rejectWithBlankComment_refusedBeforeAnyWrite() {
            // Act
            ValidationException exception = assertThrows(ValidationException.class, () -> service.decideAsReviewerAgent(
                    reviewer, new AgentChangeReviewDecisionRequest(versionId, ReviewDecision.REJECT, "  ")));

            // Assert
            assertEquals("GEN_VAL_001", exception.getErrorCode());
            assertEquals(ReviewConstant.COMMENT_REQUIRED_MESSAGE,
                    exception.getErrorValues().get(ReviewConstant.FIELD_COMMENT));
            verifyNoInteractions(versionService, reviewRepository);
        }

        @Test
        @DisplayName("A comment is refused, since the agent decides and does not keep a change in review")
        void comment_refusedBeforeAnyWrite() {
            // Act
            ValidationException exception = assertThrows(ValidationException.class, () -> service.decideAsReviewerAgent(
                    reviewer, new AgentChangeReviewDecisionRequest(versionId, ReviewDecision.COMMENT, "Looks fine")));

            // Assert
            assertEquals("GEN_VAL_001", exception.getErrorCode());
            assertEquals(ReviewConstant.AGENT_DECISION_NOT_ALLOWED_MESSAGE,
                    exception.getErrorValues().get(ReviewConstant.FIELD_DECISION));
            verifyNoInteractions(versionService, reviewRepository);
        }

        @Test
        @DisplayName("A change the agent may not decide is refused with the reason and nothing is written")
        void refusedChange_forbiddenWithTheReason() {
            // Arrange: the change runs code on a developer's machine.
            when(reviewQueryService.findAgentRefusal(organizationId, version, reviewer.getId()))
                    .thenReturn(Optional.of(ReviewConstant.REASON_EXECUTABLE));

            // Act
            ForbiddenException exception = assertThrows(ForbiddenException.class, () -> service.decideAsReviewerAgent(
                    reviewer, new AgentChangeReviewDecisionRequest(versionId, ReviewDecision.APPROVE, null)));

            // Assert
            assertEquals("KAY_CFG_004", exception.getErrorCode());
            assertEquals(ReviewConstant.REASON_EXECUTABLE, exception.getErrorValues().get(ReviewConstant.FIELD_REASON));
            verifyNoInteractions(versionService, reviewRepository);
        }

        @Test
        @DisplayName("A version that no longer waits for a review is a conflict")
        void versionNotInReview_conflict() {
            // Arrange
            version.setStatus(VersionStatus.APPROVED);

            // Act
            ConflictException exception = assertThrows(ConflictException.class, () -> service.decideAsReviewerAgent(
                    reviewer, new AgentChangeReviewDecisionRequest(versionId, ReviewDecision.APPROVE, null)));

            // Assert
            assertEquals("KAY_CFG_017", exception.getErrorCode());
            verifyNoInteractions(versionService, reviewRepository);
        }

        @Test
        @DisplayName("A caller that is not the reviewer agent is refused before the version is read")
        void callerNotTheReviewerAgent_forbiddenBeforeTheVersionIsRead() {
            // Arrange: another agent of the same organization.
            User otherAgent = agent(UUID.randomUUID());

            // Act
            ForbiddenException exception = assertThrows(ForbiddenException.class, () -> service.decideAsReviewerAgent(
                    otherAgent, new AgentChangeReviewDecisionRequest(versionId, ReviewDecision.APPROVE, null)));

            // Assert
            assertEquals("KAY_AGW_045", exception.getErrorCode());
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
