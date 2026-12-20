package com.korur.oba.apps.kaya.review.service.impl;

// 1. Framework-level
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

// 4. Internal
import com.korur.oba.dojo.dto.QueryRequest;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.organization.enums.OrganizationMemberRole;
import com.korur.oba.apps.kaya.identity.service.KayaUserQueryService;
import com.korur.oba.apps.kaya.identity.service.OrganizationAccessQueryService;
import com.korur.oba.apps.kaya.release.service.ReleaseQueryService;
import com.korur.oba.apps.kaya.review.constant.service.ReviewServiceLogConstant;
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
import com.korur.oba.apps.kaya.review.service.ReviewQueryService;
import com.korur.oba.apps.kaya.validation.dto.embedded.Violation;
import com.korur.oba.apps.kaya.version.dto.embedded.FileHistoryEntry;
import com.korur.oba.apps.kaya.version.dto.request.VersionQueryRequest;
import com.korur.oba.apps.kaya.version.dto.response.VersionResponse;
import com.korur.oba.apps.kaya.version.entity.Version;
import com.korur.oba.apps.kaya.version.enums.VersionStatus;
import com.korur.oba.apps.kaya.version.service.VersionQueryService;

/**
 * Implements {@link ReviewQueryService}: lists changes and their reviews and checks a version against
 * every repository that composes it through {@link ReleaseQueryService}.
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class ReviewQueryServiceImpl implements ReviewQueryService {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(ReviewQueryServiceImpl.class);

    private final OrganizationAccessQueryService organizationAccessQueryService;
    private final KayaUserQueryService kayaUserQueryService;
    private final VersionQueryService versionQueryService;
    private final ReleaseQueryService releaseQueryService;
    private final ReviewRepository reviewRepository;
    private final ReviewAccessHelper reviewAccessHelper;
    private final ReviewMapper reviewMapper;
    private final LoggingService loggingService;

    @Override
    public Page<ChangeResponse> getChanges(UUID organizationId, ChangeQueryRequest request) {
        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, ReviewServiceLogConstant.LISTING_CHANGES,
                organizationId, request.getPackId(), request.getStatus());
        VersionQueryRequest filter = new VersionQueryRequest();
        filter.setPackId(request.getPackId());
        filter.setStatus(request.getStatus());
        // The request pages and orders the list: most recently changed first.
        Page<VersionResponse> versions = versionQueryService.getVersions(organizationId, filter, request);
        // The versions of the page, whose reviews are read together.
        List<UUID> pageVersions = selectVersions(versions.getContent());
        // Every review of the page with its reviewer's name, read once for the whole page.
        Map<UUID, List<ReviewResponse>> reviewResponses = findReviewResponses(organizationId, pageVersions);
        // Each approved version names who approved it, which only its APPROVE review records.
        List<VersionResponse> versionsWithApprovers = buildVersionsWithApprovers(versions.getContent(), reviewResponses);
        // How many repositories each pack of the page reaches, counted once for all the packs.
        Map<UUID, Integer> repositoryCounts = releaseQueryService.countComposingRepositories(organizationId,
                selectPacks(versions.getContent()));
        // Put each change together: the version, the role its approval needs, its reviews and its reach.
        List<ChangeResponse> changes = buildChanges(versionsWithApprovers, reviewResponses, repositoryCounts);
        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, ReviewServiceLogConstant.CHANGES_LISTED,
                changes.size(), versions.getTotalElements(), organizationId);
        return new PageImpl<>(changes, versions.getPageable(), versions.getTotalElements());
    }

    @Override
    public Page<VersionResponse> getVersionsWithApprovers(UUID organizationId, VersionQueryRequest request) {
        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, ReviewServiceLogConstant.LISTING_VERSIONS_WITH_APPROVERS,
                organizationId, request);
        // The page of versions, with their proposers' names and base numbers.
        Page<VersionResponse> versions = versionQueryService.getVersions(organizationId, request);
        // The versions of the page, whose reviews are read together.
        List<UUID> pageVersions = selectVersions(versions.getContent());
        // Every review of the page with its reviewer's name; the APPROVE one names the approver.
        Map<UUID, List<ReviewResponse>> reviewResponses = findReviewResponses(organizationId, pageVersions);
        // Each approved version with the person who approved it.
        List<VersionResponse> versionsWithApprovers = buildVersionsWithApprovers(versions.getContent(), reviewResponses);
        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, ReviewServiceLogConstant.VERSIONS_WITH_APPROVERS_LISTED,
                versionsWithApprovers.size(), organizationId);
        return new PageImpl<>(versionsWithApprovers, versions.getPageable(), versions.getTotalElements());
    }

    @Override
    public ChangeDetailResponse getChange(User user, UUID organizationId, UUID versionId) {
        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, ReviewServiceLogConstant.READING_CHANGE,
                versionId, organizationId, user.getId());
        OrganizationMemberRole role = organizationAccessQueryService.verifyTenantAccess(user, organizationId).getRole();
        Version version = versionQueryService.getEntityById(organizationId, versionId);
        // The version's reviews, oldest first, with their reviewers' names.
        Map<UUID, List<ReviewResponse>> reviewResponses = findReviewResponses(organizationId, List.of(versionId));
        List<ReviewResponse> reviews = reviewResponses.get(versionId);
        OrganizationMemberRole requiredRole = reviewAccessHelper.requiredRole(version.getExecutableChange());
        // The version with its proposer's name, its base number and, once approved, its approver.
        VersionResponse response = buildVersionsWithApprovers(
                List.of(versionQueryService.getVersionResponse(organizationId, version)), reviewResponses).getFirst();
        if (version.getStatus() == VersionStatus.DRAFT && user.getId().equals(version.getProposedBy())) {
            // A submit checks the same compositions, so the proposer sees what it would refuse.
            List<Violation> violations = releaseQueryService.validateVersion(organizationId, version);
            return reviewMapper.toDetailResponse(response, requiredRole, reviews, violations, false, false);
        }
        if (version.getStatus() != VersionStatus.IN_REVIEW) {
            return reviewMapper.toDetailResponse(response, requiredRole, reviews, null, false, false);
        }

        List<Violation> violations = releaseQueryService.validateVersion(organizationId, version);
        boolean canApprove = baseIsCurrent(organizationId, version) && violations.isEmpty()
                && reviewAccessHelper.refusal(user.getId(), role, version, true).isEmpty();
        boolean canReview = reviewAccessHelper.refusal(user.getId(), role, version, false).isEmpty();
        return reviewMapper.toDetailResponse(response, requiredRole, reviews, violations, canApprove, canReview);
    }

    @Override
    public Page<FileHistoryResponse> getFileHistory(User user, UUID organizationId, UUID versionId, String path,
                                                    QueryRequest page) {
        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, ReviewServiceLogConstant.READING_HISTORY,
                path, versionId, organizationId, user.getId());
        Page<FileHistoryEntry> entries = versionQueryService.getFileHistory(user, organizationId, versionId, path, page);
        // The versions of the page, whose reviews are read together.
        List<UUID> pageVersions = selectHistoryVersions(entries.getContent());
        // Every review of the page with its reviewer's name, read once for the whole page.
        Map<UUID, List<ReviewResponse>> reviewResponses = findReviewResponses(organizationId, pageVersions);
        // Each history entry with its reviews.
        List<FileHistoryResponse> history = buildHistory(entries.getContent(), reviewResponses);
        return new PageImpl<>(history, entries.getPageable(), entries.getTotalElements());
    }

    /**
     * Picks the ids of the versions of a page, in page order.
     *
     * @docType STANDARD
     * @author Kadir Kara
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param versions the versions of the page
     * @return their ids
     */
    private List<UUID> selectVersions(List<VersionResponse> versions) {
        List<UUID> pageVersions = new ArrayList<>();
        // Every row of the page is one version.
        for (VersionResponse version : versions) {
            pageVersions.add(version.id());
        }
        return pageVersions;
    }

    /**
     * Picks the ids of the versions of a page of file history, in page order.
     *
     * @docType STANDARD
     * @author Kadir Kara
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param entries the history entries of the page
     * @return the ids of their versions
     */
    private List<UUID> selectHistoryVersions(List<FileHistoryEntry> entries) {
        List<UUID> pageVersions = new ArrayList<>();
        // Every entry of the history is one version that changed the file.
        for (FileHistoryEntry entry : entries) {
            pageVersions.add(entry.versionId());
        }
        return pageVersions;
    }

    /**
     * Reads every review of a page of versions in one query, names their reviewers in one lookup
     * and files the reviews by version, so a page costs the same two reads at any size.
     *
     * @docType STANDARD
     * @author Kadir Kara
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param organizationId the organization of the versions
     * @param pageVersions   the versions of the page
     * @return the reviews per version id, oldest first; every version of the page has an entry,
     *         empty when nobody reviewed it
     */
    private Map<UUID, List<ReviewResponse>> findReviewResponses(UUID organizationId, List<UUID> pageVersions) {
        Map<UUID, List<ReviewResponse>> reviewResponses = new HashMap<>();
        // Give every version of the page its list, so a version nobody reviewed shows an empty one.
        for (UUID versionId : pageVersions) {
            reviewResponses.put(versionId, new ArrayList<>());
        }
        // An empty page has no reviews to read.
        if (pageVersions.isEmpty()) {
            return reviewResponses;
        }
        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, ReviewServiceLogConstant.READING_REVIEWS, pageVersions.size());
        List<Review> reviews = reviewRepository.findByVersionIdInOrderByCreatedAtAscIdAsc(pageVersions);
        Set<UUID> reviewers = new LinkedHashSet<>();
        // Note every reviewer once, so all their names are read in one lookup.
        for (Review review : reviews) {
            reviewers.add(review.getReviewerId());
        }
        Map<UUID, String> reviewerNames = kayaUserQueryService.getDisplayNames(organizationId, reviewers);
        // File each review under its version with its reviewer's name, keeping the oldest-first order of the query.
        for (Review review : reviews) {
            reviewResponses.get(review.getVersionId())
                    .add(reviewMapper.toResponse(review, reviewerNames.get(review.getReviewerId())));
        }
        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, ReviewServiceLogConstant.REVIEWS_READ, reviews.size(),
                pageVersions.size());
        return reviewResponses;
    }

    /**
     * Adds to every approved version the reviewer of its APPROVE review. Reviews come oldest
     * first, so the last approval is the one that counts; a version is approved at most once.
     *
     * @docType STANDARD
     * @author Kadir Kara
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param versions the versions of the page
     * @param reviews  the reviews per version id, each version of the page with an entry
     * @return the versions in the same order, an approved one with approvedBy and approvedByName set
     */
    private List<VersionResponse> buildVersionsWithApprovers(List<VersionResponse> versions,
                                                             Map<UUID, List<ReviewResponse>> reviews) {
        List<VersionResponse> versionsWithApprovers = new ArrayList<>();
        // Describe every version of the page, in the same order.
        for (VersionResponse version : versions) {
            ReviewResponse approval = null;
            // The APPROVE review, if any, names the approver.
            for (ReviewResponse review : reviews.get(version.id())) {
                if (review.decision() == ReviewDecision.APPROVE) {
                    approval = review;
                }
            }
            // A version nobody approved through a review, such as a draft or an imported seed, stays as it is.
            if (approval == null) {
                versionsWithApprovers.add(version);
            } else {
                versionsWithApprovers.add(version.withApprover(approval.reviewerId(), approval.reviewerName()));
            }
        }
        return versionsWithApprovers;
    }

    /**
     * Picks the packs of the versions of a page, each once, so their reach is counted together.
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
     * Puts every change of a page together from what the list read for the whole page.
     *
     * @docType STANDARD
     * @author Kadir Kara
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param versions         the versions of the page, with their approvers
     * @param reviews          the reviews per version id, each version of the page with an entry
     * @param repositoryCounts the repositories that compose each pack now, per pack id
     * @return one change per version, in page order
     */
    private List<ChangeResponse> buildChanges(List<VersionResponse> versions, Map<UUID, List<ReviewResponse>> reviews,
                                              Map<UUID, Integer> repositoryCounts) {
        List<ChangeResponse> changes = new ArrayList<>();
        // Describe every version of the page, in the same order.
        for (VersionResponse version : versions) {
            Integer repositoryCount = repositoryCounts.get(version.packId());
            // A pack missing from the counts reaches no repository.
            if (repositoryCount == null) {
                repositoryCount = 0;
            }
            changes.add(reviewMapper.toChangeResponse(version, reviewAccessHelper.requiredRole(version.executableChange()),
                    reviews.get(version.id()), repositoryCount));
        }
        return changes;
    }

    /**
     * Puts every entry of a page of file history together with its version's reviews.
     *
     * @docType STANDARD
     * @author Kadir Kara
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param entries the history entries of the page
     * @param reviews the reviews per version id, each version of the page with an entry
     * @return one history row per entry, in page order
     */
    private List<FileHistoryResponse> buildHistory(List<FileHistoryEntry> entries, Map<UUID, List<ReviewResponse>> reviews) {
        List<FileHistoryResponse> history = new ArrayList<>();
        // Every entry carries the reviews of its version.
        for (FileHistoryEntry entry : entries) {
            history.add(reviewMapper.toHistoryResponse(entry, reviews.get(entry.versionId())));
        }
        return history;
    }

    /**
     * Whether the version still rests on its owner's current version, which an approval requires.
     * An owner's current version is its one APPROVED version, since an approval or a seed
     * supersedes the one before; an owner without one has no current version.
     */
    private boolean baseIsCurrent(UUID organizationId, Version version) {
        Version base = version.getBaseVersion();
        if (base != null) {
            return base.getStatus() == VersionStatus.APPROVED;
        }
        VersionQueryRequest approved = new VersionQueryRequest();
        approved.setPackId(version.getPackId());
        approved.setStatus(VersionStatus.APPROVED);
        approved.setAmount(1);
        return versionQueryService.getVersions(organizationId, approved).isEmpty();
    }
}
