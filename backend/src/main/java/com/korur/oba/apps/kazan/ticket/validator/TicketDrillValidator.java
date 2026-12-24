package com.korur.oba.apps.kazan.ticket.validator;

// 1. Framework-level
import org.springframework.stereotype.Component;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.exception.ExceptionDomainKazanError;
import com.korur.oba.apps.kazan.playbook.service.PlaybookQueryService;
import com.korur.oba.apps.kazan.runbook.service.RunbookQueryService;
import com.korur.oba.apps.kazan.ticket.constant.TicketConstant;
import com.korur.oba.apps.kazan.ticket.constant.TicketExceptionLogConstant;
import com.korur.oba.apps.kazan.ticket.dto.request.TicketDrillRequest;
import com.korur.oba.apps.kazan.ticket.entity.Ticket;
import com.korur.oba.apps.kazan.ticket.entity.embedded.TicketDrill;
import com.korur.oba.apps.kazan.ticket.enums.TicketDrillType;
import com.korur.oba.apps.kazan.ticket.enums.TicketStatus;
import com.korur.oba.apps.kazan.ticket.enums.TicketType;
import com.korur.oba.dojo.exception.internal.business.ValidationException;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;

/**
 * Checks the drill details a ticket create or update sends.
 *
 * Only a DRILL ticket carries drill details, and it needs its drill type. The type decides the rest: a procedure
 * test names a runbook and no playbook, a response exercise names a playbook and no runbook, a chaos experiment
 * states its five experiment fields, names no runbook and may name a playbook as the response under test; no
 * type but the chaos experiment states an experiment. A field the type needs and misses, or one it does not take,
 * is refused naming the fields, never dropped silently. The runbook and the playbook must be live ones of the
 * ticket's organization. Kept apart from {@link TicketValidator}, which the ticket query service uses, so the
 * ticket reads gain no dependency on this write path.
 */
@Component
@RequiredArgsConstructor
public class TicketDrillValidator {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(TicketDrillValidator.class);

    // Answers which runbook IDs are live runbooks of the organization.
    private final RunbookQueryService runbookQueryService;

    // Answers which playbook IDs are live playbooks of the organization.
    private final PlaybookQueryService playbookQueryService;

    private final LoggingService loggingService;

    /**
     * Refuses drill details on a ticket that is no DRILL ticket, and a DRILL ticket without its drill type.
     *
     * On an update that leaves the drill details out, the stored ones count, so a DRILL ticket keeps them.
     *
     * @param type        the ticket's type once the write is applied
     * @param drill       the drill details the write sends, or null
     * @param storedDrill the drill details the ticket holds, or null on create and on a ticket without them
     * @throws ValidationException 422 KAZ_VAL_085 for drill details on another type, 422 KAZ_VAL_084 for a DRILL
     *                             ticket without its drill type
     */
    public void ensureDrillDetailsMatchType(TicketType type, TicketDrillRequest drill, TicketDrill storedDrill) {
        // Another type carries no drill details at all.
        if (type != TicketType.DRILL) {
            ensureNoDrillDetails(type, drill);
            return;
        }
        // A DRILL ticket keeps its stored details when the write leaves them out.
        if (drill == null && storedDrill != null) {
            return;
        }
        // A DRILL ticket is a test of some kind, so it cannot be without its drill type.
        if (drill == null || drill.type() == null) {
            loggingService.error(LOG_PREFIX, LogLayer.VALIDATOR, TicketExceptionLogConstant.TICKET_DRILL_REQUIRED);
            throw new ValidationException(ExceptionDomainKazanError.VAL_TICKET_DRILL_REQUIRED,
                    Map.of(TicketConstant.FIELD_DRILL, TicketType.DRILL.name()));
        }
    }

