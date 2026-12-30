package com.korur.oba.apps.kazan.ticket.dto.response;

// 1. Framework-level

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;

// 3. Java SDK
import java.time.Instant;
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceRequirementControlResponse;
import com.korur.oba.apps.kazan.label.dto.response.LabelResponse;
import com.korur.oba.apps.kazan.project.dto.response.ProjectListResponse;
import com.korur.oba.apps.kazan.ticket.enums.MissionRank;
import com.korur.oba.apps.kazan.vulnerability.dto.response.VulnerabilitySummaryResponse;
import com.korur.oba.apps.kazan.ticket.enums.TicketPriority;
import com.korur.oba.apps.kazan.ticket.enums.TicketStatus;
import com.korur.oba.apps.kazan.ticket.enums.TicketType;

/**
 * Response payload for a detailed ticket view.
 */
@Builder
@Schema(description = "Ticket detail response")
public record TicketDetailResponse(

        // Unique ticket identifier.
        @Schema(description = "Ticket id", nullable = false)
        UUID id,

        // Ticket creation timestamp.
        @Schema(description = "Created at", nullable = false)
        Instant createdAt,

        // Ticket update timestamp.
        @Schema(description = "Updated at", nullable = false)
        Instant updatedAt,

        // Ticket title shown in UI.
        @Schema(description = "Ticket title", nullable = false)
        String title,

        // Detailed description of the ticket.
        @Schema(description = "Ticket description", nullable = true)
        String description,

        // Unique ticket key combining board prefix and number (e.g., "PROJ-123").
        @Schema(description = "Ticket key", nullable = false)
        String key,

        // Display order position within the sprint or backlog.
        @Schema(description = "Display order", nullable = false)
        int displayOrder,

        // Ticket type classification.
        @Schema(description = "Ticket type", nullable = false)
        TicketType type,

        // Current ticket status.
        @Schema(description = "Ticket status", nullable = false)
        TicketStatus status,

        // Ticket priority level.
        @Schema(description = "Ticket priority", nullable = false)
        TicketPriority priority,

        // Mission rank for prioritization within a mission.
        @Schema(description = "Mission rank", nullable = false)
        MissionRank missionRank,
        
        // Completion percentage of the ticket.
        @Schema(description = "Completion percentage", nullable = false)
        int percentage,

        // Weight used for prioritization.
        @Schema(description = "Weight", nullable = true)
        Integer weight,

        // Due date of the ticket.
        @Schema(description = "Due date", nullable = true)
        Instant dueDate,

        // Root cause analysis for this ticket.
        @Schema(description = "RCA", nullable = true)
        String rca,

        // Lessons learned from this ticket.
        @Schema(description = "Lessons learned", nullable = true)
        String lessonsLearned,

        // Playbook an INCIDENT ticket is worked by; null on another type or without one.
        @Schema(description = "Id of the playbook an INCIDENT ticket is worked by; null on another type or "
                + "without one", nullable = true, example = "7b2c3d4e-5f6a-4b7c-9d8e-0f1a2b3c4d5e")
        UUID playbookId,

        // Key of the incident's playbook; null when there is none or it was deleted.
        @Schema(description = "Key of the incident's playbook; null when there is none or it was deleted",
                nullable = true, example = "KPBK-02")
        String playbookKey,

        // Title of the incident's playbook; null when there is none or it was deleted.
        @Schema(description = "Title of the incident's playbook; null when there is none or it was deleted",
                nullable = true, example = "Ransomware response")
        String playbookTitle,

        // User who created the ticket; null when a system actor created it.
        @Schema(description = "Created by", nullable = true)
        TicketCreatedByResponse createdBy,

        // System actor that created the ticket; null when a user created it.
        @Schema(description = "Created by system actor", nullable = true)
        TicketCreatedBySystemActorResponse createdBySystemActor,

        // List of users assigned to this ticket.
        @Schema(description = "Assignees", nullable = true)
        List<TicketAssigneeResponse> assignees,

        // List of users set as reviewers.
        @Schema(description = "Reviewers", nullable = true)
        List<TicketReviewerResponse> reviewers,

        // Project the ticket belongs to.
        @Schema(description = "Project", nullable = true)
        ProjectListResponse project,

        // Milestone the ticket counts towards.
        @Schema(description = "Milestone", nullable = true)
        TicketMilestoneResponse milestone,

        // Control the ticket implements; null without a link, once the control is deleted, or for a reader
        // who may not see compliance data, such as a guest.
        @Schema(description = "Control the ticket implements; null without a link, when the control is deleted, "
                + "or for a guest, who may not see compliance data", nullable = true)
        ComplianceRequirementControlResponse control,

        // Vulnerability the ticket fixes; null without a link, once the vulnerability is deleted, or for a reader
        // who may not see vulnerabilities, such as a guest.
        @Schema(description = "Vulnerability the ticket fixes; null without a link, when the vulnerability is "
                + "deleted, or for a guest, who may not see vulnerabilities", nullable = true)
        VulnerabilitySummaryResponse vulnerability,

        // Board the ticket belongs to.
        @Schema(description = "Board", nullable = true)
        TicketBoardResponse board,

        // Parent ticket id of the ticket
        @Schema(description = "Parent ticket id", nullable = true)
        UUID parentTicketId,

        // List of sub-tickets.
        @Schema(description = "Sub tickets", nullable = true)
        List<TicketListResponse> subTickets,

        // List of labels attached to this ticket.
        @Schema(description = "Labels", nullable = true)
        List<LabelResponse> labels,

        // Sprint the ticket belongs to. Exactly one of sprint / backlog is set.
        @Schema(description = "Sprint", nullable = true)
        TicketSprintResponse sprint,

        // Backlog the ticket belongs to. Exactly one of sprint / backlog is set.
        @Schema(description = "Backlog", nullable = true)
        TicketBacklogResponse backlog,

        // Drill details of a DRILL ticket; null on every other type.
        @Schema(description = "Drill details; null unless the type is DRILL", nullable = true)
        TicketDrillResponse drill,

        // Expiration details of an EXPIRATION ticket; null on every other type.
        @Schema(description = "Expiration details; null unless the type is EXPIRATION", nullable = true)
        TicketExpirationResponse expiration,

        // Whether agents ever ran on the ticket, so it links to its runs in Skills after its agents are unassigned.
        @Schema(description = "True when an agent run of any kind or state was ever stored for the ticket",
                example = "false")
        boolean hasAgentRuns,

        // The version a full update sends back, so a change saved meanwhile is refused instead of overwritten.
        @Schema(description = "Ticket version; a full update sends it back", requiredMode = Schema.RequiredMode.REQUIRED,
                example = "3")
        long version
) {
}
