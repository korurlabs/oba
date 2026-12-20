package com.korur.oba.apps.kaya.review.mapper;

// 1. Framework-level
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

// 3. Java SDK
import java.time.Instant;
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kaya.release.dto.response.ReleaseResponse;
import com.korur.oba.apps.kaya.review.dto.request.ReviewRequest;
import com.korur.oba.apps.kaya.review.dto.response.ChangeDetailResponse;
import com.korur.oba.apps.kaya.review.dto.response.ChangeResponse;
import com.korur.oba.apps.kaya.review.dto.response.FileHistoryResponse;
import com.korur.oba.apps.kaya.review.dto.response.ReviewResponse;
import com.korur.oba.apps.kaya.review.dto.response.ReviewResultResponse;
import com.korur.oba.apps.kaya.review.entity.Review;
import com.korur.oba.apps.kaya.review.enums.ReviewDecision;
import com.korur.oba.apps.kaya.validation.dto.embedded.Violation;
import com.korur.oba.apps.kaya.validation.enums.ViolationRule;
import com.korur.oba.apps.kaya.version.dto.embedded.FileHistoryEntry;
import com.korur.oba.apps.kaya.version.dto.response.VersionResponse;
import com.korur.oba.apps.kaya.version.enums.FileChange;
import com.korur.oba.apps.kaya.version.enums.VersionSource;
import com.korur.oba.apps.kaya.version.enums.VersionStatus;
import com.korur.oba.shrine.organization.enums.OrganizationMemberRole;

/**
 * Purpose:
 * Pins every field of a new review and of the review, change, file history and review result
 * responses, so a field left out of a mapping fails here.
 *
 * @docType STANDARD
 * @author Kadir Kara
 * @since 2026-12-20
 * @updated 2026-12-20
 */
@DisplayName("Mapping a review and the changes it belongs to")
class ReviewMapperUnitTest {

    private final ReviewMapper mapper = new ReviewMapper();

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

    // A version under review, with its proposer.
    private static VersionResponse aVersionInReview() {
        return VersionResponse.builder()
                .id(UUID.randomUUID())
                .packId(UUID.randomUUID())
                .number(3)
                .status(VersionStatus.IN_REVIEW)
                .proposedBy(UUID.randomUUID())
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
    @DisplayName("Describing a review with who left it")
    class ToResponse {

        @Test
        @DisplayName("Every field of the review and the reviewer's name reach the response")
        void review_mapsEveryField() {
            // Arrange: a saved approval.
            Review review = anApproval();

            // Act: the review is described with its reviewer's name.
            ReviewResponse reviewResponse = mapper.toResponse(review, "Grace Hopper");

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
        @DisplayName("A reviewer who no longer exists keeps the id but has no name")
        void removedReviewer_keepsIdWithoutName() {
            // Arrange: a saved approval whose reviewer has no name any more.
            Review review = anApproval();

            // Act: the review is described without a name.
            ReviewResponse reviewResponse = mapper.toResponse(review, null);

            // Assert: the reviewer id stays and the name is empty.
            assertThat(reviewResponse.reviewerId()).isEqualTo(review.getReviewerId());
            assertThat(reviewResponse.reviewerName()).isNull();
        }
    }

    @Nested
    @DisplayName("Listing one change up for review")
    class ToChangeResponse {

        @Test
        @DisplayName("The version, the role its approval needs, its reviews and its repository count reach the change")
        void change_mapsEveryField() {
            // Arrange: a version in review with one approval, which two repositories compose.
            VersionResponse version = aVersionInReview();
            List<ReviewResponse> reviews = someReviews();

            // Act: the change is listed.
            ChangeResponse change = mapper.toChangeResponse(version, OrganizationMemberRole.ADMIN, reviews, 2);

            // Assert: every field carries its value.
            assertThat(change.version()).isEqualTo(version);
            assertThat(change.requiredRole()).isEqualTo(OrganizationMemberRole.ADMIN);
            assertThat(change.reviews()).isEqualTo(reviews);
            assertThat(change.repositoryCount()).isEqualTo(2);
        }
    }

    @Nested
    @DisplayName("Opening one change for its review screen")
    class ToDetailResponse {

        @Test
        @DisplayName("The version, the role, the reviews, the broken rules and what the reader may do reach the change")
        void change_mapsEveryField() {
            // Arrange: a version in review that breaks one rule, which the reader may comment on but not approve.
            VersionResponse version = aVersionInReview();
            List<ReviewResponse> reviews = someReviews();
            List<Violation> violations = List.of(new Violation("rule.md", ViolationRule.PATH_NOT_ALLOWED,
                    "Path not allowed", null, List.of(), null));

            // Act: the change is opened.
            ChangeDetailResponse changeDetail = mapper.toDetailResponse(version, OrganizationMemberRole.OWNER, reviews,
                    violations, false, true);

            // Assert: every field carries its value.
            assertThat(changeDetail.version()).isEqualTo(version);
            assertThat(changeDetail.requiredRole()).isEqualTo(OrganizationMemberRole.OWNER);
            assertThat(changeDetail.reviews()).isEqualTo(reviews);
            assertThat(changeDetail.violations()).isEqualTo(violations);
            assertThat(changeDetail.canApprove()).isFalse();
            assertThat(changeDetail.canReview()).isTrue();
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
            List<ReleaseResponse> releases = List.of(new ReleaseResponse(UUID.randomUUID(), UUID.randomUUID(), 1,
                    version.id(), "manifest-sha", "key-1", 5, Instant.parse("2026-12-18T13:00:00Z"), version.packId(),
                    "Core rules", 3, version.proposedBy(), "Ada Lovelace"));

            // Act: the review is answered.
            ReviewResultResponse reviewResult = mapper.toResultResponse(review, version, releases);

            // Assert: every field carries its value.
            assertThat(reviewResult.review()).isEqualTo(review);
            assertThat(reviewResult.version()).isEqualTo(version);
            assertThat(reviewResult.releases()).isEqualTo(releases);
        }
    }
}
