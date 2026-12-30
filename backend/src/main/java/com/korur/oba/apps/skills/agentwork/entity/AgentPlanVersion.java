package com.korur.oba.apps.skills.agentwork.entity;

// 1. Framework-level

// 2. Third-party
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import lombok.Setter;
import lombok.experimental.SuperBuilder;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

// 3. Java SDK
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.skills.agentwork.constant.AgentRunConstant;
import com.korur.oba.dojo.entity.BaseEntity;

/**
 * Entity representing what an agent run adds to one version of a ticket's
 * AGENT plan: the run that submitted it, the repository it builds in, the
 * files it may change and the ticket text its run read.
 *
 * The text, its SHA-256 and the decision on it belong to the Skills plan
 * version the row names, where people review it like every other plan; a
 * build run and its pull request point at this row. One row exists per
 * version of a ticket and the row never changes. It is an audit record: the
 * database refuses a hard delete of its ticket.
 *
 * Organization, ticket, agent, run, plan and plan version are plain ids, not
 * relations, so reading a version loads no ticket, user or plan.
 */
@Entity
@Table(name = "agent_plan_versions", schema = "skills")
@SuperBuilder
@Getter
@Setter
@AllArgsConstructor
@RequiredArgsConstructor
public class AgentPlanVersion extends BaseEntity {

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
     * Skills plan of the ticket that holds the version.
     */
    @Column(name = "plan_id", nullable = false, updatable = false)
    private UUID planId;

    /**
     * Skills plan version with the text people review.
     */
    @Column(name = "plan_version_id", nullable = false, updatable = false)
    private UUID planVersionId;

    /**
     * Version number within the ticket, starting at 1, the number of the Skills plan version.
     */
    @Column(name = "version_number", nullable = false, updatable = false)
    private int versionNumber;

    /**
     * Repository the plan builds in, as "owner/name".
     */
    @Column(name = "repository_full_name", length = AgentRunConstant.MAX_REPOSITORY_LENGTH, nullable = false,
            updatable = false)
    private String repositoryFullName;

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
}
