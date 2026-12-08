package com.korur.oba.apps.kazan.compliance.validator;

// 1. Framework-level
import org.springframework.stereotype.Component;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.constant.ComplianceRiskConstant;
import com.korur.oba.apps.kazan.compliance.constant.ComplianceRiskExceptionLogConstant;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceControl;
import com.korur.oba.apps.kazan.compliance.repository.ComplianceControlRepository;
import com.korur.oba.apps.kazan.exception.ExceptionDomainKazanError;
import com.korur.oba.apps.kazan.vulnerability.entity.Vulnerability;
import com.korur.oba.apps.kazan.vulnerability.service.VulnerabilityQueryService;
import com.korur.oba.dojo.exception.internal.business.ValidationException;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;

/**
 * Purpose:
 * Checks the records a risk links to beyond its assets: every control chosen to treat a risk must be a control of
 * the risk's organization, and every vulnerability a risk cites must be a live vulnerability of that organization.
 *
 * Bigger picture:
 * The risk-to-control and risk-to-vulnerability join tables carry no organization column, so these checks are the
 * only guard against a risk linking another organization's control or vulnerability, or a deleted vulnerability.
 * Controls belong to the compliance domain and are read through its own repository, as the evidence and policy
 * validators read them. The vulnerability check is kept apart from
 * {@link ComplianceRiskValidator} on purpose: the vulnerability domain reads risks through
 * {@link com.korur.oba.apps.kazan.compliance.service.ComplianceRiskQueryService}, which uses
 * {@link ComplianceRiskValidator}, so that validator must not read vulnerabilities or the beans would depend on each
 * other in a circle. Only the risk write path, through
 * {@link com.korur.oba.apps.kazan.compliance.mapper.ComplianceRiskMapperHelper}, uses this validator.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-07
 * @updated 2026-12-09
 */
@Component
@RequiredArgsConstructor
public class ComplianceRiskLinkValidator {

    // Prefix that tags every log line of this validator.
    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(ComplianceRiskLinkValidator.class);

    // Reads the organization's controls a risk should be treated by.
    private final ComplianceControlRepository controlRepository;

    // Reads live vulnerabilities of the organization across the domain boundary, never its repository.
    private final VulnerabilityQueryService vulnerabilityQueryService;

    // Logs each refusal before it is thrown.
    private final LoggingService loggingService;

    /**
     * Purpose:
     * Ensures every ID is a control of the organization and returns those controls by number. Duplicate IDs count
     * once.
     *
     * Bigger picture:
     * First step of {@link com.korur.oba.apps.kazan.compliance.mapper.ComplianceRiskMapperHelper#replaceControls},
     * so a risk is never treated by a control of another organization. Controls are hard deleted, so an ID of a
     * deleted control reads as unknown. The missing IDs travel in the error values, so the client can mark the
     * wrong ones; the code is the one evidence and policies use for the same refusal.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-09
     * @updated 2026-12-09
     * @param organizationId organization of the request
     * @param controlIds the control IDs the risk should be treated by, possibly with duplicates
     * @return the controls, by number; empty for no IDs
     * @throws ValidationException with {@link ExceptionDomainKazanError#VAL_COMPLIANCE_CONTROL_NOT_FOUND} if an ID
     *         is no control of the organization, naming the IDs
     */
    public List<ComplianceControl> ensureControlsExist(UUID organizationId, Collection<UUID> controlIds) {
        // A repeated ID in the request names the same control, so each one is looked up once.
        Set<UUID> controlsTheRiskShouldHave = new LinkedHashSet<>(controlIds);
        // Read which of them are controls of the organization.
        List<ComplianceControl> controlsOfTheOrganization = findControlsOfTheOrganization(organizationId,
                controlsTheRiskShouldHave);
        // Refuse the whole write when one of them is unknown or of another organization.
        refuseWhenAControlIsMissing(organizationId, controlsTheRiskShouldHave, controlsOfTheOrganization);
        return controlsOfTheOrganization;
    }

    /**
     * Purpose:
     * Ensures every ID is a live vulnerability of the organization and returns those vulnerabilities by number.
     * Duplicate IDs count once.
     *
     * Bigger picture:
     * First step of {@link com.korur.oba.apps.kazan.compliance.mapper.ComplianceRiskMapperHelper#replaceVulnerabilities},
     * so a risk never cites a vulnerability of another organization or one that is gone. The vulnerabilities are
     * read through {@link VulnerabilityQueryService#getEntitiesByIds}, and the missing IDs travel in the error
     * values, so the client can mark the wrong ones.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-07
     * @updated 2026-12-07
     * @param organizationId organization of the request
     * @param vulnerabilityIds the vulnerability IDs the risk should cite, possibly with duplicates
     * @return the vulnerabilities, by number; empty for no IDs
     * @throws ValidationException with {@link ExceptionDomainKazanError#VAL_COMPLIANCE_RISK_VULNERABILITY_NOT_FOUND}
     *         if an ID is no live vulnerability of the organization, naming the IDs
     */
    public List<Vulnerability> ensureVulnerabilitiesExist(UUID organizationId, Collection<UUID> vulnerabilityIds) {
        // A repeated ID in the request names the same vulnerability, so each one is looked up once.
        Set<UUID> vulnerabilitiesTheRiskShouldCite = new LinkedHashSet<>(vulnerabilityIds);
        // Read which of them are live vulnerabilities of the organization.
        List<Vulnerability> liveVulnerabilities = findLiveVulnerabilities(organizationId,
                vulnerabilitiesTheRiskShouldCite);
        // Refuse the whole write when one of them is unknown, deleted or of another organization.
        refuseWhenAVulnerabilityIsMissing(organizationId, vulnerabilitiesTheRiskShouldCite, liveVulnerabilities);
        return liveVulnerabilities;
    }

