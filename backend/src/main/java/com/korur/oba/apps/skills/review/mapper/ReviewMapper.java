package com.korur.oba.apps.skills.review.mapper;

// 1. Framework-level
import org.springframework.stereotype.Component;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.ArrayList;
import java.util.LinkedHashSet;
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
import com.korur.oba.apps.skills.review.helper.ReviewAccessHelper;
import com.korur.oba.apps.skills.validation.dto.embedded.Violation;
import com.korur.oba.apps.skills.version.dto.embedded.FileHistoryEntry;
import com.korur.oba.apps.skills.version.dto.response.FileDiffResponse;
import com.korur.oba.apps.skills.version.dto.response.VersionResponse;
import com.korur.oba.apps.skills.version.entity.Version;
import com.korur.oba.dojo.util.TextUtil;
import com.korur.oba.shrine.organization.enums.OrganizationMemberRole;

/**
 * Purpose:
 * Builds a {@link Review} from a reviewer's decision and the responses of the changes pages: a
 * review, a change, one opened change, the history of a file, the result of a review and a version
 * with the person who approved it.
 *
 * Bigger picture:
 * A change is a version with the role its approval needs, its reviews and the repositories its
 * pack reaches. The reviewers' names are read here through {@link SkillsUserQueryService}, the
 * repository counts through {@link ReleaseQueryService}, each once per list, and the role comes from
 * {@link ReviewAccessHelper}. The reviews themselves are passed in: they come from the review
 * repository, which a mapper does not read, and
 * {@link com.korur.oba.apps.skills.review.service.ReviewQueryService}, which reads them, builds its
 * responses with this mapper, so the mapper cannot call it back. The version arrives as the version
 * domain built it; its approver is added here from the APPROVE review. Neither a review nor a version
 * response stores its organization, so the methods that read names or counts take it from the caller.
 * Called only inside a transaction of the review services.
 *
 * @docType STANDARD
 * @author Kadir Kara
 * @since 2026-12-20
 * @updated 2026-12-20
 */
@Component
@RequiredArgsConstructor
public class ReviewMapper {

    private final SkillsUserQueryService skillsUserQueryService;
    private final ReleaseQueryService releaseQueryService;
    private final ReviewAccessHelper reviewAccessHelper;

    /**
     * Purpose:
     * Builds the review a reviewer leaves on a version. The id and the timestamps are set when it
     * is saved.
     *
     * Bigger picture:
     * The review command service saves the result as the record of a decision; an APPROVE review is
     * also what names the approver of a version, since a version records none of its own.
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
     * Maps one review with its reviewer's display name, as the answer to a review shows it.
     *
     * Bigger picture:
     * Builds the response the way the list does, so a review looks the same in both places, and a
     * reviewer who left the platform keeps their name. A review stores no organization, so the caller
     * names the one the reviewer is read in.
     *
     * @docType STANDARD
     * @author Kadir Kara
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param organizationId the organization of the reviewed version, in which the reviewer is named
     * @param review         the review
     * @return the review with its reviewer's name
     */
    public ReviewResponse toResponse(UUID organizationId, Review review) {
        // The display name of the reviewer, kept after the reviewer left
        Map<UUID, String> reviewerNames = skillsUserQueryService.getDisplayNamesIncludingDeleted(organizationId,
                List.of(review.getReviewerId()));

        // The response, built as in the list
        List<ReviewResponse> responses = buildResponses(List.of(review), reviewerNames);
        return responses.getFirst();
    }

    /**
     * Purpose:
     * Maps reviews with their reviewers' display names, in the given order.
     *
     * Bigger picture:
     * The reviewers of a whole page are named in one lookup, however many reviews it holds, and a
     * reviewer who left the platform keeps their name. A review stores no organization, so the caller
     * names the one the reviewers are read in.
     *
     * @docType STANDARD
     * @author Kadir Kara
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param organizationId the organization of the reviewed versions, in which the reviewers are named
     * @param reviews        the reviews, in the order to keep
     * @return one response per review, in the same order, each with its reviewer's name
     */
    public List<ReviewResponse> toResponses(UUID organizationId, List<Review> reviews) {
        // Every person who wrote one of the reviews, each once
        Set<UUID> reviewers = selectReviewers(reviews);

        // Their display names in one lookup; a reviewer who left keeps theirs
        Map<UUID, String> reviewerNames = skillsUserQueryService.getDisplayNamesIncludingDeleted(organizationId,
                reviewers);

        // One response per review, in the given order
        return buildResponses(reviews, reviewerNames);
    }

