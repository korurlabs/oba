package com.korur.oba.apps.kazan.compliance.validator;

// 1. Framework-level
import org.springframework.stereotype.Component;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.constant.ComplianceFrameworkConstant;
import com.korur.oba.apps.kazan.compliance.constant.ComplianceRiskConstant;
import com.korur.oba.apps.kazan.compliance.constant.ComplianceRiskExceptionLogConstant;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceFramework;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceRequirement;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceRisk;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceRiskApproval;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceRiskTreatment;
import com.korur.oba.apps.kazan.compliance.repository.ComplianceRequirementRepository;
import com.korur.oba.apps.kazan.compliance.repository.ComplianceRiskRepository;
import com.korur.oba.apps.kazan.exception.ExceptionDomainKazanError;
import com.korur.oba.apps.kazan.vulnerability.entity.Vulnerability;
import com.korur.oba.apps.kazan.vulnerability.service.VulnerabilityQueryService;
import com.korur.oba.dojo.exception.internal.business.ConflictException;
import com.korur.oba.dojo.exception.internal.business.NotFoundException;
import com.korur.oba.dojo.exception.internal.business.ValidationException;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;

/**
 * Purpose:
 * Checks risk lookups, the approval and acceptance rules, and the vulnerabilities and requirements a risk links to.
 *
 * Bigger picture:
 * Holds the business rules of the risk register, so the risk and risk link services ask one place. Vulnerabilities are
 * read through the vulnerability query service, never its repository, and the join tables carry no organization column,
 * so these checks are the only guard against a cross-organization link.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-06
 * @updated 2026-12-06
 */
@Component
@RequiredArgsConstructor
public class ComplianceRiskValidator {

    // Prefix that tags every log line of this validator.
    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(ComplianceRiskValidator.class);

    // Reads live risks scoped by organization.
    private final ComplianceRiskRepository riskRepository;

    // Reads the framework requirements a risk is linked to.
    private final ComplianceRequirementRepository requirementRepository;

    // Reads live vulnerabilities of the organization across the domain boundary.
    private final VulnerabilityQueryService vulnerabilityQueryService;

    // UTC clock that decides what today is for the approval date.
    private final Clock clock;

    // Logs each refusal before it is thrown.
    private final LoggingService loggingService;

    /**
     * Purpose:
     * Ensures the organization has the risk and returns it. A risk of another organization is a missing one, so its
     * existence does not leak.
     *
     * Bigger picture:
     * Used by the risk reads and writes that name one risk. The lookup is scoped by organization and leaves deleted
     * risks out, which keeps one tenant from reading or changing another tenant's register.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param organizationId organization of the request
     * @param riskId ID of the risk
     * @return the risk
     * @throws NotFoundException if the organization has no risk with the ID
     */
    public ComplianceRisk ensureRiskExists(UUID organizationId, UUID riskId) {
        Optional<ComplianceRisk> risk = riskRepository.findByIdAndOrganizationId(riskId, organizationId);
        if (risk.isEmpty()) {
            loggingService.error(LOG_PREFIX, LogLayer.VALIDATOR, ComplianceRiskExceptionLogConstant.RISK_NOT_FOUND,
                    riskId, organizationId);
            throw new NotFoundException(ExceptionDomainKazanError.NOT_COMPLIANCE_RISK_FOUND,
                    Map.of(ComplianceRiskConstant.FIELD_RISK_ID, riskId));
        }
        return risk.get();
    }

