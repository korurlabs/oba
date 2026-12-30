package com.korur.oba.apps.skills.review.service.impl;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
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
import java.util.List;
import java.util.Map;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.skills.core.exception.enums.ExceptionDomainSkillsError;
import com.korur.oba.dojo.exception.internal.auth.ForbiddenException;
import com.korur.oba.dojo.exception.internal.business.ConflictException;
import com.korur.oba.dojo.exception.internal.business.ValidationException;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.organization.entity.OrganizationMember;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.organization.enums.OrganizationMemberRole;
import com.korur.oba.apps.skills.identity.service.OrganizationAccessQueryService;
import com.korur.oba.apps.skills.release.entity.Release;
import com.korur.oba.apps.skills.release.service.ReleaseQueryService;
import com.korur.oba.apps.skills.release.service.ReleaseService;
import com.korur.oba.apps.skills.review.dto.request.ChangeSubmitRequest;
import com.korur.oba.apps.skills.review.dto.request.ReviewRequest;
import com.korur.oba.apps.skills.review.dto.response.ReviewResponse;
import com.korur.oba.apps.skills.review.entity.Review;
import com.korur.oba.apps.skills.review.enums.ReviewDecision;
import com.korur.oba.apps.skills.agentwork.validator.AgentReviewValidator;
import com.korur.oba.apps.skills.review.helper.ReviewAccessHelper;
import com.korur.oba.apps.skills.review.service.ReviewQueryService;
import com.korur.oba.apps.skills.review.validator.ReviewValidator;
import com.korur.oba.apps.skills.review.mapper.ReviewMapper;
import com.korur.oba.apps.skills.review.repository.ReviewRepository;
import com.korur.oba.apps.skills.validation.dto.embedded.Violation;
import com.korur.oba.apps.skills.validation.enums.ViolationRule;
import com.korur.oba.apps.skills.validation.service.ValidationQueryService;
import com.korur.oba.apps.skills.version.dto.response.VersionResponse;
import com.korur.oba.apps.skills.version.entity.Version;
import com.korur.oba.apps.skills.version.enums.VersionSource;
import com.korur.oba.apps.skills.version.enums.VersionStatus;
import com.korur.oba.apps.skills.version.service.VersionQueryService;
import com.korur.oba.apps.skills.version.service.VersionService;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class ReviewServiceImplUnitTest {

    @Mock
    private OrganizationAccessQueryService organizationAccessQueryService;
    @Mock
    private VersionService versionService;
    @Mock
    private VersionQueryService versionQueryService;
    @Mock
    private ReleaseService releaseService;
    @Mock
    private ReleaseQueryService releaseQueryService;
    @Mock
    private ValidationQueryService validationQueryService;
    @Mock
    private ReviewRepository reviewRepository;
    @Mock
    private ReviewMapper reviewMapper;
    @Mock
    private LoggingService loggingService;

    private ReviewServiceImpl service;

    private final UUID organizationId = UUID.randomUUID();
    private final UUID versionId = UUID.randomUUID();
    private final UUID proposerId = UUID.randomUUID();
    private User reviewer;
    private Version version;

    @BeforeEach
    void setUp() {
        service = new ReviewServiceImpl(organizationAccessQueryService, versionService, versionQueryService,
                releaseService, releaseQueryService, validationQueryService, reviewRepository, new ReviewAccessHelper(),
                reviewMapper, loggingService, mock(ReviewQueryService.class), new ReviewValidator(loggingService),
                mock(AgentReviewValidator.class));
        reviewer = User.builder().id(UUID.randomUUID()).email("grace@example.com").build();
        version = Version.builder().id(versionId).organizationId(organizationId).packId(UUID.randomUUID())
                .proposedBy(proposerId).status(VersionStatus.IN_REVIEW).source(VersionSource.MANUAL)
                .executableChange(false).build();
        when(versionQueryService.getEntityById(organizationId, versionId)).thenReturn(version);
        when(reviewRepository.save(any(Review.class))).thenAnswer(invocation -> invocation.getArgument(0));
        when(reviewMapper.toEntity(any(), any(), any())).thenAnswer(invocation -> review(invocation.getArgument(0),
                invocation.getArgument(1), invocation.getArgument(2)));
        // The mapper names the reviewer Grace Hopper.
        when(reviewMapper.toResponse(eq(organizationId), any(Review.class))).thenAnswer(invocation -> reviewResponse(
                invocation.getArgument(1), "Grace Hopper"));
        when(versionQueryService.getVersionResponse(eq(organizationId), any(Version.class)))
                .thenAnswer(invocation -> versionResponse(invocation.getArgument(1)));
        role(OrganizationMemberRole.ADMIN);
    }

    @Test
    void submit_compositionsValid_returnsVersionInReview() {
        User proposer = User.builder().id(proposerId).build();
        when(versionService.submit(proposer, organizationId, versionId, "Allow git status everywhere")).thenReturn(version);
        when(releaseQueryService.validateVersion(organizationId, version)).thenReturn(List.of());

        service.submit(proposer, organizationId, versionId, new ChangeSubmitRequest("Allow git status everywhere"));

        InOrder order = inOrder(versionService, releaseQueryService, validationQueryService);
        order.verify(versionService).submit(proposer, organizationId, versionId, "Allow git status everywhere");
        order.verify(releaseQueryService).validateVersion(organizationId, version);
        order.verify(validationQueryService).requireValid(List.of());
        verify(versionQueryService).getVersionResponse(organizationId, version);
    }

    @Test
    void submit_brokenComposition_refusedWithTheViolations() {
        User proposer = User.builder().id(proposerId).build();
        List<Violation> violations = List.of(new Violation("AGENTS.md", ViolationRule.SYMLINK_DANGLING, "dangling",
                UUID.randomUUID(), null));
        when(versionService.submit(any(), any(), any(), any())).thenReturn(version);
        when(releaseQueryService.validateVersion(organizationId, version)).thenReturn(violations);
        doThrow(new ValidationException(ExceptionDomainSkillsError.VALIDATION_RULES_BROKEN, Map.of()))
                .when(validationQueryService).requireValid(violations);

        ValidationException exception = assertThrows(ValidationException.class,
                () -> service.submit(proposer, organizationId, versionId, new ChangeSubmitRequest("Add a long rule")));

        assertEquals("SKL_CFG_001", exception.getErrorCode());
        verify(versionQueryService, never()).getVersionResponse(any(), any());
    }

    @Test
    void review_approve_approvesThenReleasesEveryComposingRepository() {
        Version approved = Version.builder().id(versionId).packId(version.getPackId()).status(VersionStatus.APPROVED).build();
        Release release = Release.builder().id(UUID.randomUUID()).build();
        when(versionService.approve(organizationId, versionId)).thenReturn(approved);
        when(releaseService.releaseVersion(organizationId, approved)).thenReturn(List.of(release, release));

        service.review(reviewer, organizationId, versionId, new ReviewRequest(ReviewDecision.APPROVE, null));

        InOrder order = inOrder(versionService, releaseService, reviewRepository);
        order.verify(versionService).approve(organizationId, versionId);
        order.verify(releaseService).releaseVersion(organizationId, approved);
        order.verify(reviewRepository).save(any());
        verify(reviewMapper).toResultResponse(any(), any(), anyList());
        verify(releaseQueryService).getReleaseResponses(organizationId, List.of(release, release));
    }

    @Test
    @DisplayName("an approval names its reviewer as the approver, with the name the review was mapped with")
    void review_approve_versionNamesTheReviewerAsApprover() {
        // Arrange
        Version approved = Version.builder().id(versionId).packId(version.getPackId()).proposedBy(proposerId)
                .status(VersionStatus.APPROVED).build();
        when(versionService.approve(organizationId, versionId)).thenReturn(approved);
        when(releaseService.releaseVersion(organizationId, approved)).thenReturn(List.of());
        // The mapper copies the version with the approval's reviewer and name.
        when(reviewMapper.toApprovedVersion(any(), any())).thenAnswer(invocation -> VersionResponse.builder()
                .id(invocation.<VersionResponse>getArgument(0).id())
                .approvedBy(invocation.<ReviewResponse>getArgument(1).reviewerId())
                .approvedByName(invocation.<ReviewResponse>getArgument(1).reviewerName()).build());
        ArgumentCaptor<ReviewResponse> reviewCaptor = ArgumentCaptor.forClass(ReviewResponse.class);
        ArgumentCaptor<ReviewResponse> approvalCaptor = ArgumentCaptor.forClass(ReviewResponse.class);
        ArgumentCaptor<VersionResponse> versionCaptor = ArgumentCaptor.forClass(VersionResponse.class);

        // Act
        service.review(reviewer, organizationId, versionId, new ReviewRequest(ReviewDecision.APPROVE, null));

        // Assert
        verify(reviewMapper).toApprovedVersion(any(VersionResponse.class), approvalCaptor.capture());
        assertEquals(reviewer.getId(), approvalCaptor.getValue().reviewerId());
        assertEquals("Grace Hopper", approvalCaptor.getValue().reviewerName());
        verify(reviewMapper).toResultResponse(reviewCaptor.capture(), versionCaptor.capture(), anyList());
        assertEquals(reviewer.getId(), reviewCaptor.getValue().reviewerId());
        assertEquals(reviewer.getId(), versionCaptor.getValue().approvedBy());
        assertEquals("Grace Hopper", versionCaptor.getValue().approvedByName());
    }

    @Test
    @DisplayName("a comment leaves the version without an approver")
    void review_comment_versionHasNoApprover() {
        // Arrange
        ArgumentCaptor<VersionResponse> versionCaptor = ArgumentCaptor.forClass(VersionResponse.class);

        // Act
        service.review(reviewer, organizationId, versionId, new ReviewRequest(ReviewDecision.COMMENT, "Why this rule?"));

        // Assert
        verify(reviewMapper, never()).toApprovedVersion(any(), any());
        verify(reviewMapper).toResultResponse(any(), versionCaptor.capture(), anyList());
        assertNull(versionCaptor.getValue().approvedBy());
        assertNull(versionCaptor.getValue().approvedByName());
    }

    @Test
    void review_reject_handsBackWithoutRelease() {
        when(versionService.reject(organizationId, versionId)).thenReturn(version);

        service.review(reviewer, organizationId, versionId, new ReviewRequest(ReviewDecision.REJECT, "Too broad"));

        verify(versionService).reject(organizationId, versionId);
        verify(releaseService, never()).releaseVersion(any(), any());
    }

    @Test
    void review_comment_changesOnlyTheReviews() {
        service.review(reviewer, organizationId, versionId, new ReviewRequest(ReviewDecision.COMMENT, "Why this rule?"));

        verify(reviewRepository).save(any());
        verify(versionService, never()).approve(any(), any());
        verify(versionService, never()).reject(any(), any());
    }

    @Test
    void review_rejectWithoutComment_refusedBeforeAnyWrite() {
        assertThrows(ValidationException.class,
                () -> service.review(reviewer, organizationId, versionId, new ReviewRequest(ReviewDecision.REJECT, null)));

        verify(versionService, never()).reject(any(), any());
        verify(reviewRepository, never()).save(any());
    }

    @Test
    void review_byProposer_refusedEvenAsOwner() {
        role(OrganizationMemberRole.OWNER);
        User proposer = User.builder().id(proposerId).build();

        ForbiddenException exception = assertThrows(ForbiddenException.class,
                () -> service.review(proposer, organizationId, versionId, new ReviewRequest(ReviewDecision.APPROVE, null)));

        assertEquals("SKL_CFG_004", exception.getErrorCode());
        verify(versionService, never()).approve(any(), any());
        verify(reviewRepository, never()).save(any());
    }

    @Test
    void review_adminApprovesExecutableChange_refused() {
        version.setExecutableChange(true);

        assertThrows(ForbiddenException.class,
                () -> service.review(reviewer, organizationId, versionId, new ReviewRequest(ReviewDecision.APPROVE, null)));

        verify(versionService, never()).approve(any(), any());
    }

    @Test
    void review_ownerApprovesExecutableChange_allowed() {
        version.setExecutableChange(true);
        role(OrganizationMemberRole.OWNER);
        when(versionService.approve(organizationId, versionId)).thenReturn(version);
        when(releaseService.releaseVersion(organizationId, version)).thenReturn(List.of());

        service.review(reviewer, organizationId, versionId, new ReviewRequest(ReviewDecision.APPROVE, null));

        verify(releaseService).releaseVersion(organizationId, version);
    }

    @Test
    void review_versionNotInReview_conflict() {
        version.setStatus(VersionStatus.DRAFT);

        ConflictException exception = assertThrows(ConflictException.class,
                () -> service.review(reviewer, organizationId, versionId, new ReviewRequest(ReviewDecision.APPROVE, null)));

        assertEquals("SKL_CFG_017", exception.getErrorCode());
        verify(versionService, never()).approve(any(), any());
    }

    private static Review review(UUID reviewedVersionId, UUID reviewerId, ReviewRequest request) {
        return Review.builder().id(UUID.randomUUID()).versionId(reviewedVersionId).reviewerId(reviewerId)
                .decision(request.decision()).comment(request.comment()).build();
    }

    private static ReviewResponse reviewResponse(Review review, String reviewerName) {
        return ReviewResponse.builder().id(review.getId()).versionId(review.getVersionId())
                .reviewerId(review.getReviewerId()).decision(review.getDecision()).comment(review.getComment())
                .createdAt(review.getCreatedAt()).reviewerName(reviewerName).build();
    }

    private static VersionResponse versionResponse(Version source) {
        return VersionResponse.builder().id(source.getId()).packId(source.getPackId()).number(source.getNumber())
                .status(source.getStatus()).proposedBy(source.getProposedBy()).source(source.getSource())
                .reason(source.getReason()).executableChange(source.getExecutableChange()).build();
    }

    private void role(OrganizationMemberRole role) {
        when(organizationAccessQueryService.verifyTenantAccess(any(), any()))
                .thenReturn(OrganizationMember.builder().role(role).build());
    }
}
