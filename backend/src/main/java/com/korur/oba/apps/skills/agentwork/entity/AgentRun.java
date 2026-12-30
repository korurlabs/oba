package com.korur.oba.apps.skills.agentwork.entity;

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
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.skills.agentwork.constant.AgentRunConstant;
import com.korur.oba.apps.skills.agentwork.dto.embedded.AgentReviewComment;
import com.korur.oba.apps.skills.agentwork.enums.AgentRunKind;
import com.korur.oba.apps.skills.agentwork.enums.AgentRunState;
import com.korur.oba.connect.routine.core.enums.RoutineFireStatus;
import com.korur.oba.dojo.entity.BaseEntity;

/**
 * Entity representing one run of an agent: a plan, a build, a fix of review
 * comments or a fix of failed checks on a ticket, or the work of a standing
 * duty, which has no ticket.
 *
 * A run waits QUEUED, is RUNNING while the agent works and ends in one final
 * state. At most one run of a ticket and at most one run of a duty is QUEUED
 * or RUNNING, which the database enforces, so a ticket never has two writers
 * and a duty is never worked on twice at once. The row outlives its ticket as
 * a record of what the agent did, so ticketId becomes null when the ticket
 * row is removed.
 *
 * Organization, ticket, duty, agent, agent owner and plan version are
 * plain ids, not relations: a run is read and changed alone, and loads no
 * ticket or user, whose soft-deleted rows a relation could not load.
 */
@Entity
@Table(name = "agent_runs", schema = "skills")
@SuperBuilder
@Getter
@Setter
@AllArgsConstructor
@RequiredArgsConstructor
public class AgentRun extends BaseEntity {

    // -------------Atts-----------//

    /**
     * Organization of the ticket or duty; every read is scoped to it.
     */
    @Column(name = "organization_id", nullable = false, updatable = false)
    private UUID organizationId;

    /**
     * Ticket the run works on; null for a run of a duty, and once the ticket
     * row is removed.
     */
    @Column(name = "ticket_id", nullable = true, updatable = false)
    private UUID ticketId;

    /**
     * Standing duty the run works for; set exactly when the kind is DUTY. It
     * tells a run that never had a ticket from one whose ticket was removed.
     */
    @Column(name = "duty_id", nullable = true, updatable = false)
    private UUID dutyId;

    /**
     * Standing duty that started the plan run of a ticket; null for every run no duty started. The run works for the
     * ticket, not for that duty.
     */
    @Column(name = "started_by_duty_id", nullable = true, updatable = false)
    private UUID startedByDutyId;

    /**
     * Agent user that does the run.
     */
    @Column(name = "agent_user_id", nullable = false, updatable = false)
    private UUID agentUserId;

    /**
     * Person who owned the agent when the run was created. An agent can be
     * given to another owner later; the approval check refuses this person
     * as well as the current owner, so handing the agent over does not let
     * its owner at the time approve the run's pull request alone.
     */
    @Column(name = "agent_owner_user_id", nullable = false, updatable = false)
    private UUID agentOwnerUserId;

    /**
     * What the run does.
     */
    @Enumerated(EnumType.STRING)
    @JdbcType(PostgreSQLEnumJdbcType.class)
    @Column(name = "kind", nullable = false, updatable = false)
    private AgentRunKind kind;

    /**
     * Where the run stands.
     */
    @Builder.Default
    @Enumerated(EnumType.STRING)
    @JdbcType(PostgreSQLEnumJdbcType.class)
    @Column(name = "state", nullable = false)
    private AgentRunState state = AgentRunState.QUEUED;

    /**
     * Approved plan a build or fix run works from; null for a plan run, and
     * once the plan row is removed.
     */
    @Column(name = "plan_id", nullable = true, updatable = false)
    private UUID planId;

