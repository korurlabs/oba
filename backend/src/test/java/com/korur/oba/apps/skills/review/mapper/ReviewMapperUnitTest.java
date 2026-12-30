package com.korur.oba.apps.skills.review.mapper;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

// 3. Java SDK
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.skills.identity.service.SkillsUserQueryService;
import com.korur.oba.apps.skills.release.dto.response.ReleaseResponse;
import com.korur.oba.apps.skills.release.service.ReleaseQueryService;
import com.korur.oba.apps.skills.review.dto.request.AgentChangeReviewDecisionRequest;
import com.korur.oba.apps.skills.review.dto.request.ReviewRequest;
import com.korur.oba.apps.skills.review.dto.response.AgentChangeReviewDecisionResponse;
import com.korur.oba.apps.skills.review.dto.response.AgentChangeReviewResponse;
import com.korur.oba.apps.skills.review.dto.response.ChangeDetailResponse;
import com.korur.oba.apps.skills.review.dto.response.ChangeResponse;
import com.korur.oba.apps.skills.review.dto.response.FileHistoryResponse;
import com.korur.oba.apps.skills.review.dto.response.ReviewResponse;
import com.korur.oba.apps.skills.review.dto.response.ReviewResultResponse;
import com.korur.oba.apps.skills.review.entity.Review;
import com.korur.oba.apps.skills.render.enums.FileMode;
import com.korur.oba.apps.skills.review.enums.ReviewDecision;
import com.korur.oba.apps.skills.review.helper.ReviewAccessHelper;
import com.korur.oba.apps.skills.validation.dto.embedded.Violation;
import com.korur.oba.apps.skills.validation.enums.ViolationRule;
import com.korur.oba.apps.skills.version.dto.embedded.FileHistoryEntry;
import com.korur.oba.apps.skills.version.dto.response.FileDiffResponse;
import com.korur.oba.apps.skills.version.dto.response.VersionResponse;
import com.korur.oba.apps.skills.version.entity.Version;
import com.korur.oba.apps.skills.version.enums.FileChange;
import com.korur.oba.apps.skills.version.enums.VersionSource;
import com.korur.oba.apps.skills.version.enums.VersionStatus;
import com.korur.oba.shrine.organization.enums.OrganizationMemberRole;