    /**
     * Reads the controls of the organization among the wanted IDs, by number.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-09
     * @updated 2026-12-09
     * @param organizationId organization of the request
     * @param controlsTheRiskShouldHave the wanted IDs, each once
     * @return the controls found
     */
    private List<ComplianceControl> findControlsOfTheOrganization(UUID organizationId,
                                                                  Set<UUID> controlsTheRiskShouldHave) {
        // No IDs means the admin unlinked every control, so the database is not asked.
        if (controlsTheRiskShouldHave.isEmpty()) {
            return new ArrayList<>();
        }
        return controlRepository.findByOrganizationIdAndIdInOrderByNumberAsc(organizationId,
                controlsTheRiskShouldHave);
    }

    /**
     * Throws the refusal that names the wanted IDs no control of the organization was found for, when there are any.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-09
     * @updated 2026-12-09
     * @param organizationId organization of the request, for the log
     * @param controlsTheRiskShouldHave the wanted IDs, each once
     * @param controlsOfTheOrganization the controls of the organization found among them
     * @throws ValidationException if a wanted ID was not found
     */
    private void refuseWhenAControlIsMissing(UUID organizationId, Set<UUID> controlsTheRiskShouldHave,
                                             List<ComplianceControl> controlsOfTheOrganization) {
        // Every wanted ID was found, so the whole replace may go ahead.
        if (controlsOfTheOrganization.size() == controlsTheRiskShouldHave.size()) {
            return;
        }
        Set<UUID> missingControls = new LinkedHashSet<>(controlsTheRiskShouldHave);
        // The refusal names exactly the IDs that are no control of the organization, so every found ID is taken out
        // and what stays is what the client must fix.
        for (ComplianceControl control : controlsOfTheOrganization) {
            missingControls.remove(control.getId());
        }
        loggingService.error(LOG_PREFIX, LogLayer.VALIDATOR, ComplianceRiskExceptionLogConstant.RISK_CONTROLS_NOT_FOUND,
                missingControls, organizationId);
        throw new ValidationException(ExceptionDomainKazanError.VAL_COMPLIANCE_CONTROL_NOT_FOUND,
                Map.of(ComplianceRiskConstant.FIELD_CONTROL_IDS, new ArrayList<>(missingControls)));
    }

    /**
     * Reads the live vulnerabilities of the organization among the wanted IDs, by number.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-07
     * @updated 2026-12-07
     * @param organizationId organization of the request
     * @param vulnerabilitiesTheRiskShouldCite the wanted IDs, each once
     * @return the live vulnerabilities found
     */
    private List<Vulnerability> findLiveVulnerabilities(UUID organizationId,
                                                        Set<UUID> vulnerabilitiesTheRiskShouldCite) {
        // No IDs means the admin unlinked every vulnerability, so the database is not asked.
        if (vulnerabilitiesTheRiskShouldCite.isEmpty()) {
            return new ArrayList<>();
        }
        return vulnerabilityQueryService.getEntitiesByIds(organizationId, vulnerabilitiesTheRiskShouldCite);
    }

    /**
     * Throws the refusal that names the wanted IDs no live vulnerability was found for, when there are any.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-07
     * @updated 2026-12-07
     * @param organizationId organization of the request, for the log
     * @param vulnerabilitiesTheRiskShouldCite the wanted IDs, each once
     * @param liveVulnerabilities the live vulnerabilities found among them
     * @throws ValidationException if a wanted ID was not found
     */
    private void refuseWhenAVulnerabilityIsMissing(UUID organizationId, Set<UUID> vulnerabilitiesTheRiskShouldCite,
                                                   List<Vulnerability> liveVulnerabilities) {
        // Every wanted ID was found, so the whole replace may go ahead.
        if (liveVulnerabilities.size() == vulnerabilitiesTheRiskShouldCite.size()) {
            return;
        }
        Set<UUID> missingVulnerabilities = new LinkedHashSet<>(vulnerabilitiesTheRiskShouldCite);
        // The refusal names exactly the IDs that are no live vulnerability of the organization, so every found ID is
        // taken out and what stays is what the client must fix.
        for (Vulnerability vulnerability : liveVulnerabilities) {
            missingVulnerabilities.remove(vulnerability.getId());
        }
        loggingService.error(LOG_PREFIX, LogLayer.VALIDATOR,
                ComplianceRiskExceptionLogConstant.RISK_VULNERABILITIES_NOT_FOUND, missingVulnerabilities,
                organizationId);
        throw new ValidationException(ExceptionDomainKazanError.VAL_COMPLIANCE_RISK_VULNERABILITY_NOT_FOUND,
                Map.of(ComplianceRiskConstant.FIELD_VULNERABILITY_IDS, new ArrayList<>(missingVulnerabilities)));
    }
}
