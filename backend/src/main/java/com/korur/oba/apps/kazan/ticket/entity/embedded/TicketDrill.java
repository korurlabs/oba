package com.korur.oba.apps.kazan.ticket.entity.embedded;

// 1. Framework-level
import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;

// 2. Third-party
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.JdbcType;
import org.hibernate.dialect.type.PostgreSQLEnumJdbcType;

// 3. Java SDK
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.ticket.constant.TicketConstant;
import com.korur.oba.apps.kazan.ticket.enums.TicketDrillOutcome;
import com.korur.oba.apps.kazan.ticket.enums.TicketDrillType;

/**
 * What makes a ticket a drill: the kind of test, the runbook a procedure test follows, the playbook a response
 * exercise works, the experiment a chaos experiment runs, how often it repeats and the drill ticket it follows up.
 * Null on every ticket that is not of type DRILL: Hibernate loads an embedded value whose columns are all null as
 * null, and the checks on the tickets table keep the drill type set exactly on a DRILL ticket, the runbook exactly
 * on a procedure test, the playbook on a response exercise and at most on a chaos experiment, the five experiment
 * fields exactly on a chaos experiment, and the interval and the previous ticket empty on any other ticket.
 *
 * The experiment (hypothesis, scope, allowed faults, abort conditions, rollback) is text for the agent that plans
 * the chaos experiment and for the person who approves that plan; the server checks only that each is present.
 * The runbook, the playbook and the previous ticket are plain ids, not relations, so loading a ticket adds no
 * join. The due
 * date, the board, the control, the assignees and the reviewers of a drill are the ticket's own.
 */
@Embeddable
@Getter
@Setter
@Builder
@AllArgsConstructor
@NoArgsConstructor
public class TicketDrill {

    /**
     * The kind of test, which decides whether the drill names a runbook or states an experiment.
     */
    @Enumerated(EnumType.STRING)
    @JdbcType(PostgreSQLEnumJdbcType.class)
    @Column(name = "drill_type", nullable = true)
    private TicketDrillType type;

    /**
     * The runbook whose steps a procedure test performs; a live runbook of the ticket's organization when it is
     * set. Null on a chaos experiment, which names none.
     */
    @Column(name = "drill_runbook_id", nullable = true)
    private UUID runbookId;

    /**
     * The playbook a response exercise works, or the response a chaos experiment puts under test; a live playbook
     * of the ticket's organization when it is set. Required on a response exercise, optional on a chaos experiment
     * and null on a procedure test.
     */
    @Column(name = "drill_playbook_id", nullable = true)
    private UUID playbookId;

    /**
     * The steady state of a chaos experiment and what should stay true while the fault is injected. Null on any
     * other drill type.
     */
    @Column(name = "drill_hypothesis", length = TicketConstant.DRILL_HYPOTHESIS_MAX_LENGTH, nullable = true)
    private String hypothesis;

    /**
     * The targets and environment a chaos experiment may hit, non-production at first. The agent picks the
     * concrete target within it while planning. Null on any other drill type.
     */
    @Column(name = "drill_scope", length = TicketConstant.DRILL_SCOPE_MAX_LENGTH, nullable = true)
    private String scope;

    /**
     * The kinds of fault a chaos experiment may inject; the agent picks one while planning. Null on any other
     * drill type.
     */
    @Column(name = "drill_allowed_faults", length = TicketConstant.DRILL_ALLOWED_FAULTS_MAX_LENGTH,
            nullable = true)
    private String allowedFaults;

    /**
     * The conditions under which a chaos experiment stops at once and rolls back. Null on any other drill type.
     */
    @Column(name = "drill_abort_conditions", length = TicketConstant.DRILL_ABORT_CONDITIONS_MAX_LENGTH,
            nullable = true)
    private String abortConditions;

    /**
     * How a chaos experiment undoes the injected fault. Null on any other drill type.
     */
    @Column(name = "drill_rollback", length = TicketConstant.DRILL_ROLLBACK_MAX_LENGTH, nullable = true)
    private String rollback;

    /**
     * The situation the drill rehearses; null when none is written.
     */
    @Column(name = "drill_scenario", length = TicketConstant.DRILL_SCENARIO_MAX_LENGTH, nullable = true)
    private String scenario;

    /**
     * What must be true for the drill to count as passed; null when none is written.
     */
    @Column(name = "drill_success_criteria", length = TicketConstant.DRILL_SUCCESS_CRITERIA_MAX_LENGTH,
            nullable = true)
    private String successCriteria;

    /**
     * How the drill ended against its success criteria; null until it is judged. A drill ticket reaches DONE only
     * with an outcome, and the next ticket of a series starts without one.
     */
    @Enumerated(EnumType.STRING)
    @JdbcType(PostgreSQLEnumJdbcType.class)
    @Column(name = "drill_outcome", nullable = true)
    private TicketDrillOutcome outcome;

    /**
     * Months from the completion of this drill to the due date of the next one, 1 to 36; null for a one-off
     * drill, which opens no next ticket.
     */
    @Column(name = "drill_interval_months", nullable = true)
    private Integer intervalMonths;

    /**
     * The drill ticket whose completion opened this one; null on the first ticket of a series. Set only when
     * the next drill ticket is opened, so the chain of tickets stays the drill's history.
     */
    @Column(name = "drill_previous_ticket_id", nullable = true, updatable = false)
    private UUID previousTicketId;
}