    /**
     * Purpose:
     * Maps the rows of the changes list, in the given order: each version with the role its
     * approval needs, its reviews and the number of repositories its pack reaches now.
     *
     * Bigger picture:
     * The repositories are counted once for all the packs of the page. The reviews come from the
     * caller's one query for the page, because the mapper reads no repository and
     * {@link com.korur.oba.apps.skills.review.service.ReviewQueryService}, which reads them, builds its
     * responses with this mapper. A version response does not carry its organization, so the caller
     * names the one the packs are counted in.
     *
     * @docType STANDARD
     * @author Kadir Kara
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param organizationId   the organization of the versions, in which their packs are counted
     * @param versions         the versions of the page, with their approvers, in the order to keep
     * @param reviewsByVersion the reviews of each version, oldest first; every version has an entry
     * @return one change per version, in the same order
     */
    public List<ChangeResponse> toChangeResponses(UUID organizationId, List<VersionResponse> versions,
                                                  Map<UUID, List<ReviewResponse>> reviewsByVersion) {
        // The pack of every version of the page, each once
        Set<UUID> packs = selectPacks(versions);

        // How many repositories compose each pack now, counted once for all the packs
        Map<UUID, Integer> repositoryCounts = releaseQueryService.countComposingRepositories(organizationId, packs);

        // One change per version, in the given order
        return buildChanges(versions, reviewsByVersion, repositoryCounts);
    }

    /**
     * Purpose:
     * Maps one opened change with the number of repositories its pack reaches now and what the
     * reader may do with it.
     *
     * Bigger picture:
     * The repositories are counted the way the changes list counts them, so the list and the opened
     * change show the same reach. The reviews come from the caller's query, because the mapper reads
     * no repository and {@link com.korur.oba.apps.skills.review.service.ReviewQueryService}, which reads
     * them, builds its responses with this mapper. The broken rules and the two permissions are passed
     * in as well: they are decided for the reader, from the reader's role and a check of every
     * repository that composes the version, which the review query service makes before it maps. A
     * version response does not carry its organization, so the caller names the one its pack is
     * counted in.
     *
     * @docType STANDARD
     * @author Kadir Kara
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param organizationId the organization of the version, in which its pack is counted
     * @param version        the version, with its approver when it has one
     * @param reviews        its reviews, oldest first
     * @param violations     what a submit or an approval would refuse; null when not checked
     * @param canApprove     whether the reader may approve it now
     * @param canReview      whether the reader may comment on it or request changes now
     * @return the opened change
     */
    public ChangeDetailResponse toDetailResponse(UUID organizationId, VersionResponse version,
                                                 List<ReviewResponse> reviews, List<Violation> violations,
                                                 Boolean canApprove, Boolean canReview) {
        // An executable change needs an owner to approve it, any other change an admin
        OrganizationMemberRole requiredRole = reviewAccessHelper.requiredRole(version.executableChange());

        // How many repositories compose the version's pack now, counted as in the list
        Integer repositoryCount = findRepositoryCount(organizationId, version.packId());

        return ChangeDetailResponse.builder()
                .version(version)
                .requiredRole(requiredRole)
                .reviews(reviews)
                .violations(violations)
                .canApprove(canApprove)
                .canReview(canReview)
                .repositoryCount(repositoryCount)
                .build();
    }