    /**
     * Purpose:
     * Ensures a client write of a risk is based on the version stored now.
     *
     * Bigger picture:
     * Two admins can open the same risk and save one after the other. Every client
     * write sends the version it read, from {@link ComplianceRisk#getVersion()}; when the stored
     * version differs, someone changed the risk since, and the write is refused with
     * 409 instead of overwriting that change unseen. A change of its asset, requirement or
     * vulnerability links bumps the version too, so a stale link replace is refused the
     * same way. The error values carry the
     * stored version, so the client can tell the user to reload. Imports and other
     * server-side writes do not call this check, since they read the risk in the same
     * transaction they write it in.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param organizationId organization of the request, for the log
     * @param risk the loaded risk
     * @param version the version the client sent; a body without it is refused with 422 before this check
     * @throws ConflictException with {@link ExceptionDomainKazanError#STA_COMPLIANCE_RISK_VERSION_OUTDATED} if
     *         the version differs from the stored one
     */
    public void ensureVersion(UUID organizationId, ComplianceRisk risk, long version) {
        // Goal: no admin silently overwrites another admin's edit of the same risk.
        // A different number means someone saved the risk after this client read it, so we refuse with 409.
        if (version != risk.getVersion()) {
            loggingService.warn(LOG_PREFIX, LogLayer.VALIDATOR, ComplianceRiskExceptionLogConstant.VERSION_OUTDATED,
                    risk.getId(), organizationId, version, risk.getVersion());
            Map<String, Object> errorValues = new HashMap<>();
            errorValues.put(ComplianceRiskConstant.FIELD_RISK_ID, risk.getId().toString());
            errorValues.put(ComplianceRiskConstant.FIELD_VERSION, risk.getVersion());
            throw new ConflictException(ExceptionDomainKazanError.STA_COMPLIANCE_RISK_VERSION_OUTDATED, errorValues);
        }
    }

    /**
     * Purpose:
     * Ensures an approved risk has its approval date, not after today in UTC, and its approvers, and a draft neither.
     * The database checks the presence too, but not the date.
     *
     * Bigger picture:
     * Approval by the risk owners is what ISO/IEC 27001 asks of the risk treatment plan, so an approved risk must say
     * when and by whom. A date in the future would claim an approval that has not happened yet.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param approval the approval state
     * @param approvedOn the approval date, or null
     * @param approvedBy the stripped approvers, null when none or blank
     * @throws ValidationException if the fields do not match the approval state
     */
    public void validateApproval(ComplianceRiskApproval approval, LocalDate approvedOn, String approvedBy) {
        boolean consistent;
        if (approval == ComplianceRiskApproval.APPROVED) {
            LocalDate today = LocalDate.now(clock.withZone(ZoneOffset.UTC));
            consistent = approvedOn != null && !approvedOn.isAfter(today) && approvedBy != null;
        } else {
            consistent = approvedOn == null && approvedBy == null;
        }
        if (consistent) {
            return;
        }
        loggingService.error(LOG_PREFIX, LogLayer.VALIDATOR,
                ComplianceRiskExceptionLogConstant.RISK_APPROVAL_INCONSISTENT, approval, approvedOn,
                approvedBy != null);
        throw new ValidationException(ExceptionDomainKazanError.VAL_COMPLIANCE_RISK_APPROVAL_INCONSISTENT,
                Map.of(ComplianceRiskConstant.FIELD_APPROVAL, approval));
    }

    /**
     * Purpose:
     * Ensures a risk treated by acceptance has an acceptance justification. Another treatment may keep one, so a change
     * back to acceptance finds it again.
     *
     * Bigger picture:
     * An accepted risk stays in place untreated, so the register must record why the organization takes it. Checked on
     * every write before the risk is saved.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param treatment the treatment option
     * @param acceptanceJustification the stripped justification, null when none or blank
     * @throws ValidationException if the treatment is ACCEPTANCE and there is no justification
     */
    public void validateAcceptance(ComplianceRiskTreatment treatment, String acceptanceJustification) {
        if (treatment != ComplianceRiskTreatment.ACCEPTANCE || acceptanceJustification != null) {
            return;
        }
        loggingService.error(LOG_PREFIX, LogLayer.VALIDATOR,
                ComplianceRiskExceptionLogConstant.RISK_ACCEPTANCE_JUSTIFICATION_MISSING, treatment);
        throw new ValidationException(ExceptionDomainKazanError.VAL_COMPLIANCE_RISK_ACCEPTANCE_JUSTIFICATION_REQUIRED,
                Map.of(ComplianceRiskConstant.FIELD_TREATMENT, treatment));
    }

