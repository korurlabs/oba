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
import com.korur.oba.apps.skills.agentwork.enums.AgentPullRequestCiState;
import com.korur.oba.apps.skills.agentwork.enums.AgentPullRequestState;
import com.korur.oba.apps.skills.agentwork.enums.AgentRunKind;
import com.korur.oba.dojo.entity.BaseEntity;

/**
 * Entity representing a pull request an agent run opened for a ticket, with
 * the run that opened it, its check verdict, the counters that cap the
 * automatic rounds, the review comments waiting for an active run to end,
 * and the hold that keeps Skills from firing a run itself.
 *
 * The run names exactly which agent opened the pull request, so the approval
 * check refuses the owner of that agent without inferring the agent from the
 * plan. One row exists per pull request, and at most one pull request of a
 * ticket is OPEN. The row is an audit record: the database refuses a hard
 * delete of its ticket, plan or run.
 *
 * Organization, ticket, plan, run and sender are plain ids, not relations, so
 * reading a pull request loads no ticket or user.
 */
@Entity
@Table(name = "agent_pull_requests", schema = "skills")
@SuperBuilder
@Getter
@Setter
@AllArgsConstructor
@RequiredArgsConstructor
public class AgentPullRequest extends BaseEntity {

    // -------------Atts-----------//

    /**
     * Organization of the ticket; every read is scoped to it.
     */
    @Column(name = "organization_id", nullable = false, updatable = false)
    private UUID organizationId;

    /**
     * Ticket the pull request was opened for.
     */
    @Column(name = "ticket_id", nullable = false, updatable = false)
    private UUID ticketId;

    /**
     * Approved plan the pull request was built from.
     */
    @Column(name = "plan_id", nullable = false, updatable = false)
    private UUID planId;

    /**
     * Run that opened the pull request.
     */
    @Column(name = "agent_run_id", nullable = false, updatable = false)
    private UUID agentRunId;

    /**
     * Repository as "owner/name".
     */
    @Column(name = "repository_full_name", length = AgentRunConstant.MAX_REPOSITORY_LENGTH, nullable = false,
            updatable = false)
    private String repositoryFullName;

    /**
     * Pull request number within the repository.
     */
    @Column(name = "number", nullable = false, updatable = false)
    private int number;

    /**
     * Link to the pull request on GitHub.
     */
    @Column(name = "url", columnDefinition = "TEXT", nullable = false, updatable = false)
    private String url;

    /**
     * Branch the pull request merges from.
     */
    @Column(name = "head_branch", length = AgentRunConstant.MAX_HEAD_BRANCH_LENGTH, nullable = false,
            updatable = false)
    private String headBranch;

    /**
     * Head commit SHA, 40 hexadecimal characters; null until known.
     */
    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(name = "head_sha", length = AgentRunConstant.COMMIT_SHA_LENGTH, nullable = true)
    private String headSha;

    /**
     * GitHub login that opened the pull request; null until known.
     */
    @Column(name = "author_login", length = AgentRunConstant.MAX_AUTHOR_LOGIN_LENGTH, nullable = true)
    private String authorLogin;

    /**
     * State of the pull request on GitHub.
     */
    @Builder.Default
    @Enumerated(EnumType.STRING)
    @JdbcType(PostgreSQLEnumJdbcType.class)
    @Column(name = "state", nullable = false)
    private AgentPullRequestState state = AgentPullRequestState.OPEN;

    /**
     * Verdict of the workflow runs on the head.
     */
    @Builder.Default
    @Enumerated(EnumType.STRING)
    @JdbcType(PostgreSQLEnumJdbcType.class)
    @Column(name = "ci_state", nullable = false)
    private AgentPullRequestCiState ciState = AgentPullRequestCiState.PENDING;

    /**
     * Number of runs fired to fix failed checks.
     */
    @Builder.Default
    @Column(name = "ci_rounds_used", nullable = false)
    private int ciRoundsUsed = 0;

    /**
     * Number of pushes GitHub reported on the pull request since it was
     * linked, capped by the loop's maximum.
     */
    @Builder.Default
    @Column(name = "fix_runs_used", nullable = false)
    private int fixRunsUsed = 0;

    /**
     * Time of the last review event that counts towards a fix; null before
     * the first.
     */
    @Column(name = "last_counting_event_at", columnDefinition = "TIMESTAMP WITH TIME ZONE", nullable = true)
    private Instant lastCountingEventAt;

    /**
     * Whether a person sent review comments while a run of the ticket was
     * active, so a fix run follows when that run ends.
     */
    @Builder.Default
    @Column(name = "fix_pending", nullable = false)
    private boolean fixPending = false;

