package com.korur.oba.apps.kaya.review.mapper;

// 1. Framework-level
import org.springframework.stereotype.Component;

// 2. Third-party

// 3. Java SDK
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
import com.korur.oba.apps.kaya.validation.dto.embedded.Violation;
import com.korur.oba.apps.kaya.version.dto.embedded.FileHistoryEntry;
import com.korur.oba.apps.kaya.version.dto.response.VersionResponse;
import com.korur.oba.shrine.organization.enums.OrganizationMemberRole;

/**
 * Purpose:
 * Builds a {@link Review} from a reviewer's decision and the responses of the changes pages: a
 * review, a change, one opened change, the history of a file and the result of a review.
 *
 * Bigger picture:
 * A change is a version with the role its approval needs and its reviews. The calling service reads
 * the reviews, the reviewers' names and the repository counts for a whole page at once and passes
 * them in, so nothing here reads the database.
 *
 * @docType STANDARD
 * @author Kadir Kara
 * @since 2026-12-20
 * @updated 2026-12-20
 */
@Component
public class ReviewMapper {

    /**
     * Purpose:
     * Builds the review a reviewer leaves on a version. The id and the timestamps are set when it
     * is saved.
     *
     * @docType STANDARD
     * @author Kadir Kara
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param versionId  the reviewed version
     * @param reviewerId the reviewer
     * @param request    the decision and comment
     * @return the review, not saved yet
     */
    public Review toEntity(UUID versionId, UUID reviewerId, ReviewRequest request) {
        return Review.builder()
                .versionId(versionId)
                .reviewerId(reviewerId)
                .decision(request.decision())
                .comment(request.comment())
                .build();
    }

    /**
     * Purpose:
     * Maps a review with its reviewer's display name.
     *
     * @docType STANDARD
     * @author Kadir Kara
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param review       the review
     * @param reviewerName the reviewer's display name; null when the user no longer exists
     * @return the review
     */
    public ReviewResponse toResponse(Review review, String reviewerName) {
        return ReviewResponse.builder()
                .id(review.getId())
                .versionId(review.getVersionId())
                .reviewerId(review.getReviewerId())
                .decision(review.getDecision())
                .comment(review.getComment())
                .createdAt(review.getCreatedAt())
                .reviewerName(reviewerName)
                .build();
    }

    /**
     * Purpose:
     * Maps one row of the changes list.
     *
     * @docType STANDARD
     * @author Kadir Kara
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param version         the version, with its approver when it has one
     * @param requiredRole    the least role that may approve it
     * @param reviews         its reviews, oldest first
     * @param repositoryCount the repositories that compose its pack now
     * @return the change
     */
    public ChangeResponse toChangeResponse(VersionResponse version, OrganizationMemberRole requiredRole,
                                           List<ReviewResponse> reviews, int repositoryCount) {
        return ChangeResponse.builder()
                .version(version)
                .requiredRole(requiredRole)
                .reviews(reviews)
                .repositoryCount(repositoryCount)
                .build();
    }

    /**
     * Purpose:
     * Maps one opened change with what the reader may do with it.
     *
     * @docType STANDARD
     * @author Kadir Kara
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param version      the version, with its approver when it has one
     * @param requiredRole the least role that may approve it
     * @param reviews      its reviews, oldest first
     * @param violations   what a submit or an approval would refuse; null when not checked
     * @param canApprove   whether the reader may approve it now
     * @param canReview    whether the reader may comment on it or request changes now
     * @return the opened change
     */
    public ChangeDetailResponse toDetailResponse(VersionResponse version, OrganizationMemberRole requiredRole,
                                                 List<ReviewResponse> reviews, List<Violation> violations,
                                                 Boolean canApprove, Boolean canReview) {
        return ChangeDetailResponse.builder()
                .version(version)
                .requiredRole(requiredRole)
                .reviews(reviews)
                .violations(violations)
                .canApprove(canApprove)
                .canReview(canReview)
                .build();
    }

    /**
     * Purpose:
     * Maps one entry of a file's history with the reviews of its version.
     *
     * @docType STANDARD
     * @author Kadir Kara
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param entry   the history entry
     * @param reviews the reviews of its version, oldest first
     * @return the history row
     */
    public FileHistoryResponse toHistoryResponse(FileHistoryEntry entry, List<ReviewResponse> reviews) {
        return FileHistoryResponse.builder()
                .versionId(entry.versionId())
                .number(entry.number())
                .status(entry.status())
                .source(entry.source())
                .change(entry.change())
                .sha256(entry.sha256())
                .current(entry.current())
                .proposedBy(entry.proposedBy())
                .reason(entry.reason())
                .submittedAt(entry.submittedAt())
                .decidedAt(entry.decidedAt())
                .reviews(reviews)
                .build();
    }

    /**
     * Purpose:
     * Maps the result of a review: the review, the version after it and the releases an approval
     * made.
     *
     * @docType STANDARD
     * @author Kadir Kara
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param review   the review just left
     * @param version  the version after the review
     * @param releases the releases the approval made; empty for any other decision
     * @return the review result
     */
    public ReviewResultResponse toResultResponse(ReviewResponse review, VersionResponse version,
                                                 List<ReleaseResponse> releases) {
        return ReviewResultResponse.builder()
                .review(review)
                .version(version)
                .releases(releases)
                .build();
    }
}
