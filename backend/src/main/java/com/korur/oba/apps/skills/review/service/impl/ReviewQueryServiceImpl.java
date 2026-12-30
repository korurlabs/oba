package com.korur.oba.apps.skills.review.service.impl;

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
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.dojo.dto.QueryRequest;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.identity.enums.UserKind;
import com.korur.oba.shrine.organization.entity.OrganizationMember;
import com.korur.oba.shrine.organization.enums.OrganizationMemberRole;
import com.korur.oba.shrine.organization.enums.OrganizationMemberStatus;
import com.korur.oba.shrine.organization.service.OrganizationMemberQueryService;
import com.korur.oba.apps.skills.agentwork.validator.AgentReviewValidator;
import com.korur.oba.apps.skills.identity.service.SkillsUserQueryService;
import com.korur.oba.apps.skills.identity.service.OrganizationAccessQueryService;
import com.korur.oba.apps.skills.pack.entity.Pack;
import com.korur.oba.apps.skills.pack.service.PackQueryService;
import com.korur.oba.apps.skills.release.service.ReleaseQueryService;
import com.korur.oba.apps.skills.review.constant.service.ReviewServiceLogConstant;
import com.korur.oba.apps.skills.review.dto.request.ChangeQueryRequest;
import com.korur.oba.apps.skills.review.dto.response.AgentChangeReviewResponse;
import com.korur.oba.apps.skills.review.dto.response.ChangeDetailResponse;
import com.korur.oba.apps.skills.review.dto.response.ChangeResponse;
import com.korur.oba.apps.skills.review.dto.response.FileHistoryResponse;
import com.korur.oba.apps.skills.review.dto.response.ReviewResponse;
import com.korur.oba.apps.skills.review.entity.Review;
import com.korur.oba.apps.skills.review.enums.ReviewDecision;
import com.korur.oba.apps.skills.review.helper.ReviewAccessHelper;
import com.korur.oba.apps.skills.review.mapper.ReviewMapper;
import com.korur.oba.apps.skills.review.repository.ReviewRepository;
import com.korur.oba.apps.skills.review.service.ReviewQueryService;
import com.korur.oba.apps.skills.review.validator.ReviewValidator;
import com.korur.oba.apps.skills.validation.dto.embedded.Violation;
import com.korur.oba.apps.skills.version.dto.embedded.FileHistoryEntry;
import com.korur.oba.apps.skills.version.dto.request.VersionQueryRequest;
import com.korur.oba.apps.skills.version.dto.response.FileDiffResponse;
import com.korur.oba.apps.skills.version.dto.response.VersionResponse;
import com.korur.oba.apps.skills.version.entity.Version;
import com.korur.oba.apps.skills.version.enums.VersionStatus;
import com.korur.oba.apps.skills.version.service.VersionQueryService;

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
    private final VersionQueryService versionQueryService;
    private final ReleaseQueryService releaseQueryService;
    private final ReviewRepository reviewRepository;
    private final ReviewAccessHelper reviewAccessHelper;
    private final ReviewMapper reviewMapper;
    private final LoggingService loggingService;
    private final SkillsUserQueryService skillsUserQueryService;
    private final OrganizationMemberQueryService organizationMemberQueryService;
    private final PackQueryService packQueryService;
    private final AgentReviewValidator agentReviewValidator;
    private final ReviewValidator reviewValidator;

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
        // Each change: the version, the role its approval needs, its reviews and how many repositories its
        // pack reaches, which the mapper counts once for all the packs of the page.
        List<ChangeResponse> changes = reviewMapper.toChangeResponses(organizationId, versionsWithApprovers,
                reviewResponses);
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
        // The version with its proposer's name, its base number and, once approved, its approver.
        VersionResponse response = buildVersionsWithApprovers(
                List.of(versionQueryService.getVersionResponse(organizationId, version)), reviewResponses).getFirst();
        if (version.getStatus() == VersionStatus.DRAFT && user.getId().equals(version.getProposedBy())) {
            // A submit checks the same compositions, so the proposer sees what it would refuse.
            List<Violation> violations = releaseQueryService.validateVersion(organizationId, version);
            return reviewMapper.toDetailResponse(organizationId, response, reviews, violations, false, false);
        }
        if (version.getStatus() != VersionStatus.IN_REVIEW) {
            return reviewMapper.toDetailResponse(organizationId, response, reviews, null, false, false);
        }

        List<Violation> violations = releaseQueryService.validateVersion(organizationId, version);
        boolean canApprove = baseIsCurrent(organizationId, version) && violations.isEmpty()
                && reviewAccessHelper.refusal(user.getId(), role, version, true).isEmpty();
        boolean canReview = reviewAccessHelper.refusal(user.getId(), role, version, false).isEmpty();
        return reviewMapper.toDetailResponse(organizationId, response, reviews, violations, canApprove, canReview);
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

    @Override
    public AgentChangeReviewResponse getAgentChangeReview(User reviewer, UUID versionId) {
        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, ReviewServiceLogConstant.AGENT_READING_CHANGE,
                reviewer.getId(), versionId);
        // Only the configured reviewer agent reads a change for its decision; any other caller is refused before the
        // version is read, so it learns nothing of the change.
        agentReviewValidator.ensureReviewerAgent(reviewer);
        // The reviewer agent acts in its own organization, the one its machine token belongs to.
        UUID organizationId = reviewer.getAgentDetail().getOrganizationId();
        // The version, which another organization's id does not find.
        Version version = versionQueryService.getEntityById(organizationId, versionId);
        // Only a version that waits for a review takes a decision.
        reviewValidator.ensureInReview(reviewer.getId(), version);
        // The agent never approves code that runs on a developer's machine, never decides an agent's change and never
        // stands in for the admin a MEMBER's change needs, so such a change is not served to it.
        Optional<String> refusal = findAgentRefusal(organizationId, version, reviewer.getId());
        reviewValidator.ensureAgentAllowed(reviewer.getId(), version, refusal);
        // The rules an approval would refuse the version for now, as a person's review screen shows them.
        List<Violation> violations = releaseQueryService.validateVersion(organizationId, version);
        // Every file the version changes against its base, with a unified diff.
        List<FileDiffResponse> files = versionQueryService.getDiff(organizationId, versionId, null, null);
        // The version with its proposer's name.
        VersionResponse versionResponse = versionQueryService.getVersionResponse(organizationId, version);
        // The pack the version changes, named for the agent's session.
        Pack pack = packQueryService.getEntityById(organizationId, version.getPackId());
        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, ReviewServiceLogConstant.AGENT_CHANGE_READ,
                reviewer.getId(), versionId, organizationId, violations.size(), files.size());
        return reviewMapper.toAgentChangeReviewResponse(versionResponse, pack.getName(), violations, files);
    }

    @Override
    public Optional<String> findAgentRefusal(UUID organizationId, Version version, UUID reviewerAgentId) {
        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, ReviewServiceLogConstant.FINDING_AGENT_REFUSAL,
                reviewerAgentId, version.getId(), organizationId);
        // Whether an agent account proposed the version; an agent's change always waits for a person.
        boolean proposerIsAgent = isAgentProposer(organizationId, version);
        // The proposer's role as an active member here; only an ADMIN's or OWNER's change may be decided by the agent.
        OrganizationMemberRole proposerRole = findProposerRole(organizationId, version);
        // Apply the rule that says which changes the agent may decide.
        Optional<String> refusal = reviewAccessHelper.agentRefusal(reviewerAgentId, version, proposerIsAgent, proposerRole);
        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, ReviewServiceLogConstant.AGENT_REFUSAL_FOUND,
                reviewerAgentId, version.getId(), proposerIsAgent, proposerRole, refusal);
        return refusal;
    }

    /**
     * Purpose:
     * Tells whether an agent account proposed the version, deleted agents included.
     *
     * Bigger picture:
     * A step of {@link #findAgentRefusal}: the reviewer agent never decides an agent's change, so an agent's work
     * never passes without a person. A version with no proposer, or one whose proposer the organization does not
     * know, is not an agent's change here; its proposer has no role either, so it is refused for the role.
     *
     * @docType STANDARD
     * @author Kadir Kara
     * @since 2026-12-21
     * @updated 2026-12-21
     * @param organizationId the organization of the version
     * @param version        the version
     * @return true when the proposer is an agent
     */
    private boolean isAgentProposer(UUID organizationId, Version version) {
        UUID proposerId = version.getProposedBy();
        // A version with no recorded proposer names no agent.
        if (proposerId == null) {
            return false;
        }
        Map<UUID, UserKind> kinds = skillsUserQueryService.getKinds(organizationId, List.of(proposerId));
        return kinds.get(proposerId) == UserKind.AGENT;
    }

    /**
     * Purpose:
     * Finds the proposer's role as an active member of the version's organization.
     *
     * Bigger picture:
     * A step of {@link #findAgentRefusal}: the reviewer agent decides only a change that a person who could approve
     * it proposed. A removed member is not found, and a disabled member's change waits for a person like a MEMBER's.
     *
     * @docType STANDARD
     * @author Kadir Kara
     * @since 2026-12-21
     * @updated 2026-12-21
     * @param organizationId the organization of the version
     * @param version        the version
     * @return the proposer's role; null when the proposer is no active member
     */
    private OrganizationMemberRole findProposerRole(UUID organizationId, Version version) {
        UUID proposerId = version.getProposedBy();
        // A version with no recorded proposer has no proposer role.
        if (proposerId == null) {
            return null;
        }
        Optional<OrganizationMember> member = organizationMemberQueryService.findMember(organizationId, proposerId);
        // A removed or disabled member acts with no role here.
        if (member.isEmpty() || member.get().getStatus() != OrganizationMemberStatus.ACTIVE) {
            return null;
        }
        return member.get().getRole();
    }

    /**
     * Purpose:
     * Picks the ids of the versions of a page, in page order.
     *
     * Bigger picture:
     * The first step of {@link #getChanges} and {@link #getVersionsWithApprovers}: the ids it picks go to
     * {@link #findReviewResponses}, so the reviews of the page are read in one query.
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
     * Purpose:
     * Picks the ids of the versions of a page of file history, in page order.
     *
     * Bigger picture:
     * The first step of {@link #getFileHistory}: the ids it picks go to {@link #findReviewResponses}, so
     * the reviews of the page are read in one query.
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
     * Purpose:
     * Reads every review of a page of versions in one query, maps them with their reviewers' names,
     * which {@link ReviewMapper} reads in one lookup, and files the reviews by version, so a page
     * costs the same two reads at any size.
     *
     * Bigger picture:
     * Shared by {@link #getChanges}, {@link #getVersionsWithApprovers}, {@link #getChange} and
     * {@link #getFileHistory}, so all four read and name the reviews the same way.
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
        // The reviews with their reviewers' names, which the mapper reads in one lookup for all of them.
        List<ReviewResponse> responses = reviewMapper.toResponses(organizationId, reviews);
        // File each review under its version, keeping the oldest-first order of the query.
        for (ReviewResponse response : responses) {
            reviewResponses.get(response.versionId()).add(response);
        }
        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, ReviewServiceLogConstant.REVIEWS_READ, reviews.size(),
                pageVersions.size());
        return reviewResponses;
    }

    /**
     * Purpose:
     * Adds to every approved version the reviewer of its APPROVE review. Reviews come oldest
     * first, so the last approval is the one that counts; a version is approved at most once.
     *
     * Bigger picture:
     * Shared by {@link #getChanges}, {@link #getVersionsWithApprovers} and {@link #getChange}, so a
     * version names the same approver in the list and when it is opened. The copy itself is built by
     * {@link com.korur.oba.apps.skills.review.mapper.ReviewMapper#toApprovedVersion}, since a service
     * builds no response.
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
                versionsWithApprovers.add(reviewMapper.toApprovedVersion(version, approval));
            }
        }
        return versionsWithApprovers;
    }

    /**
     * Purpose:
     * Puts every entry of a page of file history together with its version's reviews.
     *
     * Bigger picture:
     * The last step of {@link #getFileHistory}, after the reviews of the whole page are read; each row is
     * built by {@link com.korur.oba.apps.skills.review.mapper.ReviewMapper#toHistoryResponse}.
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
