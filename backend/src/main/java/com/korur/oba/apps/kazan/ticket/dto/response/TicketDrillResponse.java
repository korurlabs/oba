package com.korur.oba.apps.kazan.ticket.dto.response;

// 1. Framework-level

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;

// 3. Java SDK
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.ticket.enums.TicketDrillOutcome;
import com.korur.oba.apps.kazan.ticket.enums.TicketDrillType;

/**
 * The drill details of a DRILL ticket in its detail, with the runbook or playbook and the neighbouring tickets of
 * its series named, so the detail can link to them.
 *
 * @param type              the kind of test
 * @param runbookId         the runbook a procedure test follows, or null on another drill type
 * @param runbookKey        the runbook key, or null when the runbook was deleted
 * @param runbookTitle      the runbook title, or null when the runbook was deleted
 * @param playbookId        the playbook a response exercise works or a chaos experiment puts under test, or null
 * @param playbookKey       the playbook key, or null when there is none or it was deleted
 * @param playbookTitle     the playbook title, or null when there is none or it was deleted
 * @param intervalMonths    months from completion to the next drill, or null for a one-off drill
 * @param previousTicketId  the drill ticket whose completion opened this one, or null
 * @param previousTicketKey the previous ticket's key, or null when there is none or it was deleted
 * @param nextTicketId      the live drill ticket this one's completion opened, or null
 * @param nextTicketKey     the next ticket's key, or null
 * @param hypothesis        the hypothesis of a chaos experiment, or null on another drill type
 * @param scope             the scope of a chaos experiment, or null
 * @param allowedFaults     the allowed faults of a chaos experiment, or null
 * @param abortConditions   the abort conditions of a chaos experiment, or null
 * @param rollback          the rollback of a chaos experiment, or null
 * @param scenario          the situation the drill rehearses, or null
 * @param successCriteria   what must be true for the drill to count as passed, or null
 * @param outcome           how the drill ended, or null while it is not judged
 */
@Builder
@Schema(description = "Drill details of a DRILL ticket")
public record TicketDrillResponse(

        @Schema(description = "Drill type: PROCEDURE_TEST, RESPONSE_EXERCISE or CHAOS_EXPERIMENT", example = "PROCEDURE_TEST")
        TicketDrillType type,

        @Schema(description = "Runbook id; set only on a procedure test", nullable = true,
                example = "6a1b2c3d-4e5f-4a6b-8c7d-9e0f1a2b3c4d")
        UUID runbookId,

        @Schema(description = "Runbook key; null when the runbook was deleted", nullable = true, example = "KRBK-03")
        String runbookKey,

        @Schema(description = "Runbook title; null when the runbook was deleted", nullable = true,
                example = "Backup restore")
        String runbookTitle,

        @Schema(description = "Playbook id; set on a response exercise, optional on a chaos experiment",
                nullable = true, example = "7b2c3d4e-5f6a-4b7c-9d8e-0f1a2b3c4d5e")
        UUID playbookId,

        @Schema(description = "Playbook key; null when there is none or it was deleted", nullable = true,
                example = "KPBK-02")
        String playbookKey,

        @Schema(description = "Playbook title; null when there is none or it was deleted", nullable = true,
                example = "Ransomware response")
        String playbookTitle,

        @Schema(description = "Months from completion to the next drill; null for a one-off drill", nullable = true,
                example = "6")
        Integer intervalMonths,

        @Schema(description = "Drill ticket whose completion opened this one", nullable = true,
                example = "1a2b3c4d-5e6f-4a7b-8c9d-0e1f2a3b4c5d")
        UUID previousTicketId,

        @Schema(description = "Key of the previous drill ticket", nullable = true, example = "OPS-41")
        String previousTicketKey,

        @Schema(description = "Drill ticket this one's completion opened", nullable = true,
                example = "2b3c4d5e-6f7a-4b8c-9d0e-1f2a3b4c5d6e")
        UUID nextTicketId,

        @Schema(description = "Key of the next drill ticket", nullable = true, example = "OPS-87")
        String nextTicketKey,

        @Schema(description = "Hypothesis of a chaos experiment; null on another drill type", nullable = true,
                example = "Checkout answers 99% of requests within 500 ms while one API pod is down")
        String hypothesis,

        @Schema(description = "Scope of a chaos experiment; null on another drill type", nullable = true,
                example = "API pods in the staging cluster")
        String scope,

        @Schema(description = "Allowed faults of a chaos experiment; null on another drill type", nullable = true,
                example = "Kill one pod, add 300 ms latency")
        String allowedFaults,

        @Schema(description = "Abort conditions of a chaos experiment; null on another drill type", nullable = true,
                example = "Error rate above 5% for two minutes")
        String abortConditions,

        @Schema(description = "Rollback of a chaos experiment; null on another drill type", nullable = true,
                example = "Remove the latency rule and scale the deployment back to three pods")
        String rollback,

        @Schema(description = "Scenario the drill rehearses", nullable = true,
                example = "An attacker deleted the production PostgreSQL server")
        String scenario,

        @Schema(description = "Success criteria of the drill", nullable = true,
                example = "All rows are back within four hours")
        String successCriteria,

        @Schema(description = "Outcome: PASSED, PARTIALLY_PASSED or FAILED; null while the drill is not judged",
                nullable = true, example = "PASSED")
        TicketDrillOutcome outcome
) {
}