    /**
     * Purpose:
     * Ensures every ID is a live vulnerability of the organization and returns those vulnerabilities by number.
     * Duplicate IDs count once.
     *
     * Bigger picture:
     * Used before the vulnerabilities of a risk are replaced, so a link never points at a vulnerability of another
     * organization or a deleted one. The missing IDs travel in the error values, so the client can mark the wrong ones.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param organizationId organization of the request
     * @param vulnerabilityIds the vulnerability IDs
     * @return the vulnerabilities, by number; empty for no IDs
     * @throws ValidationException if an ID is no live vulnerability of the organization, naming the IDs
     */
    public List<Vulnerability> ensureVulnerabilitiesExist(UUID organizationId, Collection<UUID> vulnerabilityIds) {
        Set<UUID> wanted = new LinkedHashSet<>(vulnerabilityIds);
        List<Vulnerability> vulnerabilities = new ArrayList<>();
        if (wanted.isEmpty()) {
            return vulnerabilities;
        }
        vulnerabilities = vulnerabilityQueryService.getEntitiesByIds(organizationId, wanted);
        if (vulnerabilities.size() == wanted.size()) {
            return vulnerabilities;
        }

        for (Vulnerability vulnerability : vulnerabilities) {
            wanted.remove(vulnerability.getId());
        }
        loggingService.error(LOG_PREFIX, LogLayer.VALIDATOR,
                ComplianceRiskExceptionLogConstant.RISK_VULNERABILITIES_NOT_FOUND, wanted, organizationId);
        throw new ValidationException(ExceptionDomainKazanError.VAL_COMPLIANCE_RISK_VULNERABILITY_NOT_FOUND,
                Map.of(ComplianceRiskConstant.FIELD_VULNERABILITY_IDS, new ArrayList<>(wanted)));
    }

    /**
     * Purpose:
     * Ensures every ID is a requirement of the framework and returns those requirements in natural code order.
     * Duplicate IDs count once.
     *
     * Bigger picture:
     * Used before the requirements of a risk in one framework are replaced. Requirements are shared catalogue rows, so
     * the check is by framework; the controls of a risk are derived from these requirements.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param framework the framework the IDs must belong to
     * @param requirementIds the requirement IDs
     * @param riskId ID of the risk being linked, for the log
     * @param organizationId organization of the request, for the log
     * @return the requirements, in natural code order; empty for no IDs
     * @throws ValidationException if an ID is no requirement of the framework, naming the IDs
     */
    public List<ComplianceRequirement> ensureRequirementsInFramework(ComplianceFramework framework,
                                                                     Collection<UUID> requirementIds, UUID riskId,
                                                                     UUID organizationId) {
        Set<UUID> wanted = new LinkedHashSet<>(requirementIds);
        List<ComplianceRequirement> requirements = new ArrayList<>();
        if (wanted.isEmpty()) {
            return requirements;
        }
        requirements = requirementRepository.findByFramework_IdAndIdInOrderByCodeAsc(framework.getId(), wanted);
        if (requirements.size() == wanted.size()) {
            return requirements;
        }

        for (ComplianceRequirement requirement : requirements) {
            wanted.remove(requirement.getId());
        }
        loggingService.error(LOG_PREFIX, LogLayer.VALIDATOR,
                ComplianceRiskExceptionLogConstant.RISK_REQUIREMENTS_NOT_IN_FRAMEWORK, framework.getKey(), wanted,
                riskId, organizationId);
        throw new ValidationException(ExceptionDomainKazanError.VAL_COMPLIANCE_REQUIREMENT_NOT_IN_FRAMEWORK,
                Map.of(ComplianceFrameworkConstant.FIELD_FRAMEWORK_KEY_VALUE, framework.getKey(),
                        ComplianceFrameworkConstant.FIELD_REQUIREMENT_IDS, new ArrayList<>(wanted)));
    }
}
