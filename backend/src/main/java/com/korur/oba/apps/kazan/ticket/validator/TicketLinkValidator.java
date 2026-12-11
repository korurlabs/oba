package com.korur.oba.apps.kazan.ticket.validator;

// 1. Framework-level
import org.springframework.stereotype.Component;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.List;
import java.util.Map;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.service.ComplianceControlQueryService;
import com.korur.oba.apps.kazan.exception.ExceptionDomainKazanError;
import com.korur.oba.apps.kazan.playbook.service.PlaybookQueryService;
import com.korur.oba.apps.kazan.ticket.constant.TicketConstant;
import com.korur.oba.apps.kazan.ticket.constant.TicketExceptionLogConstant;
import com.korur.oba.apps.kazan.ticket.enums.TicketType;
import com.korur.oba.apps.kazan.vulnerability.service.VulnerabilityQueryService;
import com.korur.oba.dojo.exception.internal.business.ValidationException;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;

/**
 * Purpose:
 * Checks the records of other domains that a ticket links to: the control whose work it
 * carries out must be a control of the ticket's organization, the vulnerability it fixes a
 * live vulnerability of it, and the playbook an incident is worked by a live playbook of it,
 * named on an INCIDENT ticket only.
 *
 * Bigger picture:
 * The ticket stores the control and the vulnerability as plain IDs with no organization of
 * their own, so this check is the only guard against a ticket pointing at another
 * organization's record.
 * It is kept apart from {@link TicketValidator} on purpose: the ticket query service
 * uses {@link TicketValidator}, and compliance reads tickets through that query service,
 * so the compliance dependency stays on the ticket write path only.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-09
 * @updated 2026-12-11
 */
@Component
@RequiredArgsConstructor
public class TicketLinkValidator {

    // Prefix that tags every log line of this validator.
    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(TicketLinkValidator.class);

    // Reads the organization's controls across the domain boundary, never its repository.
    private final ComplianceControlQueryService controlQueryService;

    // Reads the organization's live vulnerabilities across the domain boundary, never its repository.
    private final VulnerabilityQueryService vulnerabilityQueryService;

    // Reads the organization's live playbooks across the domain boundary, never their repository.
    private final PlaybookQueryService playbookQueryService;

    // Logs each refusal before it is thrown.
    private final LoggingService loggingService;

    /**
     * Purpose:
     * Ensures the control a ticket should implement is a control of the organization. A
     * ticket without a control passes.
     *
     * Bigger picture:
     * Called on ticket create and update before the link is stored, so the work behind a
     * control never points at a foreign or deleted record. The control is read through
     * {@link ComplianceControlQueryService#getSummariesByIds}, which leaves foreign and
     * deleted controls out.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-09
     * @updated 2026-12-09
     * @param organizationId organization of the request
     * @param controlId      the control the ticket should implement, or null for none
     * @throws ValidationException with {@link ExceptionDomainKazanError#VAL_TICKET_CONTROL_NOT_FOUND}
     *         if the ID is no control of the organization, naming the ID under {@code controlId}
     */
    public void ensureControlLinkable(UUID organizationId, UUID controlId) {
        // Read whether the named control belongs to the organization; no control needs no read.
        boolean linkable = isLinkableControl(organizationId, controlId);
        // Refuse the write when the control is unknown, deleted or of another organization.
        refuseWhenControlIsMissing(organizationId, controlId, linkable);
    }

    /**
     * Purpose:
     * Ensures the vulnerability a ticket should fix is a live vulnerability of the
     * organization. A ticket without a vulnerability passes.
     *
     * Bigger picture:
     * Called on ticket create and update before the link is stored, so the remediation of a
     * vulnerability never points at a foreign or deleted record. The vulnerability is read
     * through {@link VulnerabilityQueryService#getSummariesByIds}, which leaves foreign and
     * deleted vulnerabilities out. The check holds for every writer of the ticket, whether
     * or not they may read vulnerabilities, because it only answers whether the ID is valid.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-11
     * @updated 2026-12-11
     * @param organizationId  organization of the request
     * @param vulnerabilityId the vulnerability the ticket should fix, or null for none
     * @throws ValidationException with {@link ExceptionDomainKazanError#VAL_TICKET_VULNERABILITY_NOT_FOUND}
     *         if the ID is no live vulnerability of the organization, naming the ID under {@code vulnerabilityId}
     */
    public void ensureVulnerabilityLinkable(UUID organizationId, UUID vulnerabilityId) {
        // Read whether the named vulnerability is live in the organization; no vulnerability needs no read.
        boolean linkable = isLinkableVulnerability(organizationId, vulnerabilityId);
        // Refuse the write when the vulnerability is unknown, deleted or of another organization.
        refuseWhenVulnerabilityIsMissing(organizationId, vulnerabilityId, linkable);
    }

