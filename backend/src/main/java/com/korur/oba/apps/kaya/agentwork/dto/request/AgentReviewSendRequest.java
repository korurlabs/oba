package com.korur.oba.apps.kaya.agentwork.dto.request;

// 1. Framework-level

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

// 3. Java SDK
import java.util.List;

// 4. Internal
import com.korur.oba.apps.kaya.agentwork.constant.AgentPullRequestConstant;

/**
 * Request payload of a person's "Send review to agent": the counting comments of the ticket's open pull
 * request that the person kept selected in the ticket's runs in Kaya, each named by its kind and GitHub ID, and the
 * head of the held run the send dialog showed, if any.
 */
@Schema(description = "Agent review send request")
public record AgentReviewSendRequest(

        @Schema(description = "The counting comments to send, each named by its kind and GitHub ID as the read of "
                + "the ticket's agent work lists it; 1 to 100 entries. A comment named twice is sent once",
                requiredMode = Schema.RequiredMode.REQUIRED)
        @NotEmpty(message = "At least one comment is required")
        @Size(max = AgentPullRequestConstant.MAX_SENT_REVIEW_COMMENTS,
                message = "At most 100 comments are allowed")
        List<@Valid @NotNull(message = "A comment is required") AgentReviewSendCommentRequest> comments,

        @Schema(description = "The pull request's heldHeadSha as the ticket's runs in Kaya showed it, sent when "
                + "the send dialog showed a held run and its agent configuration paths. A send releases a held "
                + "run only when this names the head the run is held on; without a held run it is ignored",
                nullable = true, example = "4f2a9c1e8b7d6a5f4e3d2c1b0a9f8e7d6c5b4a39")
        @Pattern(regexp = AgentPullRequestConstant.HEAD_SHA_REGEX,
                message = "The held head must be a full commit SHA of 40 hexadecimal characters")
        String heldHeadSha
) {
}
