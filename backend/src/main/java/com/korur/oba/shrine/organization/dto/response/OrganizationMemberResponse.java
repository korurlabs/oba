package com.korur.oba.shrine.organization.dto.response;

// 1. Framework-level

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;

// 3. Java SDK
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.shrine.identity.enums.AgentFlow;
import com.korur.oba.shrine.identity.enums.AgentProvider;
import com.korur.oba.shrine.identity.enums.AgentRole;
import com.korur.oba.shrine.identity.enums.UserKind;
import com.korur.oba.shrine.organization.enums.OrganizationMemberPosition;
import com.korur.oba.shrine.organization.enums.OrganizationMemberRole;
import com.korur.oba.shrine.organization.enums.OrganizationMemberStatus;

/**
 * Response payload describing an organization member.
 */
@Schema(description = "Organization member response")
public record OrganizationMemberResponse(

        // Unique membership identifier.
        @Schema(description = "Organization member id", nullable = false)
        UUID id,

        // User identifier for the member.
        @Schema(description = "User id", nullable = false)
        UUID userId,

        // Email address of the user.
        @Schema(description = "User email", nullable = false)
        String email,

        // First name of the user (from profile).
        @Schema(description = "User first name")
        String firstName,

        // Last name of the user (from profile).
        @Schema(description = "User last name")
        String lastName,

        // Role assigned within the organization.
        @Schema(description = "Member role", nullable = false)
        OrganizationMemberRole role,

        // Membership status within the organization.
        @Schema(description = "Member status", nullable = false)
        OrganizationMemberStatus status,

        // Whether the member is a person or an agent.
        @Schema(description = "User kind", nullable = false, example = "HUMAN")
        UserKind kind,

        // The job an agent is registered for; null for a person.
        @Schema(description = "Agent role; null for a person", nullable = true)
        AgentRole agentRole,

        // Who runs an agent; null for a person.
        @Schema(description = "Agent flow; null for a person", nullable = true)
        AgentFlow agentFlow,

        // The vendor behind an agent; null for a person.
        @Schema(description = "Agent provider; null for a person", nullable = true)
        AgentProvider agentProvider,

        // The person's GitHub login in this organization, set by its administrator; null while unset and
        // always null for an agent.
        @Schema(description = "GitHub login in this organization; null while unset and for an agent", nullable = true,
                example = "octocat")
        String githubLogin,

        // The positions the person holds in this organization, set by its administrator, in the order the fixed
        // list declares them; empty while none is set.
        @Schema(description = "Positions in this organization, in the order of the position list; empty while none "
                + "is set", nullable = false, example = "[\"CISO\", \"DPO\"]")
        List<OrganizationMemberPosition> positions
) {
}
