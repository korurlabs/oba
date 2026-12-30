package com.korur.oba.apps.skills.plan.dto.response;

// 1. Framework-level

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;

// 3. Java SDK
import java.time.Instant;
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.skills.agentwork.dto.response.AgentChatInputRef;
import com.korur.oba.apps.skills.plan.dto.response.embedded.PlanHandoffResponse;
import com.korur.oba.apps.skills.plan.dto.response.embedded.PlanReferenceResponse;
import com.korur.oba.apps.skills.plan.dto.response.embedded.PlanSessionResponse;
import com.korur.oba.apps.skills.plan.dto.response.embedded.PlanVersionSummaryResponse;
import com.korur.oba.apps.skills.plan.enums.PlanKind;
import com.korur.oba.apps.skills.plan.enums.PlanReviewState;

@Builder
@Schema(description = "A plan with its versions, feedback and the handoffs of its feature")
public record PlanDetailResponse(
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
        Instant lastChangedAt,

        @Schema(description = "The handoffs/{feature}/ directory of the spec's planning handoff", nullable = true, example = "skills-plans")
        String feature,

        @Schema(description = "The session that wrote the latest version; null when it was deleted, and null when the "
                + "session is not yours to read", nullable = true)
        PlanSessionResponse latestSession,

        @Schema(description = "Every version, oldest first")
        List<PlanVersionSummaryResponse> versions,

        @Schema(description = "Every feedback, in the order it was given")
        List<PlanFeedbackResponse> feedback,

        @Schema(description = "The newest snapshot of each handoff of the feature, by path, among the sessions you may "
                + "read; empty without a feature")
        List<PlanHandoffResponse> handoffs,

        @Schema(description = "Path below handoffs/ of the planning handoff that names this spec; null when no session "
                + "you may read captured it", nullable = true, example = "skills-plans/planning.md")
        String planningHandoffPath,

        @Schema(description = "Whether the signed-in user may approve: the plan's user, an ADMIN or an OWNER", example = "true")
        boolean canApprove,

        @Schema(description = "What people asked of the agent about the ticket of an agent plan in Updates, the input its "
                + "next plan run reads: newest 20 of people who are still active members, oldest first; empty for the "
                + "other kinds")
        List<AgentChatInputRef> chatInputs
) {
}
