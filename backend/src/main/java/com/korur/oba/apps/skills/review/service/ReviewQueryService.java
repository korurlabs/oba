package com.korur.oba.apps.skills.review.service;

// 1. Framework-level
import org.springframework.data.domain.Page;

// 2. Third-party

// 3. Java SDK
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.dojo.dto.QueryRequest;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.apps.skills.review.dto.request.ChangeQueryRequest;
import com.korur.oba.apps.skills.review.dto.response.AgentChangeReviewResponse;
import com.korur.oba.apps.skills.review.dto.response.ChangeDetailResponse;
import com.korur.oba.apps.skills.review.dto.response.ChangeResponse;
import com.korur.oba.apps.skills.review.dto.response.FileHistoryResponse;
import com.korur.oba.apps.skills.version.dto.request.VersionQueryRequest;
import com.korur.oba.apps.skills.version.dto.response.VersionResponse;
import com.korur.oba.apps.skills.version.entity.Version;

/**
 * The changes of an organization: every version with its status, source, proposer and
 * {@link com.korur.oba.apps.skills.review.entity.Review}s, for the Changes page and its review
 * screen. Versions are read through {@link com.korur.oba.apps.skills.version.service.VersionQueryService}
 * and the rules an approval would check through
 * {@link com.korur.oba.apps.skills.release.service.ReleaseQueryService}.
 *
 * Called by {@link com.korur.oba.apps.skills.review.controller.ReviewController}, and for the reviewer agent by
 * {@link com.korur.oba.apps.skills.review.controller.AgentChangeReviewController} and
 * {@link com.korur.oba.apps.skills.agentwork.listener.AgentChangeSubmittedListener}.
 */
public interface ReviewQueryService {

    /**
     * Lists the versions of the organization, most recently changed first.
     *
     * @param organizationId the organization of the request
     * @param request        paging, and the optional status, pack filters
     * @return a page of changes, each with its reviews
     */
    Page<ChangeResponse> getChanges(UUID organizationId, ChangeQueryRequest request);

    /**
     * Purpose:
     * Lists the versions of the organization as
     * {@link com.korur.oba.apps.skills.version.service.VersionQueryService#getVersions(UUID,
     * VersionQueryRequest)} does, each approved version with the person who approved it, which only its
     * APPROVE review records. The approvals and their reviewers' names are read once for the whole page.
     *
     * Bigger picture:
     * The versions list endpoint calls it: the list belongs to the version domain, but the approver lives
     * in the reviews, and reading it here keeps the version domain free of reviews. Each copy is built by
     * {@link com.korur.oba.apps.skills.review.mapper.ReviewMapper#toApprovedVersion}.
     *
     * @docType STANDARD
     * @author Kadir Kara
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param organizationId the organization of the request
     * @param request        the paging and the filters
     * @return one page of versions, newest number first
     */
    Page<VersionResponse> getVersionsWithApprovers(UUID organizationId, VersionQueryRequest request);

    /**
     * Reads one change for its review screen: for a version in review, the rules an approval
     * would refuse it for now, and whether the caller may approve, reject or comment. For a draft
     * the caller proposed, the rules a submit would refuse it for, so the proposer sees them before
     * submitting; another member's draft carries none, since only its proposer can act on them.
     *
     * @param user           the caller
     * @param organizationId the organization of the request
     * @param versionId      the version
     * @return the change
     * @throws com.korur.oba.dojo.exception.internal.business.NotFoundException SKL_NF_001 for an
     *         unknown version or one of another organization
     */
    ChangeDetailResponse getChange(User user, UUID organizationId, UUID versionId);

    /**
     * The history of one file of a pack with the reviews of each version, for the
     * version menu and the history panel of a document. Which versions are read, and how a page
     * is cut, is {@link com.korur.oba.apps.skills.version.service.VersionQueryService#getFileHistory}.
     *
     * @param user           the caller, whose own drafts are included
     * @param organizationId the organization of the request
     * @param versionId      any version of the pack
     * @param path           the path of the file relative to the repository root
     * @param page           the paging over the owner's versions
     * @return one page of versions that changed the file, newest number first, each with its
     *         reviews oldest first
     * @throws com.korur.oba.dojo.exception.internal.business.NotFoundException SKL_NF_001 for an
     *         unknown version or one of another organization
     */
    Page<FileHistoryResponse> getFileHistory(User user, UUID organizationId, UUID versionId, String path, QueryRequest page);

    /**
     * Purpose:
     * Reads a config change in review for the reviewer agent's decision: the version with its proposer, the name of
     * its pack, the rules an approval would refuse it for now, and every file it changes against its base.
     *
     * Bigger picture:
     * The reviewer agent's session calls it after the review fire, through
     * {@link com.korur.oba.apps.skills.review.controller.AgentChangeReviewController}. It serves only the configured
     * reviewer agent, only a version of the agent's own organization that waits for a review, and only a change the
     * agent may decide, so the agent never reads a change it would have to leave to a person.
     *
     * @docType STANDARD
     * @author Kadir Kara
     * @since 2026-12-21
     * @updated 2026-12-21
     * @param reviewer  the caller, which must be the reviewer agent
     * @param versionId the version
     * @return the change for the reviewer agent
     * @throws com.korur.oba.dojo.exception.internal.auth.ForbiddenException SKL_AGW_045 when the caller is not the
     *         reviewer agent; SKL_CFG_004 with reason EXECUTABLE, AGENT_PROPOSER or PROPOSER_ROLE when the agent may
     *         not decide the change
     * @throws com.korur.oba.dojo.exception.internal.business.NotFoundException SKL_NF_001 for an unknown version or
     *         one of another organization
     * @throws com.korur.oba.dojo.exception.internal.business.ConflictException SKL_CFG_017 when the version is not
     *         in review
     */
    AgentChangeReviewResponse getAgentChangeReview(User reviewer, UUID versionId);

    /**
     * Purpose:
     * Tells why the reviewer agent may not decide a version, if it may not: the change runs something on a
     * developer's machine, an agent proposed it, or its proposer is no ADMIN or OWNER of the version's organization.
     *
     * Bigger picture:
     * The one place that reads the proposer's kind and role for
     * {@link com.korur.oba.apps.skills.review.helper.ReviewAccessHelper#agentRefusal}, so the review fire, the agent's
     * read and the agent's decision apply the same rule. The kind is read through
     * {@link com.korur.oba.apps.skills.identity.service.SkillsUserQueryService#getKinds} and the role through
     * {@link com.korur.oba.shrine.organization.service.OrganizationMemberQueryService#findMember}; a disabled or
     * removed member has no role here.
     *
     * @docType STANDARD
     * @author Kadir Kara
     * @since 2026-12-21
     * @updated 2026-12-21
     * @param organizationId  the organization of the version
     * @param version         the version
     * @param reviewerAgentId the reviewer agent's user id
     * @return EXECUTABLE, AGENT_PROPOSER or PROPOSER_ROLE; empty when the agent may decide the version
     */
    Optional<String> findAgentRefusal(UUID organizationId, Version version, UUID reviewerAgentId);
}