    /**
     * Review comments of a pending send, as they read when sent; null when
     * no send is pending.
     */
    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "pending_review_comments", columnDefinition = "jsonb", nullable = true)
    private List<AgentReviewComment> pendingReviewComments;

    /**
     * Person who made the pending send; null when no send is pending.
     */
    @Column(name = "pending_sent_by_user_id", nullable = true)
    private UUID pendingSentByUserId;

    /**
     * Time the current head was pushed; null until known.
     */
    @Column(name = "head_pushed_at", columnDefinition = "TIMESTAMP WITH TIME ZONE", nullable = true)
    private Instant headPushedAt;

    /**
     * Kind of the run Skills holds instead of firing it, because the pull
     * request changes agent configuration; null when no run is held.
     */
    @Enumerated(EnumType.STRING)
    @JdbcType(PostgreSQLEnumJdbcType.class)
    @Column(name = "held_run_kind", nullable = true)
    private AgentRunKind heldRunKind;

    /**
     * Agent configuration paths that caused the hold; null when no run is held.
     *
     * An array rather than a List, for the reason given on
     * {@link AgentPlanVersion#getFileScope()}.
     */
    @Column(name = "held_paths", columnDefinition = "TEXT[]", nullable = true)
    private String[] heldPaths;

    /**
     * Head commit SHA on which Skills last reported merge conflicts; null before the first report. A head
     * equal to it is not reported again, and a new head with conflicts is.
     */
    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(name = "conflict_head_sha", length = AgentRunConstant.COMMIT_SHA_LENGTH, nullable = true)
    private String conflictHeadSha;

    /**
     * First head commit SHA on which Skills found the pull request changing agent configuration; null while
     * no head did. Never cleared: once set, the agent's pushes to the pull request are refused and every
     * later head gets the failing agent configuration check as well.
     */
    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(name = "agent_config_head_sha", length = AgentRunConstant.COMMIT_SHA_LENGTH, nullable = true)
    private String agentConfigHeadSha;

    /**
     * Time Skills last allowed the agent a push to the head branch; null before the first allowance. A
     * counted head move needs an allowance given since the move before it.
     */
    @Column(name = "push_allowed_at", columnDefinition = "TIMESTAMP WITH TIME ZONE", nullable = true)
    private Instant pushAllowedAt;

    /**
     * First head commit SHA that reached the pull request without an allowance given since the move before
     * it; null while every counted move was allowed. Never cleared: that head and every later head get the
     * failing push check.
     */
    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(name = "unchecked_push_head_sha", length = AgentRunConstant.COMMIT_SHA_LENGTH, nullable = true)
    private String uncheckedPushHeadSha;

    /**
     * Head commit SHA GitHub last reported that Skills could not check, because the read of its changed files
     * failed; null while every head Skills saw was checked. While it is set, the agent's pushes are refused;
     * the sweep clears it once a read of the head GitHub shows succeeds.
     */
    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(name = "not_checked_head_sha", length = AgentRunConstant.COMMIT_SHA_LENGTH, nullable = true)
    private String notCheckedHeadSha;

    /**
     * Head commit SHA the reviewer agent was last asked to review, by a GitHub delivery or by the sweep; null
     * before the first ask. A head asked for recently is not asked for again before its wait has passed.
     */
    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(name = "review_fired_head_sha", length = AgentRunConstant.COMMIT_SHA_LENGTH, nullable = true)
    private String reviewFiredHeadSha;

    /**
     * Time of the last ask for a review of {@link #reviewFiredHeadSha}; null before the first ask.
     */
    @Column(name = "review_fired_at", columnDefinition = "TIMESTAMP WITH TIME ZONE", nullable = true)
    private Instant reviewFiredAt;

    /**
     * Number of asks for a review of {@link #reviewFiredHeadSha}; an ask for another head starts again at 1. A
     * head asked for as often as allowed is left to a person.
     */
    @Builder.Default
    @Column(name = "review_fire_count", nullable = false)
    private int reviewFireCount = 0;

    /**
     * Head commit SHA the reviewer agent last posted its verdict on through Skills; null while it posted none.
     * A head with a verdict is never asked for again.
     */
    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(name = "reviewed_head_sha", length = AgentRunConstant.COMMIT_SHA_LENGTH, nullable = true)
    private String reviewedHeadSha;

    /**
     * GitHub link of the reviewer agent's last verdict when it was a request for changes; null after an approval
     * or before a verdict.
     */
    @Column(name = "changes_requested_url", columnDefinition = "TEXT", nullable = true)
    private String changesRequestedUrl;

    /**
     * Last head commit SHA reported as not fitting the folder the repository's review entry names; null before
     * the first report. It stops only a second ticket comment and check run for that head, never the judging
     * of the head or turning its automatic merge off.
     */
    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(name = "folder_refused_head_sha", length = AgentRunConstant.COMMIT_SHA_LENGTH, nullable = true)
    private String folderRefusedHeadSha;

    /** Last head reported for an open code quality warning, so it is not reported again; null before the first. */
    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(name = "code_quality_head_sha", length = AgentRunConstant.COMMIT_SHA_LENGTH, nullable = true)
    private String codeQualityHeadSha;

    /** Head the four merge retry values below belong to; null before a head was first seen stuck. */
    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(name = "merge_stuck_head_sha", length = AgentRunConstant.COMMIT_SHA_LENGTH, nullable = true)
    private String mergeStuckHeadSha;

    /** First sighting of the head stuck outside the merge queue, or the last attempt; null while not stuck. */
    @Column(name = "merge_stuck_since", columnDefinition = "TIMESTAMP WITH TIME ZONE", nullable = true)
    private Instant mergeStuckSince;

    /** Attempts to get the head into the merge queue. */
    @Builder.Default
    @Column(name = "merge_retry_count", nullable = false)
    private int mergeRetryCount = 0;

    /** Whether an attempt began and its end is not stored. */
    @Builder.Default
    @Column(name = "merge_retry_open", nullable = false)
    private boolean mergeRetryOpen = false;

    /** Whether the head was left to a person, so the sweep does nothing more for it. */
    @Builder.Default
    @Column(name = "merge_left_to_person", nullable = false)
    private boolean mergeLeftToPerson = false;
}
