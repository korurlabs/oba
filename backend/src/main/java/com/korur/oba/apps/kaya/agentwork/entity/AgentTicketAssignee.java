package com.korur.oba.apps.kaya.agentwork.entity;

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
import com.korur.oba.dojo.entity.BaseEntity;

/**
 * An agent among the assignees of a ticket Kaya keeps a copy of. People assigned to the ticket are not
 * kept: agent work only asks whether its agent is still assigned.
 */
@Entity
@Table(name = "agent_ticket_assignees", schema = "kaya")
@SuperBuilder
@Getter
@Setter
@AllArgsConstructor
@RequiredArgsConstructor
public class AgentTicketAssignee extends BaseEntity {

    // -------------Atts-----------//

    /**
     * The ticket, the id of its copy.
     */
    @Column(name = "ticket_id", nullable = false, updatable = false)
    private UUID ticketId;

    /**
     * The assigned agent.
     */
    @Column(name = "agent_user_id", nullable = false, updatable = false)
    private UUID agentUserId;
}
