package com.korur.oba.apps.skills.agentwork.repository;

// 1. Framework-level
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

// 2. Third-party

// 3. Java SDK
import java.util.Collection;
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.skills.agentwork.entity.AgentChatInput;

/**
 * Repository interface for {@link AgentChatInput} entity database operations.
 */
@Repository
public interface AgentChatInputRepository extends JpaRepository<AgentChatInput, UUID> {

    /**
     * The newest 20 inputs of one ticket by the given authors, newest first, with the id as tie-breaker. Any
     * member can reply in the agent's thread, so a ticket can gather more inputs than a plan should read; a
     * brief serves only these.
     *
     * @param organizationId the organization of the ticket
     * @param ticketId       the ticket
     * @param authorUserIds  the authors whose inputs count
     * @return at most 20 inputs, newest first
     */
    List<AgentChatInput> findTop20ByOrganizationIdAndTicketIdAndAuthorUserIdInOrderByCreatedAtDescIdDesc(
            UUID organizationId, UUID ticketId, Collection<UUID> authorUserIds);

    /**
     * Deletes the input kept from a chat message; does nothing when none was kept.
     *
     * @param chatMessageId the chat message
     * @return how many inputs were deleted: 1, or 0 when none was kept
     */
    long deleteByChatMessageId(UUID chatMessageId);
}
