package com.korur.oba.apps.kaya.agentwork.repository;

// 1. Framework-level
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

// 2. Third-party

// 3. Java SDK
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kaya.agentwork.entity.AgentTicket;

/**
 * Repository interface for {@link AgentTicket} entity database operations.
 */
@Repository
public interface AgentTicketRepository extends JpaRepository<AgentTicket, UUID>,
        JpaSpecificationExecutor<AgentTicket> {

    /**
     * @param id the ticket
     * @return the copy of the ticket while it is not deleted
     */
    Optional<AgentTicket> findByIdAndDeletedAtIsNull(UUID id);

    /**
     * @param id             the ticket
     * @param organizationId the ticket's organization
     * @return whether the ticket has a copy in the organization that is not deleted
     */
    boolean existsByIdAndOrganizationIdAndDeletedAtIsNull(UUID id, UUID organizationId);

    /**
     * Inserts the copy of a ticket unless it already has one.
     *
     * Two agents assigned to one ticket at the same moment both find no copy: the second insert waits for
     * the first transaction and then keeps its row, so the second assignment goes on to the run rules,
     * which refuse it with their own conflict, instead of failing on the primary key. The pending changes
     * of the transaction are written first, so the ticket's assignee row is stored before the copy.
     *
     * @param ticketId       the ticket
     * @param organizationId the ticket's organization
     * @param boardId        the ticket's board
     * @param key            the ticket's key
     * @param title          the ticket's title
     * @param description    the ticket's description, nullable
     * @param stage          the name of the ticket's stage
     * @return 1 when the row was inserted, 0 when the ticket already had a copy
     */
    @Modifying(flushAutomatically = true)
    @Query(value = """
            INSERT INTO kaya.agent_tickets (ticket_id, ticket_key, title, description, stage, organization_id,
                                            board_id)
            VALUES (:ticketId, :key, :title, :description, CAST(:stage AS kaya_agent_ticket_stage_enum),
                    :organizationId, :boardId)
            ON CONFLICT (ticket_id) DO NOTHING
            """, nativeQuery = true)
    int insertIfAbsent(@Param("ticketId") UUID ticketId,
                       @Param("organizationId") UUID organizationId,
                       @Param("boardId") UUID boardId,
                       @Param("key") String key,
                       @Param("title") String title,
                       @Param("description") String description,
                       @Param("stage") String stage);
}
