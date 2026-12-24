package com.korur.oba.apps.kazan.ticket.dto.request;

// 1. Framework-level

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;

// 3. Java SDK
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.ticket.constant.TicketConstant;
import com.korur.oba.apps.kazan.ticket.enums.TicketDrillOutcome;
import com.korur.oba.apps.kazan.ticket.enums.TicketDrillType;
import com.korur.oba.dojo.annotation.NullOrNotBlank;

/**
 * The drill details of a DRILL ticket in a create or update request: the kind of test, the runbook a procedure
 * test follows, the playbook a response exercise works, how often the drill repeats and the five fields of a chaos
 * experiment. Sent only with type DRILL, and always as a whole: a field left out is cleared.
 *
 * Which fields a drill must and may send depends on its type, so only their lengths are checked here; the drill
 * validator refuses a missing field (KAZ_VAL_093) and a field the type does not take (KAZ_VAL_094).
 *
 * @param type            the kind of test
 * @param runbookId       the runbook whose steps a procedure test performs; refused on any other drill type
 * @param playbookId      the playbook a response exercise works, or a chaos experiment's response under test;
 *                        refused on a procedure test
 * @param intervalMonths  months from completion to the next drill, or null for a one-off drill
 * @param hypothesis      the steady state a chaos experiment expects to hold; refused on another drill type
 * @param scope           the targets and environment a chaos experiment may hit
 * @param allowedFaults   the kinds of fault a chaos experiment may inject
 * @param abortConditions when a chaos experiment stops and rolls back
 * @param rollback        how a chaos experiment undoes the fault
 * @param scenario        the situation the drill rehearses, on any drill type; null removes it
 * @param successCriteria what must be true for the drill to count as passed; null removes it
 * @param outcome         how the drill ended, required once the ticket is set to DONE; null while it is not judged
 */
@Schema(description = "Drill details of a DRILL ticket")
public record TicketDrillRequest(

        // The kind of test, which decides the fields the drill needs. A DRILL ticket without it is refused by the
        // drill validator (KAZ_VAL_084), so the client learns that the ticket type needs a drill type.
        @Schema(description = "Drill type: PROCEDURE_TEST, RESPONSE_EXERCISE or CHAOS_EXPERIMENT",
                requiredMode = Schema.RequiredMode.REQUIRED, example = "PROCEDURE_TEST")
        TicketDrillType type,

        // The runbook a procedure test follows; the agent reads its steps from the runbook itself.
        @Schema(description = "Runbook id; required for PROCEDURE_TEST, refused otherwise", nullable = true,
                example = "6a1b2c3d-4e5f-4a6b-8c7d-9e0f1a2b3c4d")
        UUID runbookId,

        // The playbook a response exercise works, or the response a chaos experiment puts under test.
        @Schema(description = "Playbook id; required for RESPONSE_EXERCISE, optional for CHAOS_EXPERIMENT as the "
                + "response under test, refused for PROCEDURE_TEST", nullable = true,
                example = "7b2c3d4e-5f6a-4b7c-9d8e-0f1a2b3c4d5e")
        UUID playbookId,

        // Months from completion to the next drill ticket; null for a one-off drill.
        @Schema(description = "Months from completion to the next drill, 1 to 36; null for a one-off drill",
                nullable = true, example = "6")
        @Min(value = TicketConstant.DRILL_INTERVAL_MONTHS_MIN, message = TicketConstant.DRILL_INTERVAL_MONTHS_MESSAGE)
        @Max(value = TicketConstant.DRILL_INTERVAL_MONTHS_MAX, message = TicketConstant.DRILL_INTERVAL_MONTHS_MESSAGE)
        Integer intervalMonths,

        // The steady state of a chaos experiment and what should stay true.
        @Schema(description = "Hypothesis: the steady state and what should stay true; required for "
                + "CHAOS_EXPERIMENT, refused otherwise", nullable = true,
                example = "Checkout answers 99% of requests within 500 ms while one API pod is down")
        @Size(max = TicketConstant.DRILL_HYPOTHESIS_MAX_LENGTH, message = TicketConstant.DRILL_HYPOTHESIS_SIZE_MESSAGE)
        String hypothesis,

        // The targets and environment the experiment may hit.
        @Schema(description = "Scope: allowed targets and environment; required for CHAOS_EXPERIMENT, refused "
                + "otherwise", nullable = true, example = "API pods in the staging cluster")
        @Size(max = TicketConstant.DRILL_SCOPE_MAX_LENGTH, message = TicketConstant.DRILL_SCOPE_SIZE_MESSAGE)
        String scope,

        // The kinds of fault the experiment may inject.
        @Schema(description = "Allowed faults; required for CHAOS_EXPERIMENT, refused otherwise", nullable = true,
                example = "Kill one pod, add 300 ms latency")
        @Size(max = TicketConstant.DRILL_ALLOWED_FAULTS_MAX_LENGTH,
                message = TicketConstant.DRILL_ALLOWED_FAULTS_SIZE_MESSAGE)
        String allowedFaults,

        // When the experiment stops at once and rolls back.
        @Schema(description = "Abort conditions; required for CHAOS_EXPERIMENT, refused otherwise", nullable = true,
                example = "Error rate above 5% for two minutes")
        @Size(max = TicketConstant.DRILL_ABORT_CONDITIONS_MAX_LENGTH,
                message = TicketConstant.DRILL_ABORT_CONDITIONS_SIZE_MESSAGE)
        String abortConditions,

        // How the experiment undoes the fault.
        @Schema(description = "Rollback; required for CHAOS_EXPERIMENT, refused otherwise", nullable = true,
                example = "Remove the latency rule and scale the deployment back to three pods")
        @Size(max = TicketConstant.DRILL_ROLLBACK_MAX_LENGTH, message = TicketConstant.DRILL_ROLLBACK_SIZE_MESSAGE)
        String rollback,

        // The situation the drill rehearses.
        @Schema(description = "Scenario the drill rehearses, on any drill type; null removes it", nullable = true,
                example = "An attacker deleted the production PostgreSQL server")
        @NullOrNotBlank(message = "Scenario must not be blank")
        @Size(max = TicketConstant.DRILL_SCENARIO_MAX_LENGTH, message = TicketConstant.DRILL_SCENARIO_SIZE_MESSAGE)
        String scenario,

        // What must be true for the drill to count as passed.
        @Schema(description = "Success criteria of the drill, on any drill type; null removes them", nullable = true,
                example = "All rows are back within four hours")
        @NullOrNotBlank(message = "Success criteria must not be blank")
        @Size(max = TicketConstant.DRILL_SUCCESS_CRITERIA_MAX_LENGTH,
                message = TicketConstant.DRILL_SUCCESS_CRITERIA_SIZE_MESSAGE)
        String successCriteria,

        // How the drill ended. A drill is set to DONE only with an outcome (KAZ_VAL_120).
        @Schema(description = "Outcome: PASSED, PARTIALLY_PASSED or FAILED; required to set the ticket to DONE",
                nullable = true, example = "PASSED")
        TicketDrillOutcome outcome
) {
}
