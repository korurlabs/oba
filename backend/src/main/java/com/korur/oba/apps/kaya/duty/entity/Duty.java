package com.korur.oba.apps.kaya.duty.entity;

// 1. Framework-level

// 2. Third-party
import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.OneToMany;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import lombok.experimental.SuperBuilder;
import org.hibernate.annotations.JdbcType;
import org.hibernate.dialect.type.PostgreSQLEnumJdbcType;

// 3. Java SDK
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kaya.duty.constant.DutyConstant;
import com.korur.oba.apps.kaya.duty.enums.DutyStatus;
import com.korur.oba.dojo.entity.BaseEntity;

/**
 * Purpose:
 * Holds one standing duty, a row of kaya.duties: work an agent repeats on a schedule without a ticket.
 *
 * Bigger picture:
 * The organization, the people, the agent and the repository are plain ids, so a duty loads no row of another domain.
 * A duty is never deleted on its own, because its runs refer to it; deleting the organization removes both.
 *
 * @docType STANDARD
 * @author oba-agent-1
 * @since 2026-12-27
 * @updated 2026-12-27
 */
@Entity
@Table(name = "duties", schema = "kaya")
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

    // -------------Enums-----------//

    @Builder.Default
    @Enumerated(EnumType.STRING)
    @JdbcType(PostgreSQLEnumJdbcType.class)
    @Column(name = "status", nullable = false)
    private DutyStatus status = DutyStatus.STOPPED;

    // -------------Relations-----------//

    // Moments at which the duty is due. Cascade ALL and orphanRemoval, because a schedule exists only for its duty.
    @Builder.Default
    @OneToMany(mappedBy = "duty", cascade = CascadeType.ALL, orphanRemoval = true)
    private List<DutySchedule> schedules = new ArrayList<>();
}
