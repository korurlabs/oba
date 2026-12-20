package com.korur.oba.apps.kaya.review.service.impl;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;

// 2. Third-party

// 3. Java SDK
import java.util.List;
import java.util.Map;
import java.util.UUID;

// 4. Internal
import com.korur.oba.dojo.dto.QueryRequest;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.organization.entity.OrganizationMember;
import com.korur.oba.shrine.organization.enums.OrganizationMemberRole;
import com.korur.oba.apps.kaya.identity.service.KayaUserQueryService;
import com.korur.oba.apps.kaya.identity.service.OrganizationAccessQueryService;
import com.korur.oba.apps.kaya.release.service.ReleaseQueryService;
import com.korur.oba.apps.kaya.review.dto.request.ChangeQueryRequest;
import com.korur.oba.apps.kaya.review.dto.response.ChangeDetailResponse;
import com.korur.oba.apps.kaya.review.dto.response.ChangeResponse;
import com.korur.oba.apps.kaya.review.dto.response.FileHistoryResponse;
import com.korur.oba.apps.kaya.review.dto.response.ReviewResponse;
import com.korur.oba.apps.kaya.review.entity.Review;
import com.korur.oba.apps.kaya.review.enums.ReviewDecision;
import com.korur.oba.apps.kaya.review.helper.ReviewAccessHelper;
import com.korur.oba.apps.kaya.review.mapper.ReviewMapper;
import com.korur.oba.apps.kaya.review.repository.ReviewRepository;
import com.korur.oba.apps.kaya.version.dto.embedded.FileHistoryEntry;
import com.korur.oba.apps.kaya.version.dto.request.VersionQueryRequest;
import com.korur.oba.apps.kaya.version.dto.response.VersionResponse;
import com.korur.oba.apps.kaya.version.entity.Version;
import com.korur.oba.apps.kaya.version.enums.FileChange;
import com.korur.oba.apps.kaya.version.enums.VersionSource;
import com.korur.oba.apps.kaya.version.enums.VersionStatus;
import com.korur.oba.apps.kaya.version.service.VersionQueryService;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.eq;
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
    private KayaUserQueryService kayaUserQueryService;
    @Mock
    private VersionQueryService versionQueryService;
    @Mock
    private ReleaseQueryService releaseQueryService;
    @Mock
    private ReviewRepository reviewRepository;
    @Mock
    private LoggingService loggingService;

    private ReviewQueryServiceImpl service;

    private final UUID admin = UUID.randomUUID();
    private final UUID commenter = UUID.randomUUID();

    @BeforeEach
    void setUp() {
        service = new ReviewQueryServiceImpl(organizationAccessQueryService, kayaUserQueryService, versionQueryService,
                releaseQueryService, reviewRepository, new ReviewAccessHelper(), new ReviewMapper(),
                loggingService);
        // Both reviewers of the organization have a display name.
        when(kayaUserQueryService.getDisplayNames(eq(ORGANIZATION), anyCollection()))
                .thenReturn(Map.of(admin, "Grace Hopper", commenter, "Ada Lovelace"));
    }

    /** A version of the pack in the given state, proposed by Linus. */
    private static VersionResponse aVersion(VersionStatus status) {
        return new VersionResponse(UUID.randomUUID(), PACK, 1, status, null, UUID.randomUUID(), VersionSource.MANUAL,
                "Tighten the guardrails", false, null, null, null, null, null, "Linus", null, null, null);
    }

    /** A review of the version by the reviewer with the given decision. */
    private static Review aReview(UUID versionId, UUID reviewerId, ReviewDecision decision) {
        return Review.builder().id(UUID.randomUUID()).versionId(versionId).reviewerId(reviewerId).decision(decision)
                .comment("Looks right").build();
    }

    private static <T> Page<T> aPageOf(List<T> content) {
        return new PageImpl<>(content, PageRequest.of(0, 20), content.size());
    }

    @Nested
    @DisplayName("Listing the changes up for review")
    class GetChanges {

        /** The change list shows the given versions, and no pack reaches a repository unless a test says so. */
        private void theChangeListShows(VersionResponse... versions) {
            when(versionQueryService.getVersions(eq(ORGANIZATION), any(VersionQueryRequest.class), any()))
                    .thenReturn(aPageOf(List.of(versions)));
            when(releaseQueryService.countComposingRepositories(eq(ORGANIZATION), anyCollection())).thenReturn(Map.of());
        }

        @Test
        @DisplayName("Every review on the page shows the name of the person who wrote it")
        void reviewedChange_showsEachReviewersName() {
            // Arrange
            // One change carries a comment and then an approval.
            VersionResponse approved = aVersion(VersionStatus.APPROVED);
            theChangeListShows(approved);
            when(reviewRepository.findByVersionIdInOrderByCreatedAtAscIdAsc(List.of(approved.id())))
                    .thenReturn(List.of(aReview(approved.id(), commenter, ReviewDecision.COMMENT),
                            aReview(approved.id(), admin, ReviewDecision.APPROVE)));

            // Act: a member opens the change list.
            Page<ChangeResponse> changes = service.getChanges(ORGANIZATION, new ChangeQueryRequest());

            // Assert: the reviews show their writers' names, oldest first.
            List<ReviewResponse> reviews = changes.getContent().getFirst().reviews();
            assertEquals("Ada Lovelace", reviews.get(0).reviewerName());
            assertEquals("Grace Hopper", reviews.get(1).reviewerName());
        }

        @Test
        @DisplayName("The reviewers of the whole page are named in one lookup, not once per change")
        void severalReviewedChanges_reviewersNamedInOneLookup() {
            // Arrange
            // Two changes, each reviewed by a different person.
            VersionResponse first = aVersion(VersionStatus.IN_REVIEW);
            VersionResponse second = aVersion(VersionStatus.IN_REVIEW);
            theChangeListShows(first, second);
            when(reviewRepository.findByVersionIdInOrderByCreatedAtAscIdAsc(List.of(first.id(), second.id())))
                    .thenReturn(List.of(aReview(first.id(), commenter, ReviewDecision.COMMENT),
                            aReview(second.id(), admin, ReviewDecision.COMMENT)));

            // Act: a member opens the change list.
            service.getChanges(ORGANIZATION, new ChangeQueryRequest());

            // Assert: the names were read once for the page.
            verify(kayaUserQueryService, times(1)).getDisplayNames(eq(ORGANIZATION), anyCollection());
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
        @DisplayName("A change shows how many repositories its pack reaches, counted once for the page")
        void changeOfAReachedPack_showsItsRepositoryCount() {
            // Arrange
            // The pack of the change reaches three repositories.
            VersionResponse draft = aVersion(VersionStatus.DRAFT);
            theChangeListShows(draft);
            when(releaseQueryService.countComposingRepositories(eq(ORGANIZATION), anyCollection()))
                    .thenReturn(Map.of(PACK, 3));

            // Act: a member opens the change list.
            Page<ChangeResponse> changes = service.getChanges(ORGANIZATION, new ChangeQueryRequest());

            // Assert: the change shows three repositories, from one count for the page.
            assertEquals(3, changes.getContent().getFirst().repositoryCount());
            verify(releaseQueryService, times(1)).countComposingRepositories(eq(ORGANIZATION), anyCollection());
        }

        @Test
        @DisplayName("A change of a pack that no repository composes shows zero repositories")
        void changeOfAnUnreachedPack_showsZeroRepositories() {
            // Arrange
            // The count knows no repository for the pack of the change.
            VersionResponse draft = aVersion(VersionStatus.DRAFT);
            theChangeListShows(draft);

            // Act: a member opens the change list.
            Page<ChangeResponse> changes = service.getChanges(ORGANIZATION, new ChangeQueryRequest());

            // Assert: the change shows zero repositories.
            assertEquals(0, changes.getContent().getFirst().repositoryCount());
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
        @DisplayName("Every review of the change shows the name of the person who wrote it")
        void openedChange_showsEachReviewersName() {
            // Arrange
            VersionResponse approved = anApprovedChangeTheMemberOpens();

            // Act: the member opens the change.
            ChangeDetailResponse change = service.getChange(reader, ORGANIZATION, approved.id());

            // Assert: the reviews show their writers' names, oldest first.
            assertEquals("Ada Lovelace", change.reviews().get(0).reviewerName());
            assertEquals("Grace Hopper", change.reviews().get(1).reviewerName());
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
    }

    @Nested
    @DisplayName("Reading the history of one file")
    class GetFileHistory {

        private final User reader = User.builder().id(UUID.randomUUID()).build();
        private final UUID openedVersion = UUID.randomUUID();
        private final QueryRequest firstPage = new VersionQueryRequest();

        /** A history entry for a version that changed the file. */
        private FileHistoryEntry anEntry() {
            return new FileHistoryEntry(UUID.randomUUID(), 1, VersionStatus.APPROVED, VersionSource.MANUAL,
                    FileChange.MODIFIED, "abc", false, UUID.randomUUID(), "Tighten the guardrails", null, null);
        }

        @Test
        @DisplayName("Every entry carries its version's reviews with the names of the people who wrote them")
        void reviewedEntry_showsEachReviewersName() {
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

            // Assert: the entry shows the admin's review under the admin's name.
            assertEquals("Grace Hopper", history.getContent().getFirst().reviews().getFirst().reviewerName());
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
