package com.korur.oba.apps.skills.agentwork.dto.response;

// 1. Framework-level

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;

// 3. Java SDK

// 4. Internal
import com.korur.oba.apps.skills.agentwork.enums.AgentPushAllowanceReason;

/**
 * Skills' answer to an agent session that asks before a push whether it may push to a branch. The reason
 * tells the managed hook which sentence to show; pushesUsed and maxPushes fill in the sentence on the
 * agent's own pull request, and pushesUsed stays 0 on another agent's, so no agent learns another's count.
 */
@Schema(description = "Whether the calling agent may push to a branch")
public record AgentPushAllowanceResponse(
        @Schema(description = "Whether the push is allowed", example = "true")
        boolean allowed,
        @Schema(description = "Pushes GitHub reported on the caller's open pull request on the branch since it was "
                + "linked; 0 when the branch has no open agent pull request or it is another agent's", example = "3")
        int pushesUsed,
        @Schema(description = "Pushes one agent pull request may get", example = "10")
        int maxPushes,
        @Schema(description = "Why the push is allowed or refused", example = "OWN_PULL_REQUEST")
        AgentPushAllowanceReason reason
) {
}