    /**
     * Refuses drill details whose fields do not fit their drill type: first the fields the type requires that are
     * missing or blank, then the fields the type does not take that are sent. A procedure test requires its
     * runbook and takes no playbook and no experiment field; a response exercise requires its playbook and takes no
     * runbook and no experiment field; a chaos experiment requires all five experiment fields, takes no runbook and
     * takes a playbook or none. Since the drill details are a full replacement, a move to another type sends only that type's
     * fields, and the server never drops a forbidden one for the client.
     *
     * @param drill the drill details the write sends; null, or without a type, needs no check here
     * @throws ValidationException 422 KAZ_VAL_093 naming the missing fields, 422 KAZ_VAL_094 naming the fields
     *                             the type does not take, both in request order with the drill type
     */
    public void ensureDrillFieldsMatchType(TicketDrillRequest drill) {
        // A write without drill details, or without a type, is answered by ensureDrillDetailsMatchType.
        if (drill == null || drill.type() == null) {
            return;
        }
        // The fields the type needs that the write leaves out or sends blank.
        List<String> missingFields = findMissingFields(drill);
        if (!missingFields.isEmpty()) {
            loggingService.error(LOG_PREFIX, LogLayer.VALIDATOR,
                    TicketExceptionLogConstant.TICKET_DRILL_FIELDS_REQUIRED, drill.type(), missingFields);
            throw new ValidationException(ExceptionDomainKazanError.VAL_TICKET_DRILL_FIELDS_REQUIRED,
                    Map.of(TicketConstant.FIELD_TYPE, drill.type().name(),
                            TicketConstant.FIELD_FIELDS, missingFields));
        }
        // The fields the type does not take that the write sends anyway.
        List<String> forbiddenFields = findForbiddenFields(drill);
        if (!forbiddenFields.isEmpty()) {
            loggingService.error(LOG_PREFIX, LogLayer.VALIDATOR,
                    TicketExceptionLogConstant.TICKET_DRILL_FIELDS_NOT_ALLOWED, drill.type(), forbiddenFields);
            throw new ValidationException(ExceptionDomainKazanError.VAL_TICKET_DRILL_FIELDS_NOT_ALLOWED,
                    Map.of(TicketConstant.FIELD_TYPE, drill.type().name(),
                            TicketConstant.FIELD_FIELDS, forbiddenFields));
        }
    }

    /**
     * Refuses a runbook that is no live runbook of the organization, so a procedure test always follows one.
     *
     * @param organizationId the organization of the ticket
     * @param drill          the drill details the write sends; null, or without a runbook, needs no check
     * @throws ValidationException 422 KAZ_VAL_081 naming the runbook ID
     */
    public void ensureRunbookUsable(UUID organizationId, TicketDrillRequest drill) {
        // A write without drill details, or a chaos experiment, names no runbook.
        if (drill == null || drill.runbookId() == null) {
            return;
        }
        Map<UUID, String> liveRunbooks = runbookQueryService.getKeysByIds(organizationId,
                List.of(drill.runbookId()));
        // The runbook is a live runbook of the organization, so the drill may follow it.
        if (liveRunbooks.containsKey(drill.runbookId())) {
            return;
        }
        loggingService.error(LOG_PREFIX, LogLayer.VALIDATOR, TicketExceptionLogConstant.TICKET_DRILL_RUNBOOK_NOT_FOUND,
                drill.runbookId(), organizationId);
        throw new ValidationException(ExceptionDomainKazanError.VAL_RUNBOOK_NOT_FOUND,
                Map.of(TicketConstant.FIELD_RUNBOOK_ID, drill.runbookId()));
    }

    /**
     * Refuses a playbook that is no live playbook of the organization, so a response exercise, or a chaos
     * experiment that names its response under test, always works one.
     *
     * @param organizationId the organization of the ticket
     * @param drill          the drill details the write sends; null, or without a playbook, needs no check
     * @throws ValidationException 422 KAZ_VAL_095 naming the playbook ID
     */
    public void ensurePlaybookUsable(UUID organizationId, TicketDrillRequest drill) {
        // A write without drill details, or a drill that names no playbook, needs no read.
        if (drill == null || drill.playbookId() == null) {
            return;
        }
        Map<UUID, String> livePlaybooks = playbookQueryService.getKeysByIds(organizationId,
                List.of(drill.playbookId()));
        // The playbook is a live playbook of the organization, so the drill may work it.
        if (livePlaybooks.containsKey(drill.playbookId())) {
            return;
        }
        loggingService.error(LOG_PREFIX, LogLayer.VALIDATOR, TicketExceptionLogConstant.TICKET_PLAYBOOK_NOT_FOUND,
                drill.playbookId(), organizationId);
        throw new ValidationException(ExceptionDomainKazanError.VAL_PLAYBOOK_NOT_FOUND,
                Map.of(TicketConstant.FIELD_PLAYBOOK_ID, drill.playbookId()));
    }

