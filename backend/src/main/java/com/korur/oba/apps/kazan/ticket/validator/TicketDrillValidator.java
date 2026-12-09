package com.korur.oba.apps.kazan.ticket.validator;

// 1. Framework-level
import org.springframework.stereotype.Component;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.entity.ComplianceControl;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceRisk;
import com.korur.oba.apps.kazan.compliance.service.ComplianceControlQueryService;
import com.korur.oba.apps.kazan.compliance.service.ComplianceRiskQueryService;
import com.korur.oba.apps.kazan.exception.ExceptionDomainKazanError;
import com.korur.oba.apps.kazan.runbook.service.RunbookQueryService;
import com.korur.oba.apps.kazan.ticket.constant.TicketConstant;
import com.korur.oba.apps.kazan.ticket.constant.TicketExceptionLogConstant;
import com.korur.oba.apps.kazan.ticket.dto.request.TicketDrillRequest;
import com.korur.oba.apps.kazan.ticket.entity.embedded.TicketDrill;
import com.korur.oba.apps.kazan.ticket.enums.TicketType;
import com.korur.oba.dojo.exception.internal.business.ValidationException;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;

/**
 * Checks the drill details, risks and controls a ticket create or update sends.
 *
 * A DRILL ticket needs its drill type and runbook, and only a DRILL ticket carries drill details, risks and
 * controls. The runbook, the risks and the controls must belong to the ticket's organization: the join tables
 * carry no organization column, so this check is the tenant separation. Kept apart from {@link TicketValidator},
 * which the ticket query service uses, so the ticket reads gain no compliance or runbook dependency.
 */
@Component
@RequiredArgsConstructor
public class TicketDrillValidator {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(TicketDrillValidator.class);

    // Answers which runbook IDs are live runbooks of the organization.
    private final RunbookQueryService runbookQueryService;

    // Reads the live risks of the organization among the IDs a request sends.
    private final ComplianceRiskQueryService complianceRiskQueryService;

    // Reads the controls of the organization among the IDs a request sends.
    private final ComplianceControlQueryService complianceControlQueryService;

    private final LoggingService loggingService;

    /**
     * Refuses drill details, risks or controls on a ticket that is no DRILL ticket, and a DRILL ticket without
     * its drill type and runbook.
     *
     * An empty list of risks or controls sends nothing, so a full edit form of another type still saves. On an
     * update that leaves the drill details out, the stored ones count, so a DRILL ticket keeps them.
     *
     * @param type        the ticket's type once the write is applied
     * @param drill       the drill details the write sends, or null
     * @param riskIds     the risk IDs the write sends, or null
     * @param controlIds  the control IDs the write sends, or null
     * @param storedDrill the drill details the ticket holds, or null on create and on a ticket without them
     * @throws ValidationException 422 KAZ_VAL_085 for drill data on another type, 422 KAZ_VAL_084 for a DRILL
     *                             ticket without its drill type or runbook
     */
    public void ensureDrillDetailsMatchType(TicketType type, TicketDrillRequest drill, List<UUID> riskIds,
                                            List<UUID> controlIds, TicketDrill storedDrill) {
        // Another type carries no drill data at all.
        if (type != TicketType.DRILL) {
            ensureNoDrillDetails(type, drill, riskIds, controlIds);
            return;
        }
        // A DRILL ticket keeps its stored details when the write leaves them out.
        if (drill == null && storedDrill != null) {
            return;
        }
        // A DRILL ticket is an exercise of a runbook, so it cannot be without its drill type and runbook.
        if (drill == null || drill.type() == null || drill.runbookId() == null) {
            loggingService.error(LOG_PREFIX, LogLayer.VALIDATOR, TicketExceptionLogConstant.TICKET_DRILL_REQUIRED);
            throw new ValidationException(ExceptionDomainKazanError.VAL_TICKET_DRILL_REQUIRED,
                    Map.of(TicketConstant.FIELD_DRILL, TicketType.DRILL.name()));
        }
    }

