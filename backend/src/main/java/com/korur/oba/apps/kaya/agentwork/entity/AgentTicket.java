package com.korur.oba.apps.kaya.agentwork.entity;

// 1. Framework-level
import org.springframework.data.annotation.CreatedDate;
import org.springframework.data.annotation.LastModifiedDate;
import org.springframework.data.jpa.domain.support.AuditingEntityListener;

// 2. Third-party
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EntityListeners;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.JdbcType;
import org.hibernate.dialect.type.PostgreSQLEnumJdbcType;

// 3. Java SDK
import java.time.Instant;
import java.util.UUID;

// 4. Internal
import com.korur.oba.shrine.agent.enums.AgentTicketStage;

/**
 * Kaya's copy of a ticket an agent is assigned to: its key, text and stage as the ticket app last
 * published them. Agent work reads the ticket here, so it never reads the ticket app.
 *
 * The row is keyed by the ticket's own id, so a repeated event finds it again. It is written only from
 * the agent ticket events, inside the transaction of the ticket change, and kept after the ticket is
 * deleted so the runs of a deleted ticket still name it.
 */
@Entity
@Table(name = "agent_tickets", schema = "kaya")
@EntityListeners(AuditingEntityListener.class)
@Builder
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
public class AgentTicket {

    /**
     * The ticket's id in the ticket app.
     */
    @Id
    @Column(name = "ticket_id", nullable = false, updatable = false)
    private UUID id;

    /**
     * The ticket's key, "KZN-311"; it changes when the ticket moves to another board.
     */
    @Column(name = "ticket_key", length = 50, nullable = false)
    private String key;

    /**
     * The ticket's title.
     */
    @Column(name = "title", length = 500, nullable = false)
    private String title;

    /**
     * The ticket's description, or null when it has none.
     */
    @Column(name = "description", columnDefinition = "TEXT")
    private String description;

    /**
     * The ticket's stage, the status of the same name in the ticket app.
     */
    @Enumerated(EnumType.STRING)
    @JdbcType(PostgreSQLEnumJdbcType.class)
    @Column(name = "stage", nullable = false)
    private AgentTicketStage stage;

    /**
     * When the ticket was deleted; null while it is live.
     */
    @Column(name = "deleted_at", columnDefinition = "TIMESTAMP WITH TIME ZONE")
    private Instant deletedAt;

    /**
     * Organization of the ticket's board.
     */
    @Column(name = "organization_id", nullable = false, updatable = false)
    private UUID organizationId;

    /**
     * The ticket's board.
     */
    @Column(name = "board_id", nullable = false)
    private UUID boardId;

    @CreatedDate
    @Column(name = "created_at", columnDefinition = "TIMESTAMP WITH TIME ZONE", nullable = false, updatable = false)
    private Instant createdAt;

    @LastModifiedDate
    @Column(name = "updated_at", columnDefinition = "TIMESTAMP WITH TIME ZONE", nullable = false)
    private Instant updatedAt;
}
