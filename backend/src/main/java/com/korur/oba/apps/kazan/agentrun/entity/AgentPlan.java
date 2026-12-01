package com.korur.oba.apps.kazan.agentrun.entity;

// 1. Framework-level

// 2. Third-party
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import lombok.Setter;
import lombok.experimental.SuperBuilder;
import org.hibernate.annotations.JdbcType;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.dialect.type.PostgreSQLEnumJdbcType;
import org.hibernate.type.SqlTypes;

// 3. Java SDK
import java.time.Instant;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.agentrun.constant.AgentRunConstant;
import com.korur.oba.apps.kazan.agentrun.enums.AgentPlanState;
import com.korur.oba.dojo.entity.BaseEntity;

/**
 * Entity representing one version of the plan an agent proposed for a
 * ticket, the text a person approves before the agent may build.
 *
 * A version never changes apart from its decision, so an approval stays
 * bound to the text and its SHA-256. One row exists per version of a ticket,
 * and at most one version of a ticket is APPROVED. A plan with its decision
 * is an audit record: the database refuses a hard delete of its ticket.
 *
 * Organization, ticket, agent, run and decider are plain ids, not relations,
 * so reading a plan loads no ticket or user.
 */
@Entity
@Table(name = "ticket_agent_plans", schema = "kazan")
@SuperBuilder
@Getter
@Setter
@AllArgsConstructor
@RequiredArgsConstructor
public class AgentPlan extends BaseEntity {

    // -------------Atts-----------//

    /**
     * Organization of the ticket; every read is scoped to it.
     */
    @Column(name = "organization_id", nullable = false, updatable = false)
    private UUID organizationId;

    /**
     * Ticket the plan is for.
     */
    @Column(name = "ticket_id", nullable = false, updatable = false)
    private UUID ticketId;

    /**
     * Agent user that proposed the plan.
     */
    @Column(name = "agent_user_id", nullable = false, updatable = false)
    private UUID agentUserId;

    /**
     * Plan run that proposed the version.
     */
    @Column(name = "run_id", nullable = false, updatable = false)
    private UUID runId;

    /**
     * Version number within the ticket, starting at 1.
     */
    @Column(name = "version_number", nullable = false, updatable = false)
    private Integer versionNumber;

    /**
     * Repository the plan builds in, as "owner/name".
     */
    @Column(name = "repository_full_name", length = AgentRunConstant.MAX_REPOSITORY_LENGTH, nullable = false,
            updatable = false)
    private String repositoryFullName;

    /**
     * Text of the plan.
     */
    @Column(name = "content", columnDefinition = "TEXT", nullable = false, updatable = false)
    private String content;

    /**
     * SHA-256 of the content, 64 hexadecimal characters, which an approval names.
     */
    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(name = "content_sha256", length = AgentRunConstant.SHA256_LENGTH, nullable = false, updatable = false)
    private String contentSha256;

    /**
     * SHA-256 of the ticket text the plan run was served, 64 hexadecimal
     * characters, which tells whether the ticket changed after the plan.
     */
    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(name = "ticket_sha256", length = AgentRunConstant.SHA256_LENGTH, nullable = false, updatable = false)
    private String ticketSha256;

    /**
     * Paths the plan expects to change, compared with the open work of other
     * tickets before a build starts.
     *
     * An array rather than a List: other entities store a List of strings as
     * JSON, and Hibernate reuses that JSON type for a List of strings mapped
     * after them, even one marked as an array, which the TEXT[] column
     * refuses at startup.
     */
    @Builder.Default
    @Column(name = "file_scope", columnDefinition = "TEXT[]", nullable = false, updatable = false)
    private String[] fileScope = new String[0];

    /**
     * Decision on the version.
     */
    @Builder.Default
    @Enumerated(EnumType.STRING)
    @JdbcType(PostgreSQLEnumJdbcType.class)
    @Column(name = "state", nullable = false)
    private AgentPlanState state = AgentPlanState.PROPOSED;

    /**
     * Person who approved or rejected the version; null while undecided.
     */
    @Column(name = "decided_by_user_id", nullable = true)
    private UUID decidedByUserId;

    /**
     * Time of the decision; null while undecided.
     */
    @Column(name = "decided_at", columnDefinition = "TIMESTAMP WITH TIME ZONE", nullable = true)
    private Instant decidedAt;

    /**
     * Comment of the decision, which the next plan run reads after a
     * rejection; null when none was given.
     */
    @Column(name = "decision_comment", columnDefinition = "TEXT", nullable = true)
    private String decisionComment;
}
