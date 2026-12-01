package com.korur.oba.apps.kazan.agentrun.dto.request;

// 1. Framework-level

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

// 3. Java SDK
import java.util.List;

// 4. Internal
import com.korur.oba.apps.kazan.agentrun.constant.AgentPullRequestConstant;

/**
 * Request payload of a person's "Send review to agent": the counting comments of the ticket's open pull
 * request that the person kept selected in the agent panel, and the head of the held run the send dialog
 * showed, if any.
 */
@Schema(description = "Agent review send request")
public record AgentReviewSendRequest(

        @Schema(description = "GitHub IDs of the counting comments to send, as the agent panel lists them; "
                + "1 to 100 entries", requiredMode = Schema.RequiredMode.REQUIRED, example = "[1873625419, 2210458812]")
        @NotEmpty(message = "At least one comment id is required")
        @Size(max = AgentPullRequestConstant.MAX_SENT_REVIEW_COMMENTS,
                message = "At most 100 comment ids are allowed")
        List<@NotNull(message = "A comment id is required") Long> commentIds,

        @Schema(description = "The pull request's heldHeadSha as the agent panel showed it, sent when the send "
                + "dialog showed a held run and its agent configuration paths. A send releases a held run only "
                + "when this names the head the run is held on; without a held run it is ignored",
                nullable = true, example = "4f2a9c1e8b7d6a5f4e3d2c1b0a9f8e7d6c5b4a39")
        @Pattern(regexp = AgentPullRequestConstant.HEAD_SHA_REGEX,
                message = "The held head must be a full commit SHA of 40 hexadecimal characters")
        String heldHeadSha
) {
}