    /**
     * Purpose:
     * Copies a version with the reviewer of its APPROVE review as its approver, so a page can say who
     * let the change through.
     *
     * Bigger picture:
     * A version records no approver of its own: the approval is a {@link Review}, which the review
     * domain owns, so the version domain builds the response without one. The review services pick
     * the APPROVE review and this method adds its reviewer, which keeps the copy in a mapper and the
     * version domain free of reviews.
     *
     * @docType STANDARD
     * @author Kadir Kara
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param version  the version as the version domain built it
     * @param approval the APPROVE review of the version, with its reviewer's name
     * @return the same version with approvedBy and approvedByName set
     */
    public VersionResponse toApprovedVersion(VersionResponse version, ReviewResponse approval) {
        return VersionResponse.builder()
                .id(version.id())
                .packId(version.packId())
                .number(version.number())
                .status(version.status())
                .baseVersionId(version.baseVersionId())
                .proposedBy(version.proposedBy())
                .source(version.source())
                .reason(version.reason())
                .executableChange(version.executableChange())
                .manifestSha256(version.manifestSha256())
                .submittedAt(version.submittedAt())
                .decidedAt(version.decidedAt())
                .createdAt(version.createdAt())
                .updatedAt(version.updatedAt())
                .proposedByName(version.proposedByName())
                .approvedBy(approval.reviewerId())
                .approvedByName(approval.reviewerName())
                .baseVersionNumber(version.baseVersionNumber())
                .build();
    }

    /**
     * Purpose:
     * Maps one entry of a file's history with the reviews of its version.
     *
     * Bigger picture:
     * The reviews come from the caller's one query for the page, because the mapper reads no
     * repository and {@link com.korur.oba.apps.skills.review.service.ReviewQueryService}, which reads
     * them, builds its responses with this mapper.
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
     * Bigger picture:
     * The answer to a review, so the reviewer sees the decision, the version's new status and, after
     * an approval, every repository that got a release, without reading them again.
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

    /**
     * Purpose:
     * Turns the reviewer agent's decision into the review a person leaves, with a blank comment stored as none,
     * because the agent's command line sends an empty comment when an approval has nothing to add.
     *
     * Bigger picture:
     * The reviewer agent's decision is recorded by the same steps and in the same rows as a person's review, so it is
     * given the same request; whether the agent may send it is checked afterwards by
     * {@link com.korur.oba.apps.skills.review.validator.ReviewValidator#ensureAgentDecision}.
     *
     * @docType STANDARD
     * @author Kadir Kara
     * @since 2026-12-21
     * @updated 2026-12-21
     * @param request the reviewer agent's decision
     * @return the same decision as a person's review
     */
    public ReviewRequest toReviewRequest(AgentChangeReviewDecisionRequest request) {
        // An empty or blank comment says nothing, so it is stored as none.
        return new ReviewRequest(request.decision(), TextUtil.blankToNull(request.comment()));
    }

    /**
     * Purpose:
     * Maps a config change in review as the reviewer agent reads it: the version, the name of its pack, the rules an
     * approval would refuse it for now and the files it changes.
     *
     * Bigger picture:
     * The answer of the agent change review read, which the reviewer agent's session decides on; the version comes
     * with its proposer's name from {@link com.korur.oba.apps.skills.version.service.VersionQueryService#getVersionResponse}.
     *
     * @docType STANDARD
     * @author Kadir Kara
     * @since 2026-12-21
     * @updated 2026-12-21
     * @param version    the version with its proposer's name
     * @param packName   the name of the pack the version changes
     * @param violations the rules the version breaks now; empty when it may pass
     * @param files      every file the version changes against its base
     * @return the change for the reviewer agent
     */
    public AgentChangeReviewResponse toAgentChangeReviewResponse(VersionResponse version, String packName,
                                                                 List<Violation> violations, List<FileDiffResponse> files) {
        return AgentChangeReviewResponse.builder()
                .version(version)
                .packName(packName)
                .violations(violations)
                .files(files)
                .build();
    }

    /**
     * Purpose:
     * Maps the reviewer agent's stored decision with the status it left the version in.
     *
     * Bigger picture:
     * The answer of the agent change review decision, so the session knows the change was released or sent back
     * without reading it again.
     *
     * @docType STANDARD
     * @author Kadir Kara
     * @since 2026-12-21
     * @updated 2026-12-21
     * @param review  the stored review
     * @param version the version after the decision
     * @return the decision as stored
     */
    public AgentChangeReviewDecisionResponse toAgentDecisionResponse(Review review, Version version) {
        return AgentChangeReviewDecisionResponse.builder()
                .versionId(version.getId())
                .decision(review.getDecision().name())
                .status(version.getStatus().name())
                .reviewId(review.getId())
                .build();
    }