    /**
     * Refuses a runbook that is no live runbook of the organization, so a drill always follows one.
     *
     * @param organizationId the organization of the ticket
     * @param drill          the drill details the write sends; null needs no check
     * @throws ValidationException 422 KAZ_VAL_081 naming the runbook ID
     */
    public void ensureRunbookUsable(UUID organizationId, TicketDrillRequest drill) {
        // A write without drill details names no runbook.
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
     * Returns the live risks of the organization the write names, or refuses when one is not.
     *
     * @param organizationId the organization of the ticket
     * @param riskIds        the risk IDs; null or empty returns an empty list without a query
     * @return the risks, by number
     * @throws ValidationException 422 KAZ_VAL_082 naming the IDs that are no live risk of the organization
     */
    public List<ComplianceRisk> ensureRisksExist(UUID organizationId, List<UUID> riskIds) {
        // No IDs means no links to check.
        if (riskIds == null || riskIds.isEmpty()) {
            return new ArrayList<>();
        }
        Set<UUID> wanted = new LinkedHashSet<>(riskIds);
        List<ComplianceRisk> risks = complianceRiskQueryService.getEntitiesByIds(organizationId, wanted);
        // Every distinct ID was found, so all of them are live risks of the organization.
        if (risks.size() == wanted.size()) {
            return risks;
        }
        // The refusal names exactly the IDs that are no live risk of the organization.
        for (ComplianceRisk risk : risks) {
            wanted.remove(risk.getId());
        }
        loggingService.error(LOG_PREFIX, LogLayer.VALIDATOR, TicketExceptionLogConstant.TICKET_DRILL_RISKS_NOT_FOUND,
                wanted, organizationId);
        throw new ValidationException(ExceptionDomainKazanError.VAL_TICKET_DRILL_RISK_NOT_FOUND,
                Map.of(TicketConstant.FIELD_RISK_IDS, new ArrayList<>(wanted)));
    }

    /**
     * Returns the controls of the organization the write names, or refuses when one is not.
     *
     * @param organizationId the organization of the ticket
     * @param controlIds     the control IDs; null or empty returns an empty list without a query
     * @return the controls, by number
     * @throws ValidationException 422 KAZ_VAL_083 naming the IDs that are no control of the organization
     */
    public List<ComplianceControl> ensureControlsExist(UUID organizationId, List<UUID> controlIds) {
        // No IDs means no links to check.
        if (controlIds == null || controlIds.isEmpty()) {
            return new ArrayList<>();
        }
        Set<UUID> wanted = new LinkedHashSet<>(controlIds);
        List<ComplianceControl> controls = complianceControlQueryService.getEntitiesByIds(organizationId, wanted);
        // Every distinct ID was found, so all of them are controls of the organization.
        if (controls.size() == wanted.size()) {
            return controls;
        }
        // The refusal names exactly the IDs that are no control of the organization.
        for (ComplianceControl control : controls) {
            wanted.remove(control.getId());
        }
        loggingService.error(LOG_PREFIX, LogLayer.VALIDATOR,
                TicketExceptionLogConstant.TICKET_DRILL_CONTROLS_NOT_FOUND, wanted, organizationId);
        throw new ValidationException(ExceptionDomainKazanError.VAL_TICKET_DRILL_CONTROL_NOT_FOUND,
                Map.of(TicketConstant.FIELD_CONTROL_IDS, new ArrayList<>(wanted)));
    }

    /**
     * Refuses drill details, a risk or a control sent for a ticket of another type.
     */
    private void ensureNoDrillDetails(TicketType type, TicketDrillRequest drill, List<UUID> riskIds,
                                      List<UUID> controlIds) {
        boolean sendsRisks = riskIds != null && !riskIds.isEmpty();
        boolean sendsControls = controlIds != null && !controlIds.isEmpty();
        // Nothing of a drill is sent, so the ticket stays an ordinary ticket.
        if (drill == null && !sendsRisks && !sendsControls) {
            return;
        }
        loggingService.error(LOG_PREFIX, LogLayer.VALIDATOR, TicketExceptionLogConstant.TICKET_DRILL_NOT_ALLOWED,
                type);
        throw new ValidationException(ExceptionDomainKazanError.VAL_TICKET_DRILL_NOT_ALLOWED,
                Map.of(TicketConstant.FIELD_TYPE, String.valueOf(type)));
    }
}
