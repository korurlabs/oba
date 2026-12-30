package com.korur.oba.apps.skills.review.helper;

// 1. Framework-level
import org.springframework.stereotype.Component;

// 2. Third-party

// 3. Java SDK
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.skills.review.constant.ReviewConstant;
import com.korur.oba.apps.skills.version.entity.Version;
import com.korur.oba.shrine.organization.enums.OrganizationMemberRole;

/**
 * Who may review a {@link Version}. An ADMIN or OWNER who did not propose it may reject it or
 * comment on it; approving it needs an OWNER when it changes something that runs on a developer's
 * machine (an executable change, flagged at submit), otherwise an ADMIN. The proposer never
 * reviews their own change. The reviewer agent may approve or reject only a change that runs nothing on a
 * developer's machine and that a person with the ADMIN or OWNER role proposed.
 */
@Component
public class ReviewAccessHelper {

    /**
     * The least role that may approve the version, from its executable-change flag.
     *
     * @param executableChange the flag of the version
     * @return {@link OrganizationMemberRole#OWNER} for an executable change, otherwise {@link OrganizationMemberRole#ADMIN}
     */
    public OrganizationMemberRole requiredRole(Boolean executableChange) {
        return Boolean.TRUE.equals(executableChange) ? OrganizationMemberRole.OWNER : OrganizationMemberRole.ADMIN;
    }

    /**
     * Why the user may not review the version, if they may not.
     *
     * @param userId  the reviewer
     * @param role    the reviewer's role in the version's organization
     * @param version the version
     * @param approve true for an approval, false for a rejection or a comment
     * @return {@link ReviewConstant#REASON_PROPOSER} or {@link ReviewConstant#REASON_ROLE}; empty when
     *         the review is allowed
     */
    public Optional<String> refusal(UUID userId, OrganizationMemberRole role, Version version, boolean approve) {
        OrganizationMemberRole minimum = approve ? requiredRole(version.getExecutableChange()) : OrganizationMemberRole.ADMIN;
        if (!role.isAtLeast(minimum)) {
            return Optional.of(ReviewConstant.REASON_ROLE);
        }
        if (userId.equals(version.getProposedBy())) {
            return Optional.of(ReviewConstant.REASON_PROPOSER);
        }
        return Optional.empty();
    }

    /**
     * Why the reviewer agent may not approve or reject the version, if it may not. An agent never approves code that
     * runs on a developer's machine, so an executable change, or one whose flag was never set, waits for an OWNER. It
     * never decides a change an agent proposed, its own included, since an agent would then pass agents' work without
     * a person. And it never stands in for the admin a MEMBER's change still needs: it decides only a change that a
     * person who could approve it proposed.
     *
     * @docType STANDARD
     * @author Kadir Kara
     * @since 2026-12-21
     * @updated 2026-12-21
     * @param reviewerAgentId the reviewer agent's user id
     * @param version         the version
     * @param proposerIsAgent whether the version's proposer is an agent account
     * @param proposerRole    the proposer's role as an active member of the version's organization; null when the
     *                        proposer is no active member there
     * @return {@link ReviewConstant#REASON_EXECUTABLE}, {@link ReviewConstant#REASON_AGENT_PROPOSER} or
     *         {@link ReviewConstant#REASON_PROPOSER_ROLE}, checked in that order; empty when the agent may decide
     */
    public Optional<String> agentRefusal(UUID reviewerAgentId, Version version, boolean proposerIsAgent,
                                         OrganizationMemberRole proposerRole) {
        // Only a change flagged as running nothing may be decided by the agent.
        if (!Boolean.FALSE.equals(version.getExecutableChange())) {
            return Optional.of(ReviewConstant.REASON_EXECUTABLE);
        }
        // An agent's change, the reviewer's own included, waits for a person.
        if (proposerIsAgent || reviewerAgentId.equals(version.getProposedBy())) {
            return Optional.of(ReviewConstant.REASON_AGENT_PROPOSER);
        }
        // A change of a MEMBER, or of someone no longer an active member, still needs an admin.
        if (proposerRole == null || !proposerRole.isAtLeast(OrganizationMemberRole.ADMIN)) {
            return Optional.of(ReviewConstant.REASON_PROPOSER_ROLE);
        }
        return Optional.empty();
    }
}
