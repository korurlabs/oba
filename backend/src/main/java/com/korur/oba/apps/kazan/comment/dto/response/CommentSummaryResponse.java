package com.korur.oba.apps.kazan.comment.dto.response;

// 1. Framework-level

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;

// 3. Java SDK
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.comment.entity.Comment;

/**
 * Response payload for the comment summary of a ticket: how many comments it has, how many
 * are recent, and the newest few to preview.
 */
@Schema(description = "Comment summary of a ticket")
public record CommentSummaryResponse(

        // Ticket the summary is about.
        @Schema(description = "Ticket id", nullable = false, example = "3f0c2a8e-5b1d-4c7e-9a2f-6d8b1e4c7a90")
        UUID ticketId,

        // Key of the ticket, as shown on the board.
        @Schema(description = "Ticket key", nullable = false, example = "ACME-218")
        String ticketKey,

        // Number of comments on the ticket.
        @Schema(description = "Total number of comments", nullable = false, example = "12")
        int totalComments,

        // Number of comments written in the last days.
        @Schema(description = "Number of comments written in the last days", nullable = false, example = "3")
        long recentComments,

        // How many days count as recent.
        @Schema(description = "Days that count as recent", nullable = false, example = "7")
        int days,

        // Newest comments on the ticket, oldest of them first.
        @Schema(description = "Newest comments, oldest first", nullable = false)
        List<Comment> latestComments
) {
}
