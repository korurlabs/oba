package com.korur.oba.apps.skills.agentwork.dto.response;

// 1. Framework-level

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;

// 3. Java SDK
import java.time.Instant;

// 4. Internal

/**
 * What a person asked of the agent about a ticket in its thread in the Updates channel, as a plan run's brief
 * and the ticket's plan in Skills show it: who asked, the words, and when.
 */
@Builder
@Schema(description = "Chat input a person gave the agent about a ticket")
public record AgentChatInputRef(
        @Schema(description = "Display name of the person who gave the input", example = "Ada Lovelace")
        String authorName,
        @Schema(description = "What the person wrote", example = "Use the existing BillingHelper.")
        String text,
        @Schema(description = "When the input was given", example = "2026-12-09T09:15:00Z")
        Instant givenAt
) {
}