    /**
     * Review comments a person sent for a fix run, as they read when sent;
     * null for every other run. The brief serves exactly these.
     */
    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "review_comments", columnDefinition = "jsonb", nullable = true, updatable = false)
    private List<AgentReviewComment> reviewComments;

    /**
     * Person who sent the review comments of a fix run; null for every other run.
     */
    @Column(name = "sent_by_user_id", nullable = true, updatable = false)
    private UUID sentByUserId;

    /**
     * Outcome of the last fire of the agent's routine for the run; null
     * before the first fire.
     */
    @Enumerated(EnumType.STRING)
    @JdbcType(PostgreSQLEnumJdbcType.class)
    @Column(name = "fire_status", nullable = true)
    private RoutineFireStatus fireStatus;

    /**
     * Number of times the routine was fired for the run.
     */
    @Builder.Default
    @Column(name = "fire_count", nullable = false)
    private int fireCount = 0;

    /**
     * Time of the last fire; null before the first.
     */
    @Column(name = "fired_at", columnDefinition = "TIMESTAMP WITH TIME ZONE", nullable = true)
    private Instant firedAt;

    /**
     * ID of the session the last fire of the run started, as the routine API names it ({@code session_...}).
     * Only that session may start the run; null when no fire answered with a session.
     */
    @Column(name = "fired_session_id", length = AgentRunConstant.MAX_SESSION_ID_LENGTH, nullable = true)
    private String firedSessionId;

    /**
     * ID of the agent's session that started the run; null until it starts.
     */
    @Column(name = "session_id", length = AgentRunConstant.MAX_SESSION_ID_LENGTH, nullable = true)
    private String sessionId;

    /**
     * Link to the agent's session; null until the run starts.
     */
    @Column(name = "session_url", columnDefinition = "TEXT", nullable = true)
    private String sessionUrl;

    /**
     * Ticket whose open work shares files with this build, which waits
     * QUEUED until that work ends; null when the run waits for no ticket,
     * and once that ticket row is removed.
     */
    @Column(name = "waiting_for_ticket_id", nullable = true)
    private UUID waitingForTicketId;

    /**
     * Reason code of a failed run; null for a run that did not fail.
     */
    @Column(name = "failure_reason", length = AgentRunConstant.MAX_FAILURE_REASON_LENGTH, nullable = true)
    private String failureReason;

    /**
     * Free text that explains the failure; null when none was given.
     */
    @Column(name = "failure_detail", columnDefinition = "TEXT", nullable = true)
    private String failureDetail;

    /**
     * Time by which a started run must finish; null until it starts.
     */
    @Column(name = "deadline_at", columnDefinition = "TIMESTAMP WITH TIME ZONE", nullable = true)
    private Instant deadlineAt;

    /**
     * Time the agent's session started the run; null until then.
     */
    @Column(name = "started_at", columnDefinition = "TIMESTAMP WITH TIME ZONE", nullable = true)
    private Instant startedAt;

    /**
     * Time the run ended in a final state; null while it is open.
     */
    @Column(name = "finished_at", columnDefinition = "TIMESTAMP WITH TIME ZONE", nullable = true)
    private Instant finishedAt;

    /**
     * Ticket title the brief served; null until the run starts. A build or
     * fix run serves the title its approved plan was made from.
     */
    @Column(name = "served_title", columnDefinition = "TEXT", nullable = true)
    private String servedTitle;

    /**
     * Ticket description the brief served; null until the run starts, or
     * when the ticket has none.
     */
    @Column(name = "served_description", columnDefinition = "TEXT", nullable = true)
    private String servedDescription;

    /**
     * SHA-256 of the served ticket text, 64 hexadecimal characters, which
     * tells whether the ticket changed after a plan was made from it; null
     * until the run starts.
     */
    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(name = "served_sha256", length = AgentRunConstant.SHA256_LENGTH, nullable = true)
    private String servedSha256;

    /**
     * Number of the verified release the session printed the run's workflow from, as its CLI reported it
     * when the run started; null until then, and when the session reported none. It is a record of what the
     * session followed, not a gate: the gate is the release check the server makes when the run starts.
     */
    @Column(name = "release_number", nullable = true)
    private Integer releaseNumber;
}
