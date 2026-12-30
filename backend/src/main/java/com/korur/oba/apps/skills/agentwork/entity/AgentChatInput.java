package com.korur.oba.apps.skills.agentwork.entity;

// 1. Framework-level

// 2. Third-party
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import lombok.Setter;
import lombok.experimental.SuperBuilder;

// 3. Java SDK
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.skills.agentwork.constant.AgentRunConstant;
import com.korur.oba.dojo.entity.BaseEntity;

/**
 * Entity representing what a person asked of an agent about one ticket, in a reply in the agent's thread in the
 * Updates channel. Kazan keeps it through {@link com.korur.oba.shrine.agent.service.AgentChatInputWriter}, and
 * every later plan run of the ticket reads it in its brief, never a build or fix run.
 *
 * One row exists per chat message. Kazan deletes it when the message is edited or deleted, so a brief never
 * serves text the thread no longer shows.
 *
 * Organization, ticket, author and chat message are plain ids, not relations, so reading an input loads no
 * ticket, user or message.
 */
@Entity
@Table(name = "agent_chat_inputs", schema = "skills")
@SuperBuilder
@Getter
@Setter
@AllArgsConstructor
@RequiredArgsConstructor
public class AgentChatInput extends BaseEntity {

    // -------------Atts-----------//

    /**
     * Organization of the ticket; every read is scoped to it.
     */
    @Column(name = "organization_id", nullable = false, updatable = false)
    private UUID organizationId;

    /**
     * Ticket the input is about.
     */
    @Column(name = "ticket_id", nullable = false, updatable = false)
    private UUID ticketId;

    /**
     * Person who wrote the reply.
     */
    @Column(name = "author_user_id", nullable = false, updatable = false)
    private UUID authorUserId;

    /**
     * Name of the author as a run's comments show it, copied when the input was kept.
     */
    @Column(name = "author_name", nullable = false, updatable = false)
    private String authorName;

    /**
     * Chat message of the reply; one input per message.
     */
    @Column(name = "chat_message_id", nullable = false, updatable = false)
    private UUID chatMessageId;

    /**
     * What the person wrote, as the chat message holds it.
     */
    @Column(name = "text", length = AgentRunConstant.MAX_CHAT_INPUT_LENGTH, nullable = false, updatable = false)
    private String text;
}
