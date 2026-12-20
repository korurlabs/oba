package com.korur.oba.apps.kazan.ticket.dto.request;

// 1. Framework-level

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;

// 3. Java SDK

// 4. Internal
import com.korur.oba.apps.kazan.ticket.enums.TicketStatus;

/**
 * A ticket's new status alone, the body of PUT /kazan/boards/{boardId}/tickets/{ticketId}/status.
 * <p>
 * A drag on the board or a checkbox on a sub-ticket changes only the status. It carries no version, like a move or
 * a reorder, so it never fails on an unrelated edit someone saved meanwhile.
 *
 * @param status the status the ticket moves to
 */
@Schema(description = "Ticket status update request")
public record TicketStatusUpdateRequest(

        // The status the ticket moves to.
        @Schema(description = "Ticket status: TODO, IN_PROGRESS, WAITING_FOR_THIRD_PARTY, IN_REVIEW or DONE",
                requiredMode = Schema.RequiredMode.REQUIRED, example = "IN_REVIEW")
        @NotNull(message = "Ticket status is required")
        TicketStatus status
) {
}
