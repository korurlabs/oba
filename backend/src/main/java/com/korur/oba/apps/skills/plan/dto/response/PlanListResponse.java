package com.korur.oba.apps.skills.plan.dto.response;

// 1. Framework-level

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;

// 3. Java SDK
import java.time.Instant;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.skills.plan.dto.response.embedded.PlanReferenceResponse;
import com.korur.oba.apps.skills.plan.enums.PlanKind;
import com.korur.oba.apps.skills.plan.enums.PlanReviewState;

/**
 * Purpose:
 * One row of the plans list: the plan with its repository, pack and user by name, and for an agent plan the key
 * and board of its ticket.
 *
 * Bigger picture:
 * Built by {@link com.korur.oba.apps.skills.plan.mapper.PlanMapper#toListResponses}, which reads the tickets through
 * {@link com.korur.oba.shrine.agent.service.AgentTicketReader} for the whole page at once, so the list can link
 * the plan to its ticket and its ticket's runs without a request per row.
 *
 * @docType STANDARD
 * @author Kadir Kara
 * @since 2026-12-20
 * @updated 2026-12-20
 */
@Builder
@Schema(description = "A plan in the plans list")
public record PlanListResponse(
        @Schema(description = "Plan id")
        UUID id,

        @Schema(description = "SPEC or SESSION", example = "SPEC")
        PlanKind kind,

        @Schema(description = "First heading of a spec or Goal line of a session plan", example = "04 Skills plans")
        String title,

        @Schema(description = "Repository-relative path of a spec; null for a session or agent plan", nullable = true, example = "docs/private/plans/skills/04_SKILLS_PLANS.md")
        String path,

        @Schema(description = "Ticket of an agent plan; null for the other kinds", nullable = true, example = "3f2b1c4d-5e6f-4a7b-8c9d-0e1f2a3b4c5d")
        UUID ticketId,

        @Schema(description = "Key of the ticket of an agent plan, also of a ticket deleted since; null for the other "
                + "kinds and when the ticket row was removed", nullable = true, example = "KZN-311")
        String ticketKey,

        @Schema(description = "ID of the board of the ticket of an agent plan; null for the other kinds and when the "
                + "ticket row was removed", nullable = true, example = "5d4c3b2a-1f0e-4d9c-8b7a-6f5e4d3c2b1a")
        UUID ticketBoardId,

        @Schema(description = "The repository")
        PlanReferenceResponse repository,

        @Schema(description = "The pack the spec is about", nullable = true)
        PlanReferenceResponse pack,

        @Schema(description = "The user of the latest version")
        PlanReferenceResponse user,

        @Schema(description = "OPEN, APPROVED or CHANGES_REQUESTED", example = "OPEN")
        PlanReviewState reviewState,

        @Schema(description = "Number of the latest version", example = "2")
        int latestVersionNumber,

        @Schema(description = "Feedback not yet delivered to a session", example = "1")
        int openFeedbackCount,

        @Schema(description = "When the latest version was captured", example = "2026-10-25T09:00:00Z")
        Instant lastChangedAt
) {
}
