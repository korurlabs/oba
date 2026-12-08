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
import com.korur.oba.apps.kazan.ticket.constant.TicketConstant;
import com.korur.oba.apps.kazan.ticket.constant.TicketExceptionLogConstant;
import com.korur.oba.dojo.exception.internal.business.ValidationException;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;

/**
 * Purpose:
 * Checks the records of other domains that a ticket links to: the control whose work it
 * carries out must be a control of the ticket's organization.
 *
 * Bigger picture:
 * The ticket stores the control as a plain ID with no organization of its own, so this
 * check is the only guard against a ticket pointing at another organization's control.
 * It is kept apart from {@link TicketValidator} on purpose: the ticket query service
 * uses {@link TicketValidator}, and compliance reads tickets through that query service,
 * so the compliance dependency stays on the ticket write path only.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-09
 * @updated 2026-12-09
 */
@Component
@RequiredArgsConstructor
public class TicketLinkValidator {

    // Prefix that tags every log line of this validator.
    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(TicketLinkValidator.class);

    // Reads the organization's controls across the domain boundary, never its repository.
    private final ComplianceControlQueryService controlQueryService;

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
}
