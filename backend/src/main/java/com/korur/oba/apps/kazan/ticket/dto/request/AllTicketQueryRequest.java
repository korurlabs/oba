package com.korur.oba.apps.kazan.ticket.dto.request;

// 1. Framework-level

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

// 3. Java SDK
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.ticket.constant.TicketConstant;
import com.korur.oba.apps.kazan.ticket.enums.TicketPriority;
import com.korur.oba.apps.kazan.ticket.enums.TicketStatus;
import com.korur.oba.apps.kazan.ticket.enums.TicketType;
import com.korur.oba.apps.kazan.ticket.entity.Ticket;
import com.korur.oba.dojo.dto.QuerySortRequest;

/**
 * Query request for filtering tickets across all boards the user is a member of.
 * <p>
 * Extends QuerySortRequest to inherit sorting fields (sortBy, sortDirection).
 * Adds ticket-specific filters for search, exact key or keys, status, type,
 * priority, assignees, reviewers, and an optional board subset filter.
 */
@Getter
@Setter
@NoArgsConstructor
public class AllTicketQueryRequest extends QuerySortRequest {

    /**
     * Search keyword to match against ticket title or key, partial and case ignored;
     * LIKE wildcards in it match literally. A listed ticket also matches when a
     * sub-ticket nested under it does.
     * Null or blank means no search filter.
     */
    @Schema(description = "Search keyword to match against ticket title or key, partial and case ignored; "
            + "a listed ticket also matches when a sub-ticket nested under it does")
    private String search;

    /**
     * Filter by key, exact and case ignored. Sub-tickets are listed as well, so a
     * script resolves any ticket it names. Null or blank means all keys.
     */
    @Schema(description = "Filter by key, exact and case ignored; sub-tickets included", nullable = true,
            example = "OPS-42")
    @Size(max = TicketConstant.KEY_FILTER_MAX_LENGTH, message = TicketConstant.KEY_FILTER_SIZE_MESSAGE)
    private String key;

    /**
     * Filter by several keys, each exact and case ignored, comma separated or repeated.
     * Sub-tickets are listed as well; a key that matches no readable ticket is simply
     * absent from the list. Null or empty means all keys.
     */
    @Schema(description = "Filter by keys, each exact and case ignored, at most "
            + TicketConstant.KEYS_FILTER_MAX_SIZE + "; sub-tickets included", nullable = true,
            example = "OPS-42,OPS-43")
    @Size(max = TicketConstant.KEYS_FILTER_MAX_SIZE, message = TicketConstant.KEYS_FILTER_SIZE_MESSAGE)
    private List<@Size(max = TicketConstant.KEY_FILTER_MAX_LENGTH,
            message = TicketConstant.KEY_FILTER_SIZE_MESSAGE) String> keys;

    /**
     * Filter tickets by statuses.
     * Null means no status filter applied.
     */
    @Schema(description = "Filter tickets by statuses")
    private List<TicketStatus> statuses;

    /**
     * Filter tickets by types.
     * Null means no type filter applied.
     */
    @Schema(description = "Filter tickets by types")
    private List<TicketType> types;

    /**
     * Filter tickets by priorities.
     * Null means no priority filter applied.
     */
    @Schema(description = "Filter tickets by priorities")
    private List<TicketPriority> priorities;

    /**
     * Filter tickets by assignee identifiers.
     * Null means no assignee filter applied.
     */
    @Schema(description = "Filter tickets by assignee identifiers")
    private List<UUID> assigneeIds;

    /**
     * Filter tickets by reviewer identifiers.
     * Null means no reviewer filter applied.
     */
    @Schema(description = "Filter tickets by reviewer identifiers")
    private List<UUID> reviewerIds;

    /**
     * Filter tickets by the users who created them.
     * Null means no creator filter applied. Tickets created by a system actor
     * have no user creator and never match.
     */
    @Schema(description = "Filter tickets by the identifiers of the users who created them")
    private List<UUID> createdByIds;

    /**
     * Optional subset of board identifiers to filter tickets.
     * Null or empty means all boards the user is a member of.
     */
    @Schema(description = "Optional subset of board identifiers to filter tickets")
    private List<UUID> boardIds;

    /**
     * Filter tickets by milestone identifier, sub-tickets included so the list
     * matches the milestone's counts.
     * Null means no milestone filter applied.
     */
    @Schema(description = "Filter tickets by milestone identifier (sub-tickets included)")
    private UUID milestoneId;

    /**
     * Filter tickets by the control whose work they carry out, so the work behind one
     * control can be listed. Every matching ticket, sub-tickets included, is listed on
     * its own row.
     * Null means no control filter applied.
     */
    @Schema(description = "Filter tickets by the identifier of the control they implement (sub-tickets included, "
            + "each on its own row)", example = "6f7a8b9c-0d1e-4f2a-8b3c-4d5e6f7a8b9c")
    private UUID controlId;

    /**
     * Filter tickets by the vulnerability they fix, so the remediation work of one
     * vulnerability can be listed. Every matching ticket, sub-tickets included, is listed
     * on its own row.
     * Null means no vulnerability filter applied.
     */
    @Schema(description = "Filter tickets by the identifier of the vulnerability they fix (sub-tickets included, "
            + "each on its own row)", example = "5b2e7c9a-1d3f-4a6b-8c0d-2e4f6a8b0c1d")
    private UUID vulnerabilityId;

    /**
     * Filter tickets by label identifiers.
     * Null means no label filter applied.
     */
    @Schema(description = "Filter tickets by label identifiers")
    private List<UUID> labelIds;

    /**
     * Filter tickets with due date on or after this date (inclusive).
     * Null means no lower-bound due date filter applied.
     */
    @Schema(description = "Filter tickets with due date on or after this date (inclusive)")
    private LocalDate dueDateStart;

    /**
     * Filter tickets with due date on or before this date (inclusive).
     * Null means no upper-bound due date filter applied.
     */
    @Schema(description = "Filter tickets with due date on or before this date (inclusive)")
    private LocalDate dueDateEnd;

    @Override
    protected Class<?> getSortEntityClass() {
        return Ticket.class;
    }
}
