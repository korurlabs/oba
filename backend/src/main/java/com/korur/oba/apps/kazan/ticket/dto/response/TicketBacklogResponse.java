package com.korur.oba.apps.kazan.ticket.dto.response;

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;

// 3. Java SDK
import java.util.UUID;

/**
 * Embedded backlog info for the all-tickets listing.
 */
@Builder
@Schema(description = "Ticket backlog")
public record TicketBacklogResponse(
        @Schema(description = "Backlog id", nullable = false)
        UUID id
) {
}
