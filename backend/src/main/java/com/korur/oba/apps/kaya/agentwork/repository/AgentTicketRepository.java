package com.korur.oba.apps.kaya.agentwork.repository;

// 1. Framework-level
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.stereotype.Repository;

// 2. Third-party

// 3. Java SDK
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kaya.agentwork.entity.AgentTicket;

/**
 * Repository interface for AgentTicket entity database operations.
 */
@Repository
public interface AgentTicketRepository extends JpaRepository<AgentTicket, UUID>,
        JpaSpecificationExecutor<AgentTicket> {

    /**
     * @param id the ticket
     * @return the copy of the ticket while it is not deleted
     */
    Optional<AgentTicket> findByIdAndDeletedAtIsNull(UUID id);
}
