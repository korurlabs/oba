package com.korur.oba.apps.kazan.agentrun.dto.request;

// 1. Framework-level

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

// 3. Java SDK
import java.util.List;

// 4. Internal
import com.korur.oba.apps.kazan.agentrun.constant.AgentPullRequestConstant;

/**
 * Request payload of a person's "Send review to agent": the counting comments of the ticket's open pull
 * request that the person kept selected in the agent panel.
 */
@Schema(description = "Agent review send request")
public record AgentReviewSendRequest(

        @Schema(description = "GitHub IDs of the counting comments to send, as the agent panel lists them; "
                + "1 to 100 entries", requiredMode = Schema.RequiredMode.REQUIRED, example = "[1873625419, 2210458812]")
        @NotEmpty(message = "At least one comment id is required")
        @Size(max = AgentPullRequestConstant.MAX_SENT_REVIEW_COMMENTS,
                message = "At most 100 comment ids are allowed")
        List<@NotNull(message = "A comment id is required") Long> commentIds
) {
}
