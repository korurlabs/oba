package com.korur.oba.apps.skills.review.service.impl;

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
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;

// 2. Third-party

// 3. Java SDK
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

// 4. Internal
import com.korur.oba.dojo.dto.QueryRequest;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.organization.entity.OrganizationMember;
import com.korur.oba.shrine.organization.enums.OrganizationMemberRole;
import com.korur.oba.apps.skills.identity.service.OrganizationAccessQueryService;
import com.korur.oba.apps.skills.release.service.ReleaseQueryService;
import com.korur.oba.apps.skills.review.dto.request.ChangeQueryRequest;
import com.korur.oba.apps.skills.review.dto.response.ChangeDetailResponse;
import com.korur.oba.apps.skills.review.dto.response.ChangeResponse;
import com.korur.oba.apps.skills.review.dto.response.FileHistoryResponse;
import com.korur.oba.apps.skills.review.dto.response.ReviewResponse;
import com.korur.oba.apps.skills.review.entity.Review;
import com.korur.oba.apps.skills.review.enums.ReviewDecision;
import com.korur.oba.apps.skills.agentwork.validator.AgentReviewValidator;
import com.korur.oba.apps.skills.identity.service.SkillsUserQueryService;
import com.korur.oba.apps.skills.pack.service.PackQueryService;
import com.korur.oba.apps.skills.review.helper.ReviewAccessHelper;
import com.korur.oba.apps.skills.review.validator.ReviewValidator;
import com.korur.oba.shrine.organization.service.OrganizationMemberQueryService;
import com.korur.oba.apps.skills.review.mapper.ReviewMapper;
import com.korur.oba.apps.skills.review.repository.ReviewRepository;
import com.korur.oba.apps.skills.version.dto.embedded.FileHistoryEntry;
import com.korur.oba.apps.skills.version.dto.request.VersionQueryRequest;
import com.korur.oba.apps.skills.version.dto.response.VersionResponse;
import com.korur.oba.apps.skills.version.entity.Version;
import com.korur.oba.apps.skills.version.enums.FileChange;
import com.korur.oba.apps.skills.version.enums.VersionSource;
import com.korur.oba.apps.skills.version.enums.VersionStatus;
import com.korur.oba.apps.skills.version.service.VersionQueryService;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class ReviewQueryServiceImplUnitTest {

    private static final UUID ORGANIZATION = UUID.randomUUID();
    private static final UUID PACK = UUID.randomUUID();

    @Mock
    private OrganizationAccessQueryService organizationAccessQueryService;
    @Mock
    private VersionQueryService versionQueryService;
    @Mock
    private ReleaseQueryService releaseQueryService;
    @Mock
    private ReviewRepository reviewRepository;
    @Mock
    private ReviewMapper reviewMapper;
    @Mock
    private LoggingService loggingService;

    private ReviewQueryServiceImpl service;

    private final UUID admin = UUID.randomUUID();
    private final UUID commenter = UUID.randomUUID();

    @BeforeEach
    void setUp() {
        service = new ReviewQueryServiceImpl(organizationAccessQueryService, versionQueryService, releaseQueryService,
                reviewRepository, new ReviewAccessHelper(), reviewMapper, loggingService, mock(SkillsUserQueryService.class),
                mock(OrganizationMemberQueryService.class), mock(PackQueryService.class), mock(AgentReviewValidator.class),
                new ReviewValidator(loggingService));
        // The mapper describes each review with its reviewer's name, in the order given.
        when(reviewMapper.toResponses(eq(ORGANIZATION), anyList()))
                .thenAnswer(invocation -> reviewResponsesOf(invocation.getArgument(1)));
        // The mapper puts each change together from the version and the reviews filed under it.
        when(reviewMapper.toChangeResponses(eq(ORGANIZATION), anyList(), anyMap()))
                .thenAnswer(invocation -> changesOf(invocation.getArgument(1), invocation.getArgument(2)));
        // The mapper opens a change with the version and the reviews it is given; its pack reaches four
        // repositories of the organization.
        when(reviewMapper.toDetailResponse(eq(ORGANIZATION), any(), anyList(), any(), any(), any()))
                .thenAnswer(invocation -> ChangeDetailResponse.builder().version(invocation.getArgument(1))
                        .reviews(invocation.getArgument(2)).repositoryCount(4).build());
        // The mapper copies a version with the reviewer of its approval as the approver.
        when(reviewMapper.toApprovedVersion(any(), any()))
                .thenAnswer(invocation -> approvedCopyOf(invocation.getArgument(0), invocation.getArgument(1)));
        // The mapper builds a history row with the entry's version and the reviews it is given.
        when(reviewMapper.toHistoryResponse(any(), anyList()))
                .thenAnswer(invocation -> FileHistoryResponse.builder()
                        .versionId(invocation.<FileHistoryEntry>getArgument(0).versionId())
                        .reviews(invocation.getArgument(1)).build());
    }

    /** The reviews as the mapper gives them: the admin is Grace Hopper, the commenter Ada Lovelace. */
    private List<ReviewResponse> reviewResponsesOf(List<Review> reviews) {
        Map<UUID, String> reviewerNames = Map.of(admin, "Grace Hopper", commenter, "Ada Lovelace");
        List<ReviewResponse> responses = new ArrayList<>();
        for (Review review : reviews) {
            responses.add(ReviewResponse.builder().id(review.getId()).versionId(review.getVersionId())
                    .reviewerId(review.getReviewerId()).decision(review.getDecision())
                    .reviewerName(reviewerNames.get(review.getReviewerId())).build());
        }
        return responses;
    }

    /** The approved copy as the mapper gives it: the version with the approval's reviewer and name. */
    private static VersionResponse approvedCopyOf(VersionResponse version, ReviewResponse approval) {
        return VersionResponse.builder().id(version.id()).packId(version.packId()).status(version.status())
                .approvedBy(approval.reviewerId()).approvedByName(approval.reviewerName()).build();
    }

    /** The changes as the mapper gives them: each version with the reviews filed under it. */
    private static List<ChangeResponse> changesOf(List<VersionResponse> versions,
                                                  Map<UUID, List<ReviewResponse>> reviewsByVersion) {
        List<ChangeResponse> changes = new ArrayList<>();
        for (VersionResponse version : versions) {
            changes.add(ChangeResponse.builder().version(version).reviews(reviewsByVersion.get(version.id())).build());
        }
        return changes;
    }

    /** A version of the pack in the given state, proposed by Linus. */
    private static VersionResponse aVersion(VersionStatus status) {
        return VersionResponse.builder().id(UUID.randomUUID()).packId(PACK).number(1).status(status)
                .proposedBy(UUID.randomUUID()).source(VersionSource.MANUAL).reason("Tighten the guardrails")
                .executableChange(false).proposedByName("Linus").build();
    }

    /** A review of the version by the reviewer with the given decision. */
    private static Review aReview(UUID versionId, UUID reviewerId, ReviewDecision decision) {
        return Review.builder().id(UUID.randomUUID()).versionId(versionId).reviewerId(reviewerId).decision(decision)
                .comment("Looks right").build();
    }

    private static <T> Page<T> aPageOf(List<T> content) {
        return new PageImpl<>(content, PageRequest.of(0, 20), content.size());
    }

    /** The ids of the reviews, in their order. */
    private static List<UUID> reviewIds(List<ReviewResponse> reviews) {
        List<UUID> ids = new ArrayList<>();
        for (ReviewResponse review : reviews) {
            ids.add(review.id());
        }
        return ids;
    }

    @Nested
    @DisplayName("Listing the changes up for review")
    class GetChanges {

        /** The change list shows the given versions. */
        private void theChangeListShows(VersionResponse... versions) {
            when(versionQueryService.getVersions(eq(ORGANIZATION), any(VersionQueryRequest.class), any()))
                    .thenReturn(aPageOf(List.of(versions)));
        }

        @Test
        @DisplayName("The reviews of the whole page are read in one query and filed under their versions, oldest first")
        void severalReviewedChanges_reviewsReadInOneQueryAndFiledByVersion() {
            // Arrange
            // The first change carries a comment and then an approval, the second a comment.
            VersionResponse first = aVersion(VersionStatus.APPROVED);
            VersionResponse second = aVersion(VersionStatus.IN_REVIEW);
            theChangeListShows(first, second);
            Review comment = aReview(first.id(), commenter, ReviewDecision.COMMENT);
            Review approval = aReview(first.id(), admin, ReviewDecision.APPROVE);
            Review question = aReview(second.id(), admin, ReviewDecision.COMMENT);
            when(reviewRepository.findByVersionIdInOrderByCreatedAtAscIdAsc(List.of(first.id(), second.id())))
                    .thenReturn(List.of(comment, approval, question));

            // Act: a member opens the change list.
            Page<ChangeResponse> changes = service.getChanges(ORGANIZATION, new ChangeQueryRequest());

            // Assert: each change carries its own reviews, oldest first, from one read for the page.
            assertEquals(List.of(comment.getId(), approval.getId()), reviewIds(changes.getContent().get(0).reviews()));
            assertEquals(List.of(question.getId()), reviewIds(changes.getContent().get(1).reviews()));
            verify(reviewRepository, times(1)).findByVersionIdInOrderByCreatedAtAscIdAsc(anyCollection());
        }

        @Test
        @DisplayName("An approved change names the reviewer of its approval as its approver")
        void approvedChange_namesItsApprover() {
            // Arrange
            // The admin approved the change after a comment by someone else.
            VersionResponse approved = aVersion(VersionStatus.APPROVED);
            theChangeListShows(approved);
            when(reviewRepository.findByVersionIdInOrderByCreatedAtAscIdAsc(List.of(approved.id())))
                    .thenReturn(List.of(aReview(approved.id(), commenter, ReviewDecision.COMMENT),
                            aReview(approved.id(), admin, ReviewDecision.APPROVE)));

            // Act: a member opens the change list.
            Page<ChangeResponse> changes = service.getChanges(ORGANIZATION, new ChangeQueryRequest());

            // Assert: the admin is the approver, by id and by name.
            VersionResponse version = changes.getContent().getFirst().version();
            assertEquals(admin, version.approvedBy());
            assertEquals("Grace Hopper", version.approvedByName());
        }

        @Test
        @DisplayName("A change nobody reviewed has an empty review list and no approver")
        void unreviewedChange_hasNoReviewsAndNoApprover() {
            // Arrange
            // A draft nobody has looked at yet.
            VersionResponse draft = aVersion(VersionStatus.DRAFT);
            theChangeListShows(draft);
            when(reviewRepository.findByVersionIdInOrderByCreatedAtAscIdAsc(List.of(draft.id()))).thenReturn(List.of());

            // Act: a member opens the change list.
            Page<ChangeResponse> changes = service.getChanges(ORGANIZATION, new ChangeQueryRequest());

            // Assert: the draft has no reviews and no approver.
            ChangeResponse change = changes.getContent().getFirst();
            assertTrue(change.reviews().isEmpty());
            assertNull(change.version().approvedBy());
        }

        @Test
        @DisplayName("An empty page reads no reviews")
        void emptyPage_readsNoReviews() {
            // Arrange
            // No change matches the filter.
            theChangeListShows();

            // Act: a member opens the change list.
            Page<ChangeResponse> changes = service.getChanges(ORGANIZATION, new ChangeQueryRequest());

            // Assert: the page is empty and no review was read.
            assertTrue(changes.getContent().isEmpty());
            verify(reviewRepository, never()).findByVersionIdInOrderByCreatedAtAscIdAsc(anyCollection());
        }
    }

    @Nested
    @DisplayName("Listing the versions of a pack with who approved them")
    class GetVersionsWithApprovers {

        @Test
        @DisplayName("An approved version names the reviewer of its approval as its approver")
        void approvedVersion_namesItsApprover() {
            // Arrange
            // The admin approved the only version of the page.
            VersionResponse approved = aVersion(VersionStatus.APPROVED);
            VersionQueryRequest request = new VersionQueryRequest();
            when(versionQueryService.getVersions(ORGANIZATION, request)).thenReturn(aPageOf(List.of(approved)));
            when(reviewRepository.findByVersionIdInOrderByCreatedAtAscIdAsc(List.of(approved.id())))
                    .thenReturn(List.of(aReview(approved.id(), admin, ReviewDecision.APPROVE)));

            // Act: a member opens the version list of the pack.
            Page<VersionResponse> versions = service.getVersionsWithApprovers(ORGANIZATION, request);

            // Assert: the admin is the approver, by id and by name.
            assertEquals(admin, versions.getContent().getFirst().approvedBy());
            assertEquals("Grace Hopper", versions.getContent().getFirst().approvedByName());
        }

        @Test
        @DisplayName("A version that only has comments has no approver")
        void commentedVersion_hasNoApprover() {
            // Arrange
            // Someone commented on a draft, which nobody approved.
            VersionResponse draft = aVersion(VersionStatus.DRAFT);
            VersionQueryRequest request = new VersionQueryRequest();
            when(versionQueryService.getVersions(ORGANIZATION, request)).thenReturn(aPageOf(List.of(draft)));
            when(reviewRepository.findByVersionIdInOrderByCreatedAtAscIdAsc(List.of(draft.id())))
                    .thenReturn(List.of(aReview(draft.id(), commenter, ReviewDecision.COMMENT)));

            // Act: a member opens the version list of the pack.
            Page<VersionResponse> versions = service.getVersionsWithApprovers(ORGANIZATION, request);

            // Assert: the draft has no approver.
            assertNull(versions.getContent().getFirst().approvedBy());
        }
    }

    @Nested
    @DisplayName("Opening one change")
    class GetChange {

        private final User reader = User.builder().id(UUID.randomUUID()).build();

        /** A member opens an approved change that the commenter and then the admin reviewed. */
        private VersionResponse anApprovedChangeTheMemberOpens() {
            VersionResponse approved = aVersion(VersionStatus.APPROVED);
            Version stored = Version.builder().id(approved.id()).packId(PACK).status(VersionStatus.APPROVED)
                    .proposedBy(approved.proposedBy()).build();
            when(organizationAccessQueryService.verifyTenantAccess(reader, ORGANIZATION))
                    .thenReturn(OrganizationMember.builder().role(OrganizationMemberRole.MEMBER).build());
            when(versionQueryService.getEntityById(ORGANIZATION, approved.id())).thenReturn(stored);
            when(versionQueryService.getVersionResponse(ORGANIZATION, stored)).thenReturn(approved);
            when(reviewRepository.findByVersionIdInOrderByCreatedAtAscIdAsc(List.of(approved.id())))
                    .thenReturn(List.of(aReview(approved.id(), commenter, ReviewDecision.COMMENT),
                            aReview(approved.id(), admin, ReviewDecision.APPROVE)));
            return approved;
        }

        @Test
        @DisplayName("The opened change carries its reviews, oldest first")
        void openedChange_carriesItsReviewsOldestFirst() {
            // Arrange
            VersionResponse approved = anApprovedChangeTheMemberOpens();

            // Act: the member opens the change.
            ChangeDetailResponse change = service.getChange(reader, ORGANIZATION, approved.id());

            // Assert: the comment comes before the approval.
            assertEquals(commenter, change.reviews().get(0).reviewerId());
            assertEquals(admin, change.reviews().get(1).reviewerId());
        }

        @Test
        @DisplayName("An approved change names the reviewer of its approval as its approver")
        void openedApprovedChange_namesItsApprover() {
            // Arrange
            VersionResponse approved = anApprovedChangeTheMemberOpens();

            // Act: the member opens the change.
            ChangeDetailResponse change = service.getChange(reader, ORGANIZATION, approved.id());

            // Assert: the admin is the approver, by id and by name.
            assertEquals(admin, change.version().approvedBy());
            assertEquals("Grace Hopper", change.version().approvedByName());
        }

        @Test
        @DisplayName("The opened change shows how many repositories its pack reaches, counted in its organization")
        void openedChange_showsTheRepositoriesItsPackReaches() {
            // Arrange
            VersionResponse approved = anApprovedChangeTheMemberOpens();

            // Act: the member opens the change.
            ChangeDetailResponse change = service.getChange(reader, ORGANIZATION, approved.id());

            // Assert: the mapper counted the pack's repositories in the change's organization.
            assertEquals(4, change.repositoryCount());
            verify(reviewMapper).toDetailResponse(eq(ORGANIZATION), any(), anyList(), any(), any(), any());
        }

        @Test
        @DisplayName("Only the approval names the approver: the mapper copies the version with that review")
        void openedApprovedChange_copiesTheVersionWithItsApproval() {
            // Arrange
            VersionResponse approved = anApprovedChangeTheMemberOpens();

            // Act: the member opens the change.
            service.getChange(reader, ORGANIZATION, approved.id());

            // Assert: the version was copied once, with the admin's APPROVE review, not the comment.
            ArgumentCaptor<ReviewResponse> approval = ArgumentCaptor.forClass(ReviewResponse.class);
            verify(reviewMapper, times(1)).toApprovedVersion(eq(approved), approval.capture());
            assertEquals(admin, approval.getValue().reviewerId());
            assertEquals(ReviewDecision.APPROVE, approval.getValue().decision());
        }
    }

    @Nested
    @DisplayName("Reading the history of one file")
    class GetFileHistory {

        private final User reader = User.builder().id(UUID.randomUUID()).build();
        private final UUID openedVersion = UUID.randomUUID();
        private final QueryRequest firstPage = new VersionQueryRequest();

        /** A history entry for a version that changed the file. */
        private FileHistoryEntry anEntry() {
            return FileHistoryEntry.builder()
                    .versionId(UUID.randomUUID())
                    .number(1)
                    .status(VersionStatus.APPROVED)
                    .source(VersionSource.MANUAL)
                    .change(FileChange.MODIFIED)
                    .sha256("abc")
                    .current(false)
                    .proposedBy(UUID.randomUUID())
                    .reason("Tighten the guardrails")
                    .build();
        }

        @Test
        @DisplayName("Every entry carries the reviews of its version")
        void reviewedEntry_carriesItsVersionsReviews() {
            // Arrange
            // The file changed in one version, which the admin approved.
            FileHistoryEntry entry = anEntry();
            when(versionQueryService.getFileHistory(reader, ORGANIZATION, openedVersion, "AGENTS.md", firstPage))
                    .thenReturn(aPageOf(List.of(entry)));
            when(reviewRepository.findByVersionIdInOrderByCreatedAtAscIdAsc(List.of(entry.versionId())))
                    .thenReturn(List.of(aReview(entry.versionId(), admin, ReviewDecision.APPROVE)));

            // Act: the member opens the history of the file.
            Page<FileHistoryResponse> history = service.getFileHistory(reader, ORGANIZATION, openedVersion, "AGENTS.md",
                    firstPage);

            // Assert: the entry carries the admin's approval.
            assertEquals(admin, history.getContent().getFirst().reviews().getFirst().reviewerId());
        }

        @Test
        @DisplayName("An entry whose version nobody reviewed has an empty review list")
        void unreviewedEntry_hasNoReviews() {
            // Arrange
            // The file changed in a version nobody has reviewed.
            FileHistoryEntry entry = anEntry();
            when(versionQueryService.getFileHistory(reader, ORGANIZATION, openedVersion, "AGENTS.md", firstPage))
                    .thenReturn(aPageOf(List.of(entry)));
            when(reviewRepository.findByVersionIdInOrderByCreatedAtAscIdAsc(List.of(entry.versionId())))
                    .thenReturn(List.of());

            // Act: the member opens the history of the file.
            Page<FileHistoryResponse> history = service.getFileHistory(reader, ORGANIZATION, openedVersion, "AGENTS.md",
                    firstPage);

            // Assert: the entry has no reviews.
            assertTrue(history.getContent().getFirst().reviews().isEmpty());
        }
    }
}