    /**
     * Purpose:
     * Ensures only an INCIDENT ticket names a playbook to be worked by. A ticket without a playbook passes.
     *
     * Bigger picture:
     * Called on ticket create and update with the type the ticket has once the write is applied, before any
     * lookup. A drill names its playbook in its drill details instead, so a playbook on any other type is refused
     * rather than dropped; the tickets table enforces the same rule.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-09
     * @updated 2026-12-09
     * @param type       the ticket's type once the write is applied
     * @param playbookId the playbook the write names, or null for none
     * @throws ValidationException with {@link ExceptionDomainKazanError#VAL_TICKET_PLAYBOOK_NOT_ALLOWED}
     *         if a ticket of another type names a playbook, naming the type under {@code type}
     */
    public void ensureIncidentPlaybookAllowed(TicketType type, UUID playbookId) {
        // No playbook, or an incident that is worked by one, lets the write go ahead.
        if (playbookId == null || type == TicketType.INCIDENT) {
            return;
        }
        loggingService.error(LOG_PREFIX, LogLayer.VALIDATOR, TicketExceptionLogConstant.TICKET_PLAYBOOK_NOT_ALLOWED,
                type, playbookId);
        throw new ValidationException(ExceptionDomainKazanError.VAL_TICKET_PLAYBOOK_NOT_ALLOWED,
                Map.of(TicketConstant.FIELD_TYPE, String.valueOf(type)));
    }

    /**
     * Purpose:
     * Ensures the playbook an incident should be worked by is a live playbook of the organization. A ticket
     * without a playbook passes.
     *
     * Bigger picture:
     * The ticket stores the playbook as a plain ID, and its foreign key sees neither organizations nor soft
     * deletes, so this check is the only guard against an incident worked by a foreign or deleted playbook. The
     * playbook is read through {@link PlaybookQueryService#getKeysByIds}, which leaves both out.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-09
     * @updated 2026-12-09
     * @param organizationId organization of the request
     * @param playbookId     the playbook the incident should be worked by, or null for none
     * @throws ValidationException with {@link ExceptionDomainKazanError#VAL_PLAYBOOK_NOT_FOUND} if the ID is no
     *         live playbook of the organization, naming the ID under {@code playbookId}
     */
    public void ensurePlaybookLinkable(UUID organizationId, UUID playbookId) {
        // A ticket without a playbook links nothing, so the playbook domain is not asked.
        if (playbookId == null) {
            return;
        }
        // A live playbook of the organization has a key, so the write may go ahead.
        if (playbookQueryService.getKeysByIds(organizationId, List.of(playbookId)).containsKey(playbookId)) {
            return;
        }
        loggingService.error(LOG_PREFIX, LogLayer.VALIDATOR, TicketExceptionLogConstant.TICKET_PLAYBOOK_NOT_FOUND,
                playbookId, organizationId);
        throw new ValidationException(ExceptionDomainKazanError.VAL_PLAYBOOK_NOT_FOUND,
                Map.of(TicketConstant.FIELD_PLAYBOOK_ID, playbookId));
    }

    /**
     * True when the ticket names no control, or one that is a control of the organization.
     *
     * @param organizationId organization of the request
     * @param controlId      the control, or null for none
     * @return whether the control may be linked
     */
    private boolean isLinkableControl(UUID organizationId, UUID controlId) {
        // A ticket without a control links nothing, so the compliance domain is not asked.
        if (controlId == null) {
            return true;
        }
        // A foreign or deleted control has no summary, so only a control of the organization is found.
        return controlQueryService.getSummariesByIds(organizationId, List.of(controlId)).containsKey(controlId);
    }

    /**
     * Throws the refusal that names the control, when it may not be linked.
     *
     * @param organizationId organization of the request, for the log
     * @param controlId      the control the ticket names
     * @param linkable       whether it may be linked
     * @throws ValidationException if it may not be linked
     */
    private void refuseWhenControlIsMissing(UUID organizationId, UUID controlId, boolean linkable) {
        // A linkable control lets the write go ahead.
        if (linkable) {
            return;
        }
        loggingService.error(LOG_PREFIX, LogLayer.VALIDATOR, TicketExceptionLogConstant.TICKET_CONTROL_NOT_FOUND,
                controlId, organizationId);
        throw new ValidationException(ExceptionDomainKazanError.VAL_TICKET_CONTROL_NOT_FOUND,
                Map.of(TicketConstant.FIELD_CONTROL_ID, controlId));
    }

    /**
     * True when the ticket names no vulnerability, or one that is a live vulnerability of
     * the organization.
     *
     * @param organizationId  organization of the request
     * @param vulnerabilityId the vulnerability, or null for none
     * @return whether the vulnerability may be linked
     */
    private boolean isLinkableVulnerability(UUID organizationId, UUID vulnerabilityId) {
        // A ticket without a vulnerability links nothing, so the vulnerability domain is not asked.
        if (vulnerabilityId == null) {
            return true;
        }
        // A foreign or deleted vulnerability has no summary, so only a live one of the organization is found.
        return vulnerabilityQueryService.getSummariesByIds(organizationId, List.of(vulnerabilityId))
                .containsKey(vulnerabilityId);
    }

    /**
     * Throws the refusal that names the vulnerability, when it may not be linked.
     *
     * @param organizationId  organization of the request, for the log
     * @param vulnerabilityId the vulnerability the ticket names
     * @param linkable        whether it may be linked
     * @throws ValidationException if it may not be linked
     */
    private void refuseWhenVulnerabilityIsMissing(UUID organizationId, UUID vulnerabilityId, boolean linkable) {
        // A linkable vulnerability lets the write go ahead.
        if (linkable) {
            return;
        }
        loggingService.error(LOG_PREFIX, LogLayer.VALIDATOR, TicketExceptionLogConstant.TICKET_VULNERABILITY_NOT_FOUND,
                vulnerabilityId, organizationId);
        throw new ValidationException(ExceptionDomainKazanError.VAL_TICKET_VULNERABILITY_NOT_FOUND,
                Map.of(TicketConstant.FIELD_VULNERABILITY_ID, vulnerabilityId));
    }
}
