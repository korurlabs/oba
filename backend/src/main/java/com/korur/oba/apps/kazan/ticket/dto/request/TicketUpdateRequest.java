package com.korur.oba.apps.kazan.ticket.dto.request;

// 1. Framework-level

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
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
import com.korur.oba.dojo.annotation.NullOrNotBlank;
import com.korur.oba.dojo.constant.CommonConstant;

/**
 * The whole ticket as the client wants it stored, the body of PUT /kazan/boards/{boardId}/tickets/{ticketId}.
 *
 * A full replacement: every field is sent, a null optional field clears it and an empty list removes every entry,
 * so a client sends back the values it read for the fields it does not change. The version is the one the client
 * read; a ticket changed since is refused, so two writers never overwrite each other silently. The sprint and
 * backlog change only through the move endpoint, and a status alone through the status endpoint.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-20
 * @updated 2026-12-21
 */
@Schema(description = "Ticket update request; the full ticket, null clears an optional field")
public record TicketUpdateRequest(

        // The title every ticket carries.
        @Schema(description = "Ticket title", requiredMode = Schema.RequiredMode.REQUIRED,
                example = "Rotate the storage account keys")
        @NotBlank(message = "Ticket title is required")
        @Size(max = 255, message = CommonConstant.SIZE_MESSAGE_255)
        String title,

        // Rich-text description; null removes it.
        @Schema(description = "Ticket description; null removes it", nullable = true,
                example = "<p>Rotate both keys and update the app settings.</p>")
        @NullOrNotBlank(message = "Description must not be blank")
        @Size(max = 10000, message = "Description must be at most 10000 characters")
        String description,

        // A DRILL or INCIDENT ticket keeps its type, and no other ticket becomes one.
        @Schema(description = "Ticket type: BUG, FEATURE, TECH_DEBT, IMPROVEMENT, INCIDENT, PROBLEM, REFACTOR or "
                + "DRILL. TASK is a deprecated alias of FEATURE and is stored as FEATURE. A DRILL or INCIDENT ticket "
                + "keeps its type", requiredMode = Schema.RequiredMode.REQUIRED, example = "FEATURE")
        @NotNull(message = "Ticket type is required")
        TicketType type,

        // The status the ticket is in.
        @Schema(description = "Ticket status: TODO, IN_PROGRESS, WAITING_FOR_THIRD_PARTY, IN_REVIEW or DONE",
                requiredMode = Schema.RequiredMode.REQUIRED, example = "IN_PROGRESS")
        @NotNull(message = "Ticket status is required")
        TicketStatus status,

        // The priority; INCIDENT uses P1 to P3, every other type LOWEST to HIGHEST.
        @Schema(description = "Ticket priority", requiredMode = Schema.RequiredMode.REQUIRED, example = "MEDIUM")
        @NotNull(message = "Ticket priority is required")
        TicketPriority priority,

        // Project of the organization; null removes it.
        @Schema(description = "Project id; null removes the project", nullable = true,
                example = "1a2b3c4d-5e6f-4a7b-8c9d-0e1f2a3b4c5d")
        UUID projectId,

        // Milestone on this board or a parent, child or sibling board; null detaches it.
        @Schema(description = "Milestone id; null detaches the milestone", nullable = true,
                example = "3f6c1d2e-8b7a-4c1e-9f0a-2b3c4d5e6f70")
        UUID milestoneId,

        // Control of the organization whose work the ticket carries out; null detaches it.
        @Schema(description = "Id of the control the ticket implements; null detaches the control", nullable = true,
                example = "6f7a8b9c-0d1e-4f2a-8b3c-4d5e6f7a8b9c")
        UUID controlId,

        // Live vulnerability of the organization the ticket fixes; null detaches it.
        @Schema(description = "Id of the vulnerability the ticket fixes; null detaches the vulnerability",
                nullable = true, example = "5b2e7c9a-1d3f-4a6b-8c0d-2e4f6a8b0c1d")
        UUID vulnerabilityId,

        // Playbook the incident is worked by; only an INCIDENT ticket takes one, and null detaches it.
        @Schema(description = "Id of the playbook the incident is worked by; only for type INCIDENT. Null detaches "
                + "the playbook", nullable = true, example = "7b2c3d4e-5f6a-4b7c-9d8e-0f1a2b3c4d5e")
        UUID playbookId,

        // Parent ticket on the same board; null makes the ticket a top-level ticket.
        @Schema(description = "Parent ticket id; null detaches the parent", nullable = true,
                example = "2c3d4e5f-6a7b-4c8d-9e0f-1a2b3c4d5e6f")
        UUID parentTicketId,

        // Completion percentage; the column has no empty state, so the client sends back the value it read.
        @Schema(description = "Completion percentage from 0 to 100", requiredMode = Schema.RequiredMode.REQUIRED,
                minimum = "0", maximum = "100", example = "40")
        @NotNull(message = "Percentage is required")
        @Min(value = 0, message = "Percentage must be at least 0")
        @Max(value = 100, message = "Percentage must be at most 100")
        Integer percentage,

        // Weight for prioritization; null removes it.
        @Schema(description = "Weight; null removes it", nullable = true, example = "3")
        Integer weight,

        // Mission rank, the size estimate every ticket carries.
        @Schema(description = "Mission rank: XS, S, M, L, XL or XXL", requiredMode = Schema.RequiredMode.REQUIRED,
                example = "M")
        @NotNull(message = "Mission rank is required")
        MissionRank missionRank,

        // Root cause analysis; null removes it.
        @Schema(description = "RCA; null removes it", nullable = true, example = "An expired certificate.")
        @NullOrNotBlank(message = "RCA must not be blank")
        @Size(max = 10000, message = "RCA must be at most 10000 characters")
        String rca,

        // Lessons learned; null removes them.
        @Schema(description = "Lessons learned; null removes them", nullable = true,
                example = "Track certificate expiry on the board.")
        @NullOrNotBlank(message = "Lessons learned must not be blank")
        @Size(max = 10000, message = "Lessons learned must be at most 10000 characters")
        String lessonsLearned,

        // Due date; null removes it.
        @Schema(description = "Due date; null removes it", nullable = true, example = "2026-12-31T17:00:00Z")
        Instant dueDate,

        // The full set of assignees; empty removes them all.
        @Schema(description = "Assignee user ids; the full set, empty removes them all, at most "
                + TicketConstant.ASSIGNEE_IDS_MAX_SIZE,
                requiredMode = Schema.RequiredMode.REQUIRED, example = "[\"4d5e6f7a-8b9c-4d0e-1f2a-3b4c5d6e7f8a\"]")
        @NotNull(message = "Assignee ids are required; send an empty list for none")
        @Size(max = TicketConstant.ASSIGNEE_IDS_MAX_SIZE, message = TicketConstant.ASSIGNEE_IDS_SIZE_MESSAGE)
        List<@NotNull(message = "Assignee id must not be null") UUID> assigneeIds,

        // The full set of reviewers; empty removes them all.
        @Schema(description = "Reviewer user ids; the full set, empty removes them all, at most "
                + TicketConstant.REVIEWER_IDS_MAX_SIZE, requiredMode = Schema.RequiredMode.REQUIRED, example = "[]")
        @NotNull(message = "Reviewer ids are required; send an empty list for none")
        @Size(max = TicketConstant.REVIEWER_IDS_MAX_SIZE, message = TicketConstant.REVIEWER_IDS_SIZE_MESSAGE)
        List<@NotNull(message = "Reviewer id must not be null") UUID> reviewerIds,

        // The full set of labels; empty removes them all.
        @Schema(description = "Label ids; the full set, empty removes them all, at most "
                + TicketConstant.LABEL_IDS_MAX_SIZE, requiredMode = Schema.RequiredMode.REQUIRED, example = "[]")
        @NotNull(message = "Label ids are required; send an empty list for none")
        @Size(max = TicketConstant.LABEL_IDS_MAX_SIZE, message = TicketConstant.LABEL_IDS_SIZE_MESSAGE)
        List<@NotNull(message = "Label id must not be null") UUID> labelIds,

        // Drill details: required for type DRILL and refused for any other. They replace the stored ones whole.
        @Schema(description = "Drill details; required for type DRILL and refused for any other type. They replace "
                + "the stored details whole", nullable = true)
        @Valid
        TicketDrillRequest drill,

        // Expiration details: required for type EXPIRATION and refused for any other. They replace the stored ones
        // whole.
        @Schema(description = "Expiration details; required for type EXPIRATION and refused for any other type. "
                + "They replace the stored details whole", nullable = true)
        @Valid
        TicketExpirationRequest expiration,

        // The version the client read; a missing one is refused, any other than the stored one with 409.
        @Schema(description = "The ticket version the change is based on", requiredMode = Schema.RequiredMode.REQUIRED,
                example = "3")
        long version
) {
}
