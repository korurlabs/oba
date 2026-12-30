package com.korur.oba.apps.skills.agentwork.dto.request;

// 1. Framework-level

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

// 3. Java SDK

// 4. Internal
import com.korur.oba.apps.skills.agentwork.constant.AgentRunConstant;

/**
 * The query an agent's session sends before every push: the repository and branch it pushes to and the
 * session that pushes. The query parameters keep these names, because the push hook of the oba CLI sends
 * them. {@link com.korur.oba.apps.skills.agentwork.service.AgentRunQueryService#findPushAllowance} decides on
 * it.
 */
@Getter
@Setter
@NoArgsConstructor
public class AgentPushAllowanceQueryRequest {

    /**
     * Repository the push goes to, as "owner/name" in any case.
     */
    @Schema(description = "Repository the push goes to, as owner/name in any case",
            requiredMode = Schema.RequiredMode.REQUIRED, example = "korurlabs/sandbox")
    @NotBlank(message = AgentRunConstant.REPOSITORY_REQUIRED_MESSAGE)
    @Size(max = AgentRunConstant.MAX_REPOSITORY_LENGTH, message = AgentRunConstant.REPOSITORY_SIZE_MESSAGE)
    private String repository;

    /**
     * Branch the push goes to, at most as long as a pull request's head branch.
     */
    @Schema(description = "Branch the push goes to", requiredMode = Schema.RequiredMode.REQUIRED,
            example = "claude/ops-12")
    @NotBlank(message = AgentRunConstant.BRANCH_REQUIRED_MESSAGE)
    @Size(max = AgentRunConstant.MAX_HEAD_BRANCH_LENGTH, message = AgentRunConstant.BRANCH_SIZE_MESSAGE)
    private String branch;

    /**
     * ID of the session that pushes, so only the session of the run that owns the branch may push it; null when
     * an older oba sent none.
     */
    @Schema(description = "ID of the session that pushes, from CLAUDE_CODE_REMOTE_SESSION_ID; an older oba sends "
            + "none", nullable = true, example = "session_01AbCdEfGhIjKlMnOpQrStUv")
    @Size(max = AgentRunConstant.MAX_SESSION_ID_LENGTH, message = AgentRunConstant.SESSION_ID_SIZE_MESSAGE)
    private String sessionId;
}
