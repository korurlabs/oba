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
import com.korur.oba.apps.kazan.compliance.service.ComplianceRiskQueryService;
import com.korur.oba.apps.kazan.exception.ExceptionDomainKazanError;
import com.korur.oba.apps.kazan.ticket.constant.TicketConstant;
import com.korur.oba.apps.kazan.ticket.constant.TicketExceptionLogConstant;
import com.korur.oba.apps.kazan.vulnerability.service.VulnerabilityQueryService;
import com.korur.oba.dojo.exception.internal.business.ValidationException;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;

/**
 * Purpose:
 * Checks the records of other domains that a ticket links to: the vulnerability it
 * fixes and the risk whose treatment it carries out must each be a live record of the
 * ticket's organization.
 *
 * Bigger picture:
 * The ticket stores both links as plain IDs with no organization of their own, so this
 * check is the only guard against a ticket pointing at another organization's record or
 * a deleted one. It is kept apart from {@link TicketValidator} on purpose: the ticket
 * query service uses {@link TicketValidator}, and compliance reads tickets through that
 * query service, so a validator there that read compliance could close a bean cycle.
 * Only the ticket write path uses this validator.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-08
 * @updated 2026-12-08
 */
@Component
@RequiredArgsConstructor
public class TicketLinkValidator {

    // Prefix that tags every log line of this validator.
    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(TicketLinkValidator.class);

    // Reads live vulnerabilities of the organization across the domain boundary, never its repository.
    private final VulnerabilityQueryService vulnerabilityQueryService;

    // Reads live risks of the organization across the domain boundary, never its repository.
    private final ComplianceRiskQueryService riskQueryService;

    // Logs each refusal before it is thrown.
    private final LoggingService loggingService;

    /**
     * Purpose:
     * Ensures the vulnerability a ticket should fix is a live vulnerability of the
     * organization. A ticket without a vulnerability passes.
     *
     * Bigger picture:
     * Called on every ticket create and update before the link is stored, so the
     * remediation trail of a vulnerability never points at a foreign or deleted record.
     * The vulnerability is read through
     * {@link VulnerabilityQueryService#getSummariesByIds}, which leaves foreign and
     * deleted ones out.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @param organizationId  organization of the request
     * @param vulnerabilityId the vulnerability the ticket should fix, or null for none
     * @throws ValidationException with {@link ExceptionDomainKazanError#VAL_TICKET_VULNERABILITY_NOT_FOUND}
     *         if the ID is no live vulnerability of the organization, naming the ID
     */
    public void ensureVulnerabilityLinkable(UUID organizationId, UUID vulnerabilityId) {
        // Read whether the named vulnerability is live in the organization; no vulnerability needs no read.
        boolean linkable = isLinkableVulnerability(organizationId, vulnerabilityId);
        // Refuse the write when the vulnerability is unknown, deleted or of another organization.
        refuseWhenVulnerabilityIsMissing(organizationId, vulnerabilityId, linkable);
    }

    /**
     * Purpose:
     * Ensures the risk a ticket should treat is a live risk of the organization. A ticket
     * without a risk passes.
     *
     * Bigger picture:
     * Called on every ticket create and update before the link is stored, so the
     * treatment trail of a risk never points at a foreign or deleted record. The risk is
     * read through {@link ComplianceRiskQueryService#getSummariesByIds}, which leaves
     * foreign and deleted ones out.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @param organizationId organization of the request
     * @param riskId         the risk the ticket should treat, or null for none
     * @throws ValidationException with {@link ExceptionDomainKazanError#VAL_TICKET_RISK_NOT_FOUND}
     *         if the ID is no live risk of the organization, naming the ID
     */
    public void ensureRiskLinkable(UUID organizationId, UUID riskId) {
        // Read whether the named risk is live in the organization; no risk needs no read.
        boolean linkable = isLinkableRisk(organizationId, riskId);
        // Refuse the write when the risk is unknown, deleted or of another organization.
        refuseWhenRiskIsMissing(organizationId, riskId, linkable);
    }

    /**
     * True when the ticket names no vulnerability, or one that is a live vulnerability
     * of the organization.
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
     * True when the ticket names no risk, or one that is a live risk of the organization.
     *
     * @param organizationId organization of the request
     * @param riskId         the risk, or null for none
     * @return whether the risk may be linked
     */
    private boolean isLinkableRisk(UUID organizationId, UUID riskId) {
        // A ticket without a risk links nothing, so the compliance domain is not asked.
        if (riskId == null) {
            return true;
        }
        // A foreign or deleted risk has no summary, so only a live one of the organization is found.
        return riskQueryService.getSummariesByIds(organizationId, List.of(riskId)).containsKey(riskId);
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

    /**
     * Throws the refusal that names the risk, when it may not be linked.
     *
     * @param organizationId organization of the request, for the log
     * @param riskId         the risk the ticket names
     * @param linkable       whether it may be linked
     * @throws ValidationException if it may not be linked
     */
    private void refuseWhenRiskIsMissing(UUID organizationId, UUID riskId, boolean linkable) {
        // A linkable risk lets the write go ahead.
        if (linkable) {
            return;
        }
        loggingService.error(LOG_PREFIX, LogLayer.VALIDATOR, TicketExceptionLogConstant.TICKET_RISK_NOT_FOUND,
                riskId, organizationId);
        throw new ValidationException(ExceptionDomainKazanError.VAL_TICKET_RISK_NOT_FOUND,
                Map.of(TicketConstant.FIELD_RISK_ID, riskId));
    }
}