/**
 * Purpose:
 * Pins every field of a new review, of the review, change, file history and review result
 * responses and of a version copied with its approver, so a field left out of a mapping fails here.
 *
 * Bigger picture:
 * The reviewers' names come from a mocked {@link SkillsUserQueryService} and the repository counts
 * from a mocked {@link ReleaseQueryService}, so a test chooses what they hold and checks that a list
 * reads each once.
 *
 * @docType STANDARD
 * @author Kadir Kara
 * @since 2026-12-20
 * @updated 2026-12-20
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("Mapping a review and the changes it belongs to")
class ReviewMapperUnitTest {

    private static final UUID ORGANIZATION = UUID.randomUUID();

    @Mock
    private SkillsUserQueryService skillsUserQueryService;
    @Mock
    private ReleaseQueryService releaseQueryService;

    private ReviewMapper mapper;

    @BeforeEach
    void setUp() {
        mapper = new ReviewMapper(skillsUserQueryService, releaseQueryService, new ReviewAccessHelper());
    }

    // A saved approval with every field set to a distinct value.
    private static Review anApproval() {
        return Review.builder()
                .id(UUID.randomUUID())
                .createdAt(Instant.parse("2026-12-18T11:00:00Z"))
                .updatedAt(Instant.parse("2026-12-18T12:00:00Z"))
                .versionId(UUID.randomUUID())
                .reviewerId(UUID.randomUUID())
                .decision(ReviewDecision.APPROVE)
                .comment("Looks right")
                .build();
    }

    // A version under review, with its proposer, that changes nothing that runs on a machine.
    private static VersionResponse aVersionInReview() {
        return aVersionInReview(UUID.randomUUID(), false);
    }

    // A version under review of the given pack, with its proposer and its executable-change flag.
    private static VersionResponse aVersionInReview(UUID packId, boolean executableChange) {
        return VersionResponse.builder()
                .id(UUID.randomUUID())
                .packId(packId)
                .number(3)
                .status(VersionStatus.IN_REVIEW)
                .proposedBy(UUID.randomUUID())
                .executableChange(executableChange)
                .proposedByName("Ada Lovelace")
                .build();
    }

    // The reviews of a version: one approval by a reviewer who still exists.
    private static List<ReviewResponse> someReviews() {
        return List.of(ReviewResponse.builder()
                .id(UUID.randomUUID())
                .reviewerId(UUID.randomUUID())
                .decision(ReviewDecision.APPROVE)
                .reviewerName("Grace Hopper")
                .build());
    }

    @Nested
    @DisplayName("Recording a reviewer's decision on a version")
    class ToEntity {

        @Test
        @DisplayName("The version, the reviewer, the decision and the comment reach the new review")
        void request_mapsEveryField() {
            // Arrange: a reviewer rejects a version with a comment.
            UUID versionId = UUID.randomUUID();
            UUID reviewerId = UUID.randomUUID();
            ReviewRequest request = new ReviewRequest(ReviewDecision.REJECT, "Too long");

            // Act: the review is built.
            Review review = mapper.toEntity(versionId, reviewerId, request);

            // Assert: every field carries its value.
            assertThat(review.getVersionId()).isEqualTo(versionId);
            assertThat(review.getReviewerId()).isEqualTo(reviewerId);
            assertThat(review.getDecision()).isEqualTo(ReviewDecision.REJECT);
            assertThat(review.getComment()).isEqualTo("Too long");
        }

        @Test
        @DisplayName("The id and the timestamps stay empty until the review is saved")
        void request_leavesIdAndTimestampsEmpty() {
            // Arrange: a reviewer comments on a version.
            ReviewRequest request = new ReviewRequest(ReviewDecision.COMMENT, "Why this rule?");

            // Act: the review is built.
            Review review = mapper.toEntity(UUID.randomUUID(), UUID.randomUUID(), request);

            // Assert: no id and no timestamps are set.
            assertThat(review.getId()).isNull();
            assertThat(review.getCreatedAt()).isNull();
            assertThat(review.getUpdatedAt()).isNull();
        }
    }

    @Nested
    @DisplayName("Describing one review with who left it")
    class ToResponse {

        @Test
        @DisplayName("Every field of the review and the reviewer's name reach the response")
        void review_mapsEveryField() {
            // Arrange
            // A saved approval by Grace.
            Review review = anApproval();
            when(skillsUserQueryService.getDisplayNamesIncludingDeleted(ORGANIZATION, List.of(review.getReviewerId())))
                    .thenReturn(Map.of(review.getReviewerId(), "Grace Hopper"));

            // Act: the review is described.
            ReviewResponse reviewResponse = mapper.toResponse(ORGANIZATION, review);

            // Assert: every field carries its value.
            assertThat(reviewResponse.id()).isEqualTo(review.getId());
            assertThat(reviewResponse.versionId()).isEqualTo(review.getVersionId());
            assertThat(reviewResponse.reviewerId()).isEqualTo(review.getReviewerId());
            assertThat(reviewResponse.decision()).isEqualTo(ReviewDecision.APPROVE);
            assertThat(reviewResponse.comment()).isEqualTo("Looks right");
            assertThat(reviewResponse.createdAt()).isEqualTo(Instant.parse("2026-12-18T11:00:00Z"));
            assertThat(reviewResponse.reviewerName()).isEqualTo("Grace Hopper");
        }

        @Test
        @DisplayName("A reviewer who left the platform keeps both the id and the name")
        void reviewerWhoLeft_keepsTheName() {
            // Arrange
            // Grace approved and has left the platform since; the lookup that keeps people who left
            // still names her.
            Review review = anApproval();
            when(skillsUserQueryService.getDisplayNamesIncludingDeleted(ORGANIZATION, List.of(review.getReviewerId())))
                    .thenReturn(Map.of(review.getReviewerId(), "Grace Hopper"));

            // Act: the review is described.
            ReviewResponse reviewResponse = mapper.toResponse(ORGANIZATION, review);

            // Assert: the id and the name both stay, and the lookup that drops people who left is not used.
            assertThat(reviewResponse.reviewerId()).isEqualTo(review.getReviewerId());
            assertThat(reviewResponse.reviewerName()).isEqualTo("Grace Hopper");
        }
    }

    @Nested
    @DisplayName("Describing the reviews of a page with who left them")
    class ToResponses {

        @Test
        @DisplayName("Every field of the review and the reviewer's name reach the response")
        void review_mapsEveryField() {
            // Arrange
            // A saved approval by Grace.
            Review review = anApproval();
            when(skillsUserQueryService.getDisplayNamesIncludingDeleted(ORGANIZATION, Set.of(review.getReviewerId())))
                    .thenReturn(Map.of(review.getReviewerId(), "Grace Hopper"));

            // Act: the page's reviews are described.
            List<ReviewResponse> reviewList = mapper.toResponses(ORGANIZATION, List.of(review));

            // Assert: every field carries its value.
            ReviewResponse reviewResponse = reviewList.getFirst();
            assertThat(reviewResponse.id()).isEqualTo(review.getId());
            assertThat(reviewResponse.versionId()).isEqualTo(review.getVersionId());
            assertThat(reviewResponse.reviewerId()).isEqualTo(review.getReviewerId());
            assertThat(reviewResponse.decision()).isEqualTo(ReviewDecision.APPROVE);
            assertThat(reviewResponse.comment()).isEqualTo("Looks right");
            assertThat(reviewResponse.createdAt()).isEqualTo(Instant.parse("2026-12-18T11:00:00Z"));
            assertThat(reviewResponse.reviewerName()).isEqualTo("Grace Hopper");
        }

        @Test
        @DisplayName("Reviews keep the given order, and a person who wrote several is named in one lookup")
        void reviewsOfOneReviewer_keepTheirOrderAndAreNamedInOneLookup() {
            // Arrange
            // Grace commented on a version and then approved it.
            Review approval = anApproval();
            Review comment = anApproval();
            comment.setReviewerId(approval.getReviewerId());
            comment.setDecision(ReviewDecision.COMMENT);
            when(skillsUserQueryService.getDisplayNamesIncludingDeleted(ORGANIZATION, Set.of(approval.getReviewerId())))
                    .thenReturn(Map.of(approval.getReviewerId(), "Grace Hopper"));

            // Act: the page's reviews are described, oldest first.
            List<ReviewResponse> reviewList = mapper.toResponses(ORGANIZATION, List.of(comment, approval));

            // Assert: the order is kept, both show Grace's name, and the names were read once.
            assertThat(reviewList).extracting(ReviewResponse::id).containsExactly(comment.getId(), approval.getId());
            assertThat(reviewList).extracting(ReviewResponse::reviewerName)
                    .containsExactly("Grace Hopper", "Grace Hopper");
            verify(skillsUserQueryService, times(1)).getDisplayNamesIncludingDeleted(ORGANIZATION, Set.of(approval.getReviewerId()));
        }
    }

    @Nested
    @DisplayName("Listing the changes up for review")
    class ToChangeResponses {

        @Test
        @DisplayName("The version, the role its approval needs, its reviews and its repository count reach the change")
        void change_mapsEveryField() {
            // Arrange
            // A version in review with one approval, whose pack two repositories compose.
            VersionResponse version = aVersionInReview();
            List<ReviewResponse> reviews = someReviews();
            when(releaseQueryService.countComposingRepositories(ORGANIZATION, Set.of(version.packId())))
                    .thenReturn(Map.of(version.packId(), 2));

            // Act: the change list is built.
            List<ChangeResponse> changes = mapper.toChangeResponses(ORGANIZATION, List.of(version),
                    Map.of(version.id(), reviews));

            // Assert: every field carries its value; a change that runs nothing needs an admin.
            ChangeResponse change = changes.getFirst();
            assertThat(change.version()).isEqualTo(version);
            assertThat(change.requiredRole()).isEqualTo(OrganizationMemberRole.ADMIN);
            assertThat(change.reviews()).isEqualTo(reviews);
            assertThat(change.repositoryCount()).isEqualTo(2);
        }

        @Test
        @DisplayName("An executable change needs an owner to approve it")
        void executableChange_needsAnOwner() {
            // Arrange: a version in review that changes something that runs on a developer's machine.
            VersionResponse version = aVersionInReview(UUID.randomUUID(), true);

            // Act: the change list is built.
            List<ChangeResponse> changes = mapper.toChangeResponses(ORGANIZATION, List.of(version),
                    Map.of(version.id(), List.of()));

            // Assert: the change needs an owner.
            assertThat(changes.getFirst().requiredRole()).isEqualTo(OrganizationMemberRole.OWNER);
        }

        @Test
        @DisplayName("A change of a pack that no repository composes shows zero repositories")
        void changeOfAnUnreachedPack_showsZeroRepositories() {
            // Arrange: the count knows no repository for the pack of the change.
            VersionResponse version = aVersionInReview();

            // Act: the change list is built.
            List<ChangeResponse> changes = mapper.toChangeResponses(ORGANIZATION, List.of(version),
                    Map.of(version.id(), List.of()));

            // Assert: the change shows zero repositories.
            assertThat(changes.getFirst().repositoryCount()).isZero();
        }

        @Test
        @DisplayName("Changes keep the given order, and the packs of the page are counted in one call, each once")
        void changesOfTwoPacks_keepTheirOrderAndArePackCountedOnce() {
            // Arrange
            // Two changes of one pack and one of another; the first pack reaches three repositories, the other one.
            UUID corePack = UUID.randomUUID();
            UUID webPack = UUID.randomUUID();
            VersionResponse first = aVersionInReview(corePack, false);
            VersionResponse second = aVersionInReview(webPack, false);
            VersionResponse third = aVersionInReview(corePack, false);
            when(releaseQueryService.countComposingRepositories(ORGANIZATION, Set.of(corePack, webPack)))
                    .thenReturn(Map.of(corePack, 3, webPack, 1));

            // Act: the change list is built.
            List<ChangeResponse> changes = mapper.toChangeResponses(ORGANIZATION, List.of(first, second, third),
                    Map.of(first.id(), List.of(), second.id(), List.of(), third.id(), List.of()));

            // Assert: the order is kept, each change shows its pack's count, and the packs were counted once.
            assertThat(changes).extracting(change -> change.version().id())
                    .containsExactly(first.id(), second.id(), third.id());
            assertThat(changes).extracting(ChangeResponse::repositoryCount).containsExactly(3, 1, 3);
            verify(releaseQueryService, times(1)).countComposingRepositories(ORGANIZATION, Set.of(corePack, webPack));
        }
    }

    @Nested
    @DisplayName("Opening one change for its review screen")
    class ToDetailResponse {

        @Test
        @DisplayName("The version, the role, the reviews, the broken rules, what the reader may do and the reach "
                + "reach the change")
        void change_mapsEveryField() {
            // Arrange
            // An executable version in review that breaks one rule, which the reader may comment on but not
            // approve; four repositories compose its pack.
            VersionResponse version = aVersionInReview(UUID.randomUUID(), true);
            List<ReviewResponse> reviews = someReviews();
            List<Violation> violations = List.of(new Violation("rule.md", ViolationRule.PATH_NOT_ALLOWED,
                    "Path not allowed", null, List.of(), null));
            when(releaseQueryService.countComposingRepositories(ORGANIZATION, Set.of(version.packId())))
                    .thenReturn(Map.of(version.packId(), 4));

            // Act: the change is opened.
            ChangeDetailResponse changeDetail = mapper.toDetailResponse(ORGANIZATION, version, reviews, violations,
                    false, true);

            // Assert: every field carries its value; the executable change needs an owner.
            assertThat(changeDetail.version()).isEqualTo(version);
            assertThat(changeDetail.requiredRole()).isEqualTo(OrganizationMemberRole.OWNER);
            assertThat(changeDetail.reviews()).isEqualTo(reviews);
            assertThat(changeDetail.violations()).isEqualTo(violations);
            assertThat(changeDetail.canApprove()).isFalse();
            assertThat(changeDetail.canReview()).isTrue();
            assertThat(changeDetail.repositoryCount()).isEqualTo(4);
        }

        @Test
        @DisplayName("A change that runs nothing needs an admin to approve it")
        void plainChange_needsAnAdmin() {
            // Arrange: a version in review that changes nothing that runs on a machine.
            VersionResponse version = aVersionInReview();

            // Act: the change is opened.
            ChangeDetailResponse changeDetail = mapper.toDetailResponse(ORGANIZATION, version, List.of(), null, false,
                    false);

            // Assert: the change needs an admin.
            assertThat(changeDetail.requiredRole()).isEqualTo(OrganizationMemberRole.ADMIN);
        }

        @Test
        @DisplayName("A change whose pack no repository composes reaches none")
        void packWithoutRepositories_reachesNone() {
            // Arrange: a version of a pack that the count leaves out.
            VersionResponse version = aVersionInReview();
            when(releaseQueryService.countComposingRepositories(ORGANIZATION, Set.of(version.packId())))
                    .thenReturn(Map.of());

            // Act: the change is opened.
            ChangeDetailResponse changeDetail = mapper.toDetailResponse(ORGANIZATION, version, List.of(), null, false,
                    false);

            // Assert: the change reaches no repository.
            assertThat(changeDetail.repositoryCount()).isZero();
        }
    }

    @Nested
    @DisplayName("Naming who approved a version")
    class ToApprovedVersion {

        @Test
        @DisplayName("Every field of the version stays, and the approval's reviewer and name become its approver")
        void approvedVersion_keepsEveryFieldAndNamesTheApprover() {
            // Arrange
            // Version 7, built on version 6 and proposed by Ada, that Grace approved.
            VersionResponse version = VersionResponse.builder()
                    .id(UUID.randomUUID())
                    .packId(UUID.randomUUID())
                    .number(7)
                    .status(VersionStatus.APPROVED)
                    .baseVersionId(UUID.randomUUID())
                    .proposedBy(UUID.randomUUID())
                    .source(VersionSource.CLI)
                    .reason("Shorter answers")
                    .executableChange(true)
                    .manifestSha256("manifest-sha")
                    .submittedAt(Instant.parse("2026-12-18T09:00:00Z"))
                    .decidedAt(Instant.parse("2026-12-18T10:00:00Z"))
                    .createdAt(Instant.parse("2026-12-18T08:00:00Z"))
                    .updatedAt(Instant.parse("2026-12-19T08:00:00Z"))
                    .proposedByName("Ada Lovelace")
                    .baseVersionNumber(6)
                    .build();
            ReviewResponse approval = ReviewResponse.builder()
                    .id(UUID.randomUUID())
                    .versionId(version.id())
                    .reviewerId(UUID.randomUUID())
                    .decision(ReviewDecision.APPROVE)
                    .reviewerName("Grace Hopper")
                    .build();

            // Act: the approver is added.
            VersionResponse approved = mapper.toApprovedVersion(version, approval);

            // Assert: every field of the version carries its value, and Grace is the approver.
            assertThat(approved.id()).isEqualTo(version.id());
            assertThat(approved.packId()).isEqualTo(version.packId());
            assertThat(approved.number()).isEqualTo(7);
            assertThat(approved.status()).isEqualTo(VersionStatus.APPROVED);
            assertThat(approved.baseVersionId()).isEqualTo(version.baseVersionId());
            assertThat(approved.proposedBy()).isEqualTo(version.proposedBy());
            assertThat(approved.source()).isEqualTo(VersionSource.CLI);
            assertThat(approved.reason()).isEqualTo("Shorter answers");
            assertThat(approved.executableChange()).isTrue();
            assertThat(approved.manifestSha256()).isEqualTo("manifest-sha");
            assertThat(approved.submittedAt()).isEqualTo(Instant.parse("2026-12-18T09:00:00Z"));
            assertThat(approved.decidedAt()).isEqualTo(Instant.parse("2026-12-18T10:00:00Z"));
            assertThat(approved.createdAt()).isEqualTo(Instant.parse("2026-12-18T08:00:00Z"));
            assertThat(approved.updatedAt()).isEqualTo(Instant.parse("2026-12-19T08:00:00Z"));
            assertThat(approved.proposedByName()).isEqualTo("Ada Lovelace");
            assertThat(approved.approvedBy()).isEqualTo(approval.reviewerId());
            assertThat(approved.approvedByName()).isEqualTo("Grace Hopper");
            assertThat(approved.baseVersionNumber()).isEqualTo(6);
        }

        @Test
        @DisplayName("An approver who left the platform is still named on the approved version")
        void approverWhoLeft_isStillNamed() {
            // Arrange
            // Grace approved and has left the platform since; her review is described with the lookup
            // that keeps people who left.
            VersionResponse version = aVersionInReview();
            Review review = anApproval();
            when(skillsUserQueryService.getDisplayNamesIncludingDeleted(ORGANIZATION, Set.of(review.getReviewerId())))
                    .thenReturn(Map.of(review.getReviewerId(), "Grace Hopper"));
            ReviewResponse approval = mapper.toResponses(ORGANIZATION, List.of(review)).getFirst();

            // Act: the approver is added.
            VersionResponse approved = mapper.toApprovedVersion(version, approval);

            // Assert: the approver id and name are both set, and the lookup that drops people who left is not used.
            assertThat(approved.approvedBy()).isEqualTo(review.getReviewerId());
            assertThat(approved.approvedByName()).isEqualTo("Grace Hopper");
        }
    }

    @Nested
    @DisplayName("Reading one version in the history of a file")
    class ToHistoryResponse {

        @Test
        @DisplayName("Every field of the history entry and the reviews of its version reach the row")
        void entry_mapsEveryField() {
            // Arrange: a history entry with every field set, and the reviews of its version.
            FileHistoryEntry entry = FileHistoryEntry.builder()
                    .versionId(UUID.randomUUID())
                    .number(4)
                    .status(VersionStatus.APPROVED)
                    .source(VersionSource.MANUAL)
                    .change(FileChange.ADDED)
                    .sha256("file-sha")
                    .current(true)
                    .proposedBy(UUID.randomUUID())
                    .reason("New rule")
                    .submittedAt(Instant.parse("2026-12-17T09:00:00Z"))
                    .decidedAt(Instant.parse("2026-12-17T10:00:00Z"))
                    .build();
            List<ReviewResponse> reviews = someReviews();

            // Act: the history row is built.
            FileHistoryResponse historyRow = mapper.toHistoryResponse(entry, reviews);

            // Assert: every field carries its value.
            assertThat(historyRow.versionId()).isEqualTo(entry.versionId());
            assertThat(historyRow.number()).isEqualTo(4);
            assertThat(historyRow.status()).isEqualTo(VersionStatus.APPROVED);
            assertThat(historyRow.source()).isEqualTo(VersionSource.MANUAL);
            assertThat(historyRow.change()).isEqualTo(FileChange.ADDED);
            assertThat(historyRow.sha256()).isEqualTo("file-sha");
            assertThat(historyRow.current()).isTrue();
            assertThat(historyRow.proposedBy()).isEqualTo(entry.proposedBy());
            assertThat(historyRow.reason()).isEqualTo("New rule");
            assertThat(historyRow.submittedAt()).isEqualTo(Instant.parse("2026-12-17T09:00:00Z"));
            assertThat(historyRow.decidedAt()).isEqualTo(Instant.parse("2026-12-17T10:00:00Z"));
            assertThat(historyRow.reviews()).isEqualTo(reviews);
        }
    }

    @Nested
    @DisplayName("Answering a review")
    class ToResultResponse {

        @Test
        @DisplayName("The review, the version after it and the releases the approval made reach the answer")
        void approval_mapsEveryField() {
            // Arrange: an approval, the approved version and the one release it made.
            ReviewResponse review = someReviews().getFirst();
            VersionResponse version = aVersionInReview();
            List<ReleaseResponse> releases = List.of(ReleaseResponse.builder()
                    .id(UUID.randomUUID())
                    .repositoryId(UUID.randomUUID())
                    .number(1)
                    .causeVersionId(version.id())
                    .manifestSha256("manifest-sha")
                    .keyId("key-1")
                    .fileCount(5)
                    .createdAt(Instant.parse("2026-12-18T13:00:00Z"))
                    .causePackId(version.packId())
                    .causePackName("Core rules")
                    .causeVersionNumber(3)
                    .causeVersionProposedBy(version.proposedBy())
                    .causeVersionProposedByName("Ada Lovelace")
                    .build());

            // Act: the review is answered.
            ReviewResultResponse reviewResult = mapper.toResultResponse(review, version, releases);

            // Assert: every field carries its value.
            assertThat(reviewResult.review()).isEqualTo(review);
            assertThat(reviewResult.version()).isEqualTo(version);
            assertThat(reviewResult.releases()).isEqualTo(releases);
        }
    }

    @Nested
    @DisplayName("Turning the reviewer agent's decision into a review")
    class ToReviewRequest {

        @Test
        @DisplayName("The decision and the comment become the review a person would leave")
        void decisionWithComment_mapsEveryField() {
            // Arrange: a rejection by the reviewer agent that explains itself.
            AgentChangeReviewDecisionRequest request = new AgentChangeReviewDecisionRequest(UUID.randomUUID(),
                    Instant.parse("2026-12-21T09:15:00Z"), ReviewDecision.REJECT, "Keep LoggingService");

            // Act: the decision is mapped to a review request.
            ReviewRequest reviewRequest = mapper.toReviewRequest(request);

            // Assert: the decision and the comment carry over.
            assertThat(reviewRequest.decision()).isEqualTo(ReviewDecision.REJECT);
            assertThat(reviewRequest.comment()).isEqualTo("Keep LoggingService");
        }

        @Test
        @DisplayName("A blank comment is stored as none")
        void blankComment_becomesNone() {
            // Arrange: an approval whose comment is only spaces.
            AgentChangeReviewDecisionRequest request = new AgentChangeReviewDecisionRequest(UUID.randomUUID(),
                    Instant.parse("2026-12-21T09:15:00Z"), ReviewDecision.APPROVE, "   ");

            // Act: the decision is mapped to a review request.
            ReviewRequest reviewRequest = mapper.toReviewRequest(request);

            // Assert: the decision stays and the comment is none.
            assertThat(reviewRequest.decision()).isEqualTo(ReviewDecision.APPROVE);
            assertThat(reviewRequest.comment()).isNull();
        }
    }

    @Nested
    @DisplayName("Reading a change in review as the reviewer agent")
    class ToAgentChangeReviewResponse {

        @Test
        @DisplayName("The version, the pack name, the broken rules and the files reach the agent")
        void change_mapsEveryField() {
            // Arrange: a version in review, its pack name, one broken rule and one changed file.
            VersionResponse version = aVersionInReview();
            List<Violation> violations = List.of(new Violation("rule.md", ViolationRule.PATH_NOT_ALLOWED,
                    "Path not allowed", null, List.of(), null));
            List<FileDiffResponse> files = List.of(FileDiffResponse.builder()
                    .path(".agents/rules/core.md")
                    .change(FileChange.MODIFIED)
                    .oldMode(FileMode.FILE)
                    .newMode(FileMode.FILE)
                    .oldSha256("old-sha")
                    .newSha256("new-sha")
                    .oldSymlinkTarget("old-target")
                    .newSymlinkTarget("new-target")
                    .binary(false)
                    .unifiedDiff("-old\n+new\n")
                    .build());

            // Act: the change is mapped for the reviewer agent.
            AgentChangeReviewResponse response = mapper.toAgentChangeReviewResponse(version, "org-pack", violations,
                    files);

            // Assert: every field carries its value.
            assertThat(response.version()).isEqualTo(version);
            assertThat(response.packName()).isEqualTo("org-pack");
            assertThat(response.violations()).isEqualTo(violations);
            assertThat(response.files()).isEqualTo(files);
        }
    }

    @Nested
    @DisplayName("Answering the reviewer agent with its stored decision")
    class ToAgentDecisionResponse {

        @Test
        @DisplayName("The version, the decision, the status after it and the review id reach the agent")
        void decision_mapsEveryField() {
            // Arrange: a stored approval and the version it released.
            Review review = anApproval();
            Version version = Version.builder().id(UUID.randomUUID()).status(VersionStatus.APPROVED).build();

            // Act: the stored decision is mapped for the reviewer agent.
            AgentChangeReviewDecisionResponse response = mapper.toAgentDecisionResponse(review, version);

            // Assert: every field carries its value.
            assertThat(response.versionId()).isEqualTo(version.getId());
            assertThat(response.decision()).isEqualTo("APPROVE");
            assertThat(response.status()).isEqualTo("APPROVED");
            assertThat(response.reviewId()).isEqualTo(review.getId());
        }
    }
}