    /**
     * Refuses a runbook an update names in place of the stored one when it is no live runbook of the organization.
     *
     * A full update sends the drill details back every time, so the runbook the ticket already follows stays
     * without a check, also once it is no longer live.
     *
     * @param organizationId the organization of the ticket
     * @param drill          the drill details the update sends; null, or without a runbook, needs no check
     * @param storedDrill    the drill details stored on the ticket; null when it has none
     * @throws ValidationException 422 KAZ_VAL_081 naming the runbook ID
     */
    public void ensureChangedRunbookUsable(UUID organizationId, TicketDrillRequest drill, TicketDrill storedDrill) {
        // The update keeps the runbook the ticket already follows.
        if (drill != null && storedDrill != null && Objects.equals(drill.runbookId(), storedDrill.getRunbookId())) {
            return;
        }
        ensureRunbookUsable(organizationId, drill);
    }

    /**
     * Refuses a playbook an update names in place of the stored one when it is no live playbook of the
     * organization.
     *
     * A full update sends the drill details back every time, so the playbook the drill already works stays
     * without a check, also once it is no longer live.
     *
     * @param organizationId the organization of the ticket
     * @param drill          the drill details the update sends; null, or without a playbook, needs no check
     * @param storedDrill    the drill details stored on the ticket; null when it has none
     * @throws ValidationException 422 KAZ_VAL_095 naming the playbook ID
     */
    public void ensureChangedPlaybookUsable(UUID organizationId, TicketDrillRequest drill, TicketDrill storedDrill) {
        // The update keeps the playbook the drill already works.
        if (drill != null && storedDrill != null
                && Objects.equals(drill.playbookId(), storedDrill.getPlaybookId())) {
            return;
        }
        ensurePlaybookUsable(organizationId, drill);
    }

    /**
     * Refuses to set a drill to DONE while its outcome is not recorded, so a finished drill always says how it
     * ended.
     *
     * A drill that was DONE already stays editable without an outcome, so drills closed before outcomes existed
     * are not locked. A ticket that is no drill passes.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-24
     * @updated 2026-12-24
     * @param ticket         the ticket with the write applied
     * @param previousStatus the stored status before the write, or null on create
     * @throws ValidationException 422 KAZ_VAL_120 for a drill without its outcome
     */
    public void ensureDrillCanBeClosed(Ticket ticket, TicketStatus previousStatus) {
        // Only the move to DONE closes a ticket.
        if (ticket.getStatus() != TicketStatus.DONE || previousStatus == TicketStatus.DONE) {
            return;
        }
        // Another ticket has no outcome to record.
        if (ticket.getType() != TicketType.DRILL || hasOutcome(ticket.getDrill())) {
            return;
        }
        loggingService.info(LOG_PREFIX, LogLayer.VALIDATOR,
                TicketExceptionLogConstant.TICKET_NOT_DONE_DRILL_OUTCOME_MISSING, ticket.getId());
        throw new ValidationException(ExceptionDomainKazanError.VAL_DRILL_CLOSE_REQUIRES_OUTCOME);
    }

    /**
     * Whether a drill says how it ended. {@link #ensureDrillCanBeClosed} refuses a person's close without it; the
     * move a merged agent pull request asks for must not throw, so it asks this instead and leaves the drill open
     * for a person to judge.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-24
     * @updated 2026-12-24
     * @param ticket the drill ticket
     * @return true when the outcome is recorded; false otherwise, which is logged
     */
    public boolean isDrillOutcomeRecorded(Ticket ticket) {
        // A judged drill may close.
        if (hasOutcome(ticket.getDrill())) {
            return true;
        }
        loggingService.warn(LOG_PREFIX, LogLayer.VALIDATOR,
                TicketExceptionLogConstant.TICKET_NOT_DONE_DRILL_OUTCOME_MISSING, ticket.getId());
        return false;
    }

    /**
     * Whether the drill details say how the drill ended.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-24
     * @updated 2026-12-24
     */
    private static boolean hasOutcome(TicketDrill drill) {
        return drill != null && drill.getOutcome() != null;
    }

    /**
     * Refuses drill details sent for a ticket of another type.
     */
    private void ensureNoDrillDetails(TicketType type, TicketDrillRequest drill) {
        // Nothing of a drill is sent, so the ticket stays an ordinary ticket.
        if (drill == null) {
            return;
        }
        loggingService.error(LOG_PREFIX, LogLayer.VALIDATOR, TicketExceptionLogConstant.TICKET_DRILL_NOT_ALLOWED,
                type);
        throw new ValidationException(ExceptionDomainKazanError.VAL_TICKET_DRILL_NOT_ALLOWED,
                Map.of(TicketConstant.FIELD_TYPE, String.valueOf(type)));
    }

