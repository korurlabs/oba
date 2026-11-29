package com.korur.oba.connect.github.dto.response;

// 1. Framework-level

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;

// 3. Java SDK

// 4. Internal

/**
 * Outcome of one GitHub webhook delivery.
 */
@Schema(description = "GitHub webhook response")
public record GithubWebhookResponse(
        // GitHub's X-GitHub-Event value, as received.
        @Schema(description = "The delivery's event", nullable = true)
        String event,
        // False for an event the App does not act on, and for a delivery of another installation.
        @Schema(description = "Whether the delivery raised an event", nullable = false)
        boolean published
) {
}
