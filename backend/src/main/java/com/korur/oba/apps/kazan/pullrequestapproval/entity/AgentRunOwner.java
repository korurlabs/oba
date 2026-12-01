package com.korur.oba.apps.kazan.pullrequestapproval.entity;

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
 * Kazan's copy of one agent run on one of its tickets, with the person who owned the run's agent when
 * the run was created, and, on the run that opened a pull request, that pull request. Pull request
 * approval refuses every owner of the agent of a run of the pull request's ticket, at the run and now,
 * and reads them here, so Kazan never reads agent work.
 *
 * A row is written from the agent work events inside the transaction of the run, so it commits with the
 * run; the run's agent and owner never change afterwards.
 */
@Entity
@Table(name = "agent_run_owners", schema = "kazan")
@SuperBuilder
@Getter
@Setter
@AllArgsConstructor
@RequiredArgsConstructor
public class AgentRunOwner extends BaseEntity {

    // -------------Atts-----------//

    /**
     * The run in agent work; one row per run.
     */
    @Column(name = "agent_run_id", nullable = false, updatable = false)
    private UUID agentRunId;

    /**
     * Repository of the pull request the run opened, as "owner/name" as GitHub spelled it; null for a run
     * that opened none.
     */
    @Column(name = "repository_full_name", length = 200)
    private String repositoryFullName;

    /**
     * Number of the pull request the run opened; null for a run that opened none.
     */
    @Column(name = "pr_number")
    private Integer number;

    /**
     * Organization of the run; every read is scoped to it.
     */
    @Column(name = "organization_id", nullable = false, updatable = false)
    private UUID organizationId;

    /**
     * The run's ticket.
     */
    @Column(name = "ticket_id", nullable = false, updatable = false)
    private UUID ticketId;

    /**
     * The agent that did the run.
     */
    @Column(name = "agent_user_id", nullable = false, updatable = false)
    private UUID agentUserId;

    /**
     * The person who owned the agent when the run was created.
     */
    @Column(name = "agent_owner_user_id", nullable = false, updatable = false)
    private UUID agentOwnerUserId;
}