    /**
     * The fields the drill's type requires that are null or blank, in request order.
     */
    private static List<String> findMissingFields(TicketDrillRequest drill) {
        List<String> missingFields = new ArrayList<>();
        // A procedure test carries out one runbook.
        if (drill.type() == TicketDrillType.PROCEDURE_TEST && drill.runbookId() == null) {
            missingFields.add(TicketConstant.FIELD_RUNBOOK_ID);
        }
        // A response exercise rehearses a whole response, which one playbook describes.
        if (drill.type() == TicketDrillType.RESPONSE_EXERCISE && drill.playbookId() == null) {
            missingFields.add(TicketConstant.FIELD_PLAYBOOK_ID);
        }
        // A chaos experiment states every part of its experiment, so the approver reads each one. A blank field
        // counts as missing, since the database refuses a blank experiment field too.
        if (drill.type() != TicketDrillType.CHAOS_EXPERIMENT) {
            return missingFields;
        }
        // The hypothesis says what the system is expected to keep doing under the fault.
        if (drill.hypothesis() == null || drill.hypothesis().isBlank()) {
            missingFields.add(TicketConstant.FIELD_HYPOTHESIS);
        }
        // The scope says which systems the experiment may touch.
        if (drill.scope() == null || drill.scope().isBlank()) {
            missingFields.add(TicketConstant.FIELD_SCOPE);
        }
        // The allowed faults say which faults may be injected.
        if (drill.allowedFaults() == null || drill.allowedFaults().isBlank()) {
            missingFields.add(TicketConstant.FIELD_ALLOWED_FAULTS);
        }
        // The abort conditions say when the experiment stops at once.
        if (drill.abortConditions() == null || drill.abortConditions().isBlank()) {
            missingFields.add(TicketConstant.FIELD_ABORT_CONDITIONS);
        }
        // The rollback says how the system is brought back.
        if (drill.rollback() == null || drill.rollback().isBlank()) {
            missingFields.add(TicketConstant.FIELD_ROLLBACK);
        }
        return missingFields;
    }

    /**
     * The fields the drill's type does not take that are sent, in request order.
     */
    private static List<String> findForbiddenFields(TicketDrillRequest drill) {
        List<String> forbiddenFields = new ArrayList<>();
        // Only a procedure test follows a runbook: a response exercise reaches its runbooks through its playbook,
        // and a chaos experiment injects a fault of its own choosing.
        if (drill.type() != TicketDrillType.PROCEDURE_TEST && drill.runbookId() != null) {
            forbiddenFields.add(TicketConstant.FIELD_RUNBOOK_ID);
        }
        // A procedure test checks one task, so it works no playbook; a response exercise needs one and a chaos
        // experiment may name one as the response under test.
        if (drill.type() == TicketDrillType.PROCEDURE_TEST && drill.playbookId() != null) {
            forbiddenFields.add(TicketConstant.FIELD_PLAYBOOK_ID);
        }
        // Only a chaos experiment states an experiment. A sent field counts even when blank: a field the type
        // does not take is refused, not ignored.
        if (drill.type() == TicketDrillType.CHAOS_EXPERIMENT) {
            return forbiddenFields;
        }
        // A hypothesis belongs to an experiment.
        if (drill.hypothesis() != null) {
            forbiddenFields.add(TicketConstant.FIELD_HYPOTHESIS);
        }
        // An experiment scope belongs to an experiment.
        if (drill.scope() != null) {
            forbiddenFields.add(TicketConstant.FIELD_SCOPE);
        }
        // Allowed faults belong to an experiment.
        if (drill.allowedFaults() != null) {
            forbiddenFields.add(TicketConstant.FIELD_ALLOWED_FAULTS);
        }
        // Abort conditions belong to an experiment.
        if (drill.abortConditions() != null) {
            forbiddenFields.add(TicketConstant.FIELD_ABORT_CONDITIONS);
        }
        // A rollback belongs to an experiment.
        if (drill.rollback() != null) {
            forbiddenFields.add(TicketConstant.FIELD_ROLLBACK);
        }
        return forbiddenFields;
    }
}
