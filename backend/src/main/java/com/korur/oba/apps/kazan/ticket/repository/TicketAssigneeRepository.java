package com.korur.oba.apps.kazan.ticket.repository;

// 1. Framework-level
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

// 2. Third-party

// 3. Java SDK
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.ticket.entity.TicketAssignee;
import com.korur.oba.apps.kazan.ticket.enums.TicketStatus;
import com.korur.oba.dojo.repository.SoftDeleteRepository;
import com.korur.oba.shrine.identity.enums.UserKind;

/**
 * Repository interface for TicketAssignee entity database operations.
 * <p>
 * Extends SoftDeleteRepository to provide soft-delete semantics including
 * findByIdWithDeleted and restoreById alongside standard CRUD operations.
 * Defines custom query methods for ticket assignee lookups and deletions.
 */
@Repository
public interface TicketAssigneeRepository extends SoftDeleteRepository<TicketAssignee, UUID> {

    /**
     * Finds all assignees for the specified ticket.
     *
     * @param ticketId ID of the ticket
     * @return list of ticket assignees
     */
    List<TicketAssignee> findByTicket_Id(UUID ticketId);

    /**
     * Purpose:
     * Tells whether a ticket has, or once had, an assignee, a person or an agent.
     *
     * Bigger picture:
     * A removed assignee counts, so a person who took an agent off the ticket is not overruled. Uses a native
     * query because the Hibernate @SoftDelete filter hides removed assignees.
     *
     * @docType STANDARD
     * @author oba-agent-1
     * @since 2026-12-29
     * @updated 2026-12-29
     * @param ticketId ID of the ticket
     * @return true when at least one assignee is or was on the ticket
     */
    @Query(value = """
            SELECT EXISTS (
                SELECT 1 FROM kazan.ticket_assignees
                WHERE ticket_id = :ticketId)
            """, nativeQuery = true)
    boolean existsByTicketIdWithDeleted(@Param("ticketId") UUID ticketId);

    /**
     * Deletes all assignees for the specified ticket.
     *
     * @param ticketId ID of the ticket
     */
    void deleteByTicket_Id(UUID ticketId);

    /**
     * Finds all soft-deleted assignees for a ticket.
     * Uses native query to bypass the Hibernate @SoftDelete filter.
     *
     * @param ticketId ID of the ticket
     * @return list of deleted ticket assignees
     */
    @Query(value = """
            SELECT * FROM kazan.ticket_assignees
            WHERE ticket_id = :ticketId AND deleted = true
            """, nativeQuery = true)
    List<TicketAssignee> findDeletedByTicketId(@Param("ticketId") UUID ticketId);

    /**
     * Finds a soft-deleted assignee for a ticket and user combination.
     * Uses native query to bypass the Hibernate @SoftDelete filter.
     *
     * @param ticketId ID of the ticket
     * @param userId   ID of the user
     * @return optional deleted ticket assignee
     */
    @Query(value = """
            SELECT * FROM kazan.ticket_assignees
            WHERE ticket_id = :ticketId AND user_id = :userId AND deleted = true
            """, nativeQuery = true)
    Optional<TicketAssignee> findDeletedByTicketIdAndUserId(
            @Param("ticketId") UUID ticketId,
            @Param("userId") UUID userId);

    /**
     * Restores all soft-deleted assignees for the specified ticket.
     *
     * @param ticketId ID of the ticket
     * @return number of rows updated
     */
    @Modifying
    @Query(value = """
            UPDATE kazan.ticket_assignees SET deleted = false
            WHERE ticket_id = :ticketId AND deleted = true
            """, nativeQuery = true)
    int restoreAllByTicketId(@Param("ticketId") UUID ticketId);

    /**
     * Finds the assignments of the given users to tickets with the given status in the
     * given sprints, on the given boards, sub-tickets included, ordered by ticket key.
     * A ticket assigned to several of the users comes back once per user, so callers
     * group by assignee without loading each ticket's assignee collection. Ticket and
     * board are fetched in the same select.
     *
     * @param assigneeIds IDs of the assigned users
     * @param boardIds    IDs of the boards the tickets must be on
     * @param sprintIds   IDs of the sprints the tickets must be in
     * @param status      status the tickets must have
     * @return the matching assignments ordered by ticket key
     */
    @Query("""
            SELECT ta FROM TicketAssignee ta JOIN FETCH ta.ticket t JOIN FETCH t.board
            WHERE ta.user.id IN :assigneeIds AND t.board.id IN :boardIds
              AND t.sprint.id IN :sprintIds AND t.status = :status
            ORDER BY t.key ASC
            """)
    List<TicketAssignee> findByAssigneesBoardsSprintsAndStatus(
            @Param("assigneeIds") Collection<UUID> assigneeIds,
            @Param("boardIds") Collection<UUID> boardIds,
            @Param("sprintIds") Collection<UUID> sprintIds,
            @Param("status") TicketStatus status);

    /**
     * Finds the users of one kind among a ticket's live assignees whose ticket and account both belong to
     * the organization, such as the agents agent work may run on the ticket. The kind is bound as a
     * parameter because Hibernate renders an enum literal as a cast to the Java type name.
     *
     * @param ticketId       ID of the ticket
     * @param organizationId the organization of the ticket's board and of the agents
     * @param kind           the kind of the assignees, {@link UserKind#AGENT} for agents
     * @return IDs of the matching assignees; empty for a ticket of another organization
     */
    @Query("""
            SELECT ta.user.id FROM TicketAssignee ta
            WHERE ta.ticket.id = :ticketId
              AND ta.ticket.board.organizationId = :organizationId
              AND ta.user.kind = :kind
              AND ta.user.agentDetail.organizationId = :organizationId
            """)
    List<UUID> findUserIdsOfKind(@Param("ticketId") UUID ticketId,
                                 @Param("organizationId") UUID organizationId,
                                 @Param("kind") UserKind kind);
}