    /**
     * Purpose:
     * Selects the reviewer of every review, each person once, in the order first seen.
     *
     * Bigger picture:
     * Lets {@link #toResponses} name all the reviewers of a page in one lookup.
     *
     * @docType STANDARD
     * @author Kadir Kara
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param reviews the reviews
     * @return the reviewers
     */
    private Set<UUID> selectReviewers(List<Review> reviews) {
        Set<UUID> reviewers = new LinkedHashSet<>();
        // Every review has exactly one reviewer.
        for (Review review : reviews) {
            reviewers.add(review.getReviewerId());
        }
        return reviewers;
    }

    /**
     * Purpose:
     * Builds one response per review, in the given order, with the name already read for it.
     *
     * Bigger picture:
     * Shared by {@link #toResponse} and {@link #toResponses}, so one review and a list of reviews
     * look the same.
     *
     * @docType STANDARD
     * @author Kadir Kara
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param reviews       the reviews
     * @param reviewerNames the display name per reviewer
     * @return one response per review
     */
    private List<ReviewResponse> buildResponses(List<Review> reviews, Map<UUID, String> reviewerNames) {
        List<ReviewResponse> responses = new ArrayList<>();
        // Describe every review, in the order given.
        for (Review review : reviews) {
            responses.add(ReviewResponse.builder()
                    .id(review.getId())
                    .versionId(review.getVersionId())
                    .reviewerId(review.getReviewerId())
                    .decision(review.getDecision())
                    .comment(review.getComment())
                    .createdAt(review.getCreatedAt())
                    .reviewerName(reviewerNames.get(review.getReviewerId()))
                    .build());
        }
        return responses;
    }

    /**
     * Purpose:
     * Selects the pack of every version, each pack once, so their repositories are counted together.
     *
     * Bigger picture:
     * Lets {@link #toChangeResponses} count the repositories of all the packs of a page in one call.
     *
     * @docType STANDARD
     * @author Kadir Kara
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param versions the versions of the page
     * @return the packs
     */
    private Set<UUID> selectPacks(List<VersionResponse> versions) {
        Set<UUID> packs = new LinkedHashSet<>();
        // Every version belongs to exactly one pack.
        for (VersionResponse version : versions) {
            packs.add(version.packId());
        }
        return packs;
    }

    /**
     * Purpose:
     * Counts the repositories that compose one pack now.
     *
     * Bigger picture:
     * Used by {@link #toDetailResponse}; it asks {@link ReleaseQueryService} the same question the
     * changes list asks for a page, so both show the same number.
     *
     * @docType STANDARD
     * @author Kadir Kara
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param organizationId the organization of the pack
     * @param packId         the pack
     * @return the number of composing repositories; 0 when the pack reaches none
     */
    private Integer findRepositoryCount(UUID organizationId, UUID packId) {
        Integer counted = releaseQueryService.countComposingRepositories(organizationId, Set.of(packId)).get(packId);
        // A pack missing from the counts reaches no repository, as in the list.
        if (counted == null) {
            return 0;
        }
        return counted;
    }

    /**
     * Purpose:
     * Builds one change per version, in the given order, from what was read for the whole page.
     *
     * Bigger picture:
     * The last step of {@link #toChangeResponses}: every lookup is done, so this only puts each
     * version together with its role, reviews and count.
     *
     * @docType STANDARD
     * @author Kadir Kara
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param versions         the versions of the page, with their approvers
     * @param reviewsByVersion the reviews of each version, oldest first
     * @param repositoryCounts the repositories that compose each pack now, per pack id
     * @return one change per version
     */
    private List<ChangeResponse> buildChanges(List<VersionResponse> versions,
                                              Map<UUID, List<ReviewResponse>> reviewsByVersion,
                                              Map<UUID, Integer> repositoryCounts) {
        List<ChangeResponse> changes = new ArrayList<>();
        // Describe every version of the page, in the same order.
        for (VersionResponse version : versions) {
            int repositoryCount = 0;
            Integer counted = repositoryCounts.get(version.packId());
            // A pack missing from the counts reaches no repository.
            if (counted != null) {
                repositoryCount = counted;
            }
            changes.add(ChangeResponse.builder()
                    .version(version)
                    .requiredRole(reviewAccessHelper.requiredRole(version.executableChange()))
                    .reviews(reviewsByVersion.get(version.id()))
                    .repositoryCount(repositoryCount)
                    .build());
        }
        return changes;
    }
}
