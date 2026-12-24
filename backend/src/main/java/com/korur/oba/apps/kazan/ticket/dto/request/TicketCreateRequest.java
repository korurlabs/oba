package com.korur.oba.apps.kazan.ticket.dto.request;

// 1. Framework-level

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

// 3. Java SDK
import java.time.Instant;
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.ticket.constant.TicketConstant;
import com.korur.oba.apps.kazan.ticket.enums.MissionRank;
import com.korur.oba.apps.kazan.ticket.enums.TicketPriority;
import com.korur.oba.apps.kazan.ticket.enums.TicketStatus;
import com.korur.oba.apps.kazan.ticket.enums.TicketType;
import com.korur.oba.dojo.constant.CommonConstant;

/**
 * Request payload used to create a new ticket.
 */
@Schema(description = "Ticket create request")
public record TicketCreateRequest(

        // User-provided ticket title for display and lookup.
        @Schema(description = "Ticket title", nullable = false)
        @NotBlank(message = "Ticket title is required")
        @Size(max = 255, message = CommonConstant.SIZE_MESSAGE_255)
        String title,

        // Optional detailed description of the ticket.
        @Schema(description = "Ticket description", nullable = true)
        @Size(max = 10000, message = "Description must be at most 10000 characters")
        String description,

        // Ticket type classification; INCIDENT uses the P1 to P3 priorities, every other type LOWEST to HIGHEST.
        @Schema(description = "Ticket type: BUG, FEATURE, TECH_DEBT, IMPROVEMENT, INCIDENT, PROBLEM, REFACTOR, DRILL or EXPIRATION. TASK is a deprecated alias of FEATURE and is stored as FEATURE. DRILL needs drill, EXPIRATION needs expiration", nullable = false)
        @NotNull(message = "Ticket type is required")
        TicketType type,

        // Ticket priority level.
        @Schema(description = "Ticket priority", nullable = false)
        @NotNull(message = "Ticket priority is required")
        TicketPriority priority,

        // Ticket status level.
        @Schema(description = "Ticket status: TODO, IN_PROGRESS, WAITING_FOR_THIRD_PARTY, IN_REVIEW or DONE", nullable = false)
        @NotNull(message = "Ticket status is required")
        TicketStatus status,

        // Ticket weight for prioritization.
        @Schema(description = "Ticket weight", nullable = true)
        Integer weight,

        // Mission rank, the size estimate every ticket carries.
        @Schema(description = "Mission rank: XS, S, M, L, XL or XXL", nullable = false)
        @NotNull(message = "Mission rank is required")
        MissionRank missionRank,

        // Root cause analysis for this ticket.
        @Schema(description = "RCA", nullable = true)
        @Size(max = 10000, message = "RCA must be at most 10000 characters")
        String rca,

        // Lessons learned from this ticket.
        @Schema(description = "Lessons learned", nullable = true)
        @Size(max = 10000, message = "Lessons learned must be at most 10000 characters")
        String lessonsLearned,

        // Due date for the ticket.
        @Schema(description = "Due date", nullable = true)
        Instant dueDate,

        // Sprint identifier to assign this ticket to.
        @Schema(description = "Sprint id", nullable = true)
        UUID sprintId,

        // Backlog identifier to assign this ticket to.
        @Schema(description = "Backlog id", nullable = true)
        UUID backlogId,

        // Parent ticket identifier for sub-task relationships.
        @Schema(description = "Parent ticket id", nullable = true)
        UUID parentTicketId,

        // Project identifier for project grouping.
        @Schema(description = "Project id", nullable = true)
        UUID projectId,

        // Milestone to attach; it must live on this board or a parent, child or sibling board.
        @Schema(description = "Milestone id", nullable = true, example = "3f6c1d2e-8b7a-4c1e-9f0a-2b3c4d5e6f70")
        UUID milestoneId,

        // Control whose work the ticket carries out; it must be a control of this organization.
        @Schema(description = "Id of the control the ticket implements; it must be a control of this organization",
                nullable = true, example = "6f7a8b9c-0d1e-4f2a-8b3c-4d5e6f7a8b9c")
        UUID controlId,

        // Vulnerability the ticket fixes; it must be a live vulnerability of this organization.
        @Schema(description = "Id of the vulnerability the ticket fixes; it must be a live vulnerability of this "
                + "organization", nullable = true, example = "5b2e7c9a-1d3f-4a6b-8c0d-2e4f6a8b0c1d")
        UUID vulnerabilityId,

        // Playbook the incident is worked by; only an INCIDENT ticket takes one.
        @Schema(description = "Id of the playbook the incident is worked by; only for type INCIDENT, and it must "
                + "be a playbook of this organization", nullable = true,
                example = "7b2c3d4e-5f6a-4b7c-9d8e-0f1a2b3c4d5e")
        UUID playbookId,

        // List of user identifiers to assign to this ticket.
        @Schema(description = "Assignee user ids, at most " + TicketConstant.ASSIGNEE_IDS_MAX_SIZE, nullable = true)
        @Size(max = TicketConstant.ASSIGNEE_IDS_MAX_SIZE, message = TicketConstant.ASSIGNEE_IDS_SIZE_MESSAGE)
        List<@NotNull(message = "Assignee id must not be null") UUID> assigneeIds,

        // List of user identifiers to set as reviewers.
        @Schema(description = "Reviewer user ids, at most " + TicketConstant.REVIEWER_IDS_MAX_SIZE, nullable = true)
        @Size(max = TicketConstant.REVIEWER_IDS_MAX_SIZE, message = TicketConstant.REVIEWER_IDS_SIZE_MESSAGE)
        List<@NotNull(message = "Reviewer id must not be null") UUID> reviewerIds,

        // List of label identifiers to attach to this ticket.
        @Schema(description = "Label ids, at most " + TicketConstant.LABEL_IDS_MAX_SIZE, nullable = true)
        @Size(max = TicketConstant.LABEL_IDS_MAX_SIZE, message = TicketConstant.LABEL_IDS_SIZE_MESSAGE)
        List<@NotNull(message = "Label id must not be null") UUID> labelIds,

        // Drill details; sent only with type DRILL, which needs them.
        @Schema(description = "Drill details; required for type DRILL and refused for any other type", nullable = true)
        @Valid
        TicketDrillRequest drill,

        // Expiration details; sent only with type EXPIRATION, which needs them.
        @Schema(description = "Expiration details; required for type EXPIRATION and refused for any other type",
                nullable = true)
        @Valid
        TicketExpirationRequest expiration
) {
}
