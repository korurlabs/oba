package com.korur.oba.apps.skills.duty.entity;

// 1. Framework-level

// 2. Third-party
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import lombok.experimental.SuperBuilder;
import org.hibernate.annotations.JdbcType;
import org.hibernate.dialect.type.PostgreSQLEnumJdbcType;

// 3. Java SDK
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.skills.duty.constant.DutyConstant;
import com.korur.oba.apps.skills.duty.enums.DutyStatus;
import com.korur.oba.dojo.entity.BaseEntity;

/**
 * Purpose:
 * Holds one standing duty, a row of skills.duties: work an agent repeats on a schedule without a ticket.
 *
 * Bigger picture:
 * The organization, the people, the agent and the repository are plain ids, so a duty loads no row of another domain.
 * A duty is never deleted on its own, because its runs refer to it; deleting the organization removes both.
 *
 * @docType STANDARD
 * @author oba-agent-1
 * @since 2026-12-27
 * @updated 2026-12-30
 */
@Entity
@Table(name = "duties", schema = "skills")
@SuperBuilder
@Getter
@Setter
@AllArgsConstructor
@NoArgsConstructor
public class Duty extends BaseEntity {

    // -------------Atts-----------//

    // Organization that owns the duty, set once on create.
    @Column(name = "organization_id", nullable = false, updatable = false)
    private UUID organizationId;

    @Column(name = "name", length = DutyConstant.NAME_MAX_LENGTH, nullable = false)
    private String name;

    // What the agent must achieve, in the words of the person who wrote the duty.
    @Column(name = "goal", length = DutyConstant.GOAL_MAX_LENGTH, nullable = false)
    private String goal;

    // Name of the workflow a run follows, never a path: lower-case letters, digits and hyphens, by a check constraint.
    @Column(name = "workflow_name", length = DutyConstant.WORKFLOW_NAME_MAX_LENGTH, nullable = false)
    private String workflowName;

    // Most runs the duty may start in one day, 1 to 10.
    @Column(name = "max_runs_per_day", nullable = false)
    private int maxRunsPerDay;

    // Most plan runs of tickets the duty may start in one week, 0 to 20; 0 lets it start none.
    @Column(name = "max_ticket_starts_per_week", nullable = false)
    private int maxTicketStartsPerWeek;

    // Agent user that does the runs.
    @Column(name = "agent_user_id", nullable = false)
    private UUID agentUserId;

    // Person who is told when the duty needs attention.
    @Column(name = "named_user_id", nullable = false)
    private UUID namedUserId;

    // Person who approved that the duty runs.
    @Column(name = "approver_user_id", nullable = false)
    private UUID approverUserId;

    // Repository the runs work in.
    @Column(name = "repository_id", nullable = false)
    private UUID repositoryId;

    // Optimistic lock: every write that changes the row raises it, so a change based on an older copy can be told apart.
    // No code and no request value sets it.
    @Version
    @Column(name = "version", nullable = false)
    private long version;

    // -------------Enums-----------//

    @Builder.Default
    @Enumerated(EnumType.STRING)
    @JdbcType(PostgreSQLEnumJdbcType.class)
    @Column(name = "status", nullable = false)
    private DutyStatus status = DutyStatus.STOPPED;

    // -------------Timestamps-----------//

    // Time of day in UTC at which the duty is due, once a day.
    @Column(name = "start_time", nullable = false)
    private LocalTime startTime;

    // Calendar day in UTC from which the duty is due, so days it was stopped are not caught up.
    // Null for a duty without a recorded start.
    @Column(name = "due_from", nullable = true)
    private LocalDate dueFrom;

    // Calendar day in UTC whose daily start is settled, null until a day is settled.
    // The entity never writes it, so a save of an older copy of the duty cannot bring an earlier day back.
    @Column(name = "last_run_day", nullable = true, insertable = false, updatable = false)
    @Setter(AccessLevel.NONE)
    private LocalDate lastRunDay;

    // Latest calendar day in UTC on which the server checked the duty for a day without a run, null if never checked
    // or cleared since. Settling never moves it back, only the clear of all checked days removes it.
    // The entity never writes it, so a save of an older copy of the duty cannot bring an earlier or cleared day back.
    @Column(name = "last_checked_day", nullable = true, insertable = false, updatable = false)
    @Setter(AccessLevel.NONE)
    private LocalDate lastCheckedDay;
}
