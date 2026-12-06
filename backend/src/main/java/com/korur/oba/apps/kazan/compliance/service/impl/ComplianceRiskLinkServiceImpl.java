package com.korur.oba.apps.kazan.compliance.service.impl;

// 1. Framework-level
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.Iterator;
import java.util.List;
import java.util.UUID;

// 4. Internal
import static com.korur.oba.apps.kazan.compliance.constant.service.ComplianceRiskLinkServiceLogConstant.*;

import com.korur.oba.apps.kazan.compliance.dto.request.ComplianceRiskAssetsRequest;
import com.korur.oba.apps.kazan.compliance.dto.request.ComplianceRiskRequirementsRequest;
import com.korur.oba.apps.kazan.compliance.dto.request.ComplianceRiskVulnerabilitiesRequest;
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceRiskResponse;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceAsset;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceFramework;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceRequirement;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceRisk;
import com.korur.oba.apps.kazan.compliance.repository.ComplianceRiskRepository;
import com.korur.oba.apps.kazan.compliance.service.ComplianceRiskLinkService;
import com.korur.oba.apps.kazan.compliance.service.ComplianceRiskQueryService;
import com.korur.oba.apps.kazan.compliance.validator.ComplianceAssetValidator;
import com.korur.oba.apps.kazan.compliance.validator.ComplianceFrameworkValidator;
import com.korur.oba.apps.kazan.compliance.validator.ComplianceRiskValidator;
import com.korur.oba.apps.kazan.vulnerability.entity.Vulnerability;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.identity.entity.User;

/**
 * Purpose:
 * Implements {@link ComplianceRiskLinkService}: replaces the assets, requirements and
 * vulnerabilities a risk is linked to.
 *
 * Bigger picture:
 * Each write checks every new target against the risk's organization, or against
 * the named framework for requirements, replaces the set the risk owns, and records
 * the caller as the risk's last editor. The score never changes through a link. The
 * organization ADMIN role is checked once per request by the access interceptor.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-06
 * @updated 2026-12-06
 */
@Service
@RequiredArgsConstructor
public class ComplianceRiskLinkServiceImpl implements ComplianceRiskLinkService {

    // Tags every log line of this service with its class.
    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(ComplianceRiskLinkServiceImpl.class);

    // Saves the risk with its new links.
    private final ComplianceRiskRepository riskRepository;

    // Checks the risk, its requirements and its vulnerabilities against the organization.
    private final ComplianceRiskValidator riskValidator;

    // Checks that every asset ID names an asset of the organization.
    private final ComplianceAssetValidator assetValidator;

    // Resolves the framework whose requirement links a replace covers.
    private final ComplianceFrameworkValidator frameworkValidator;

    // Builds the answer of a write in the same shape as a register row.
    private final ComplianceRiskQueryService riskQueryService;

    // Records each replace for the audit trail of the logs.
    private final LoggingService loggingService;

    /**
     * Purpose:
     * Replaces the assets a risk of the organization is a scenario on.
     *
     * Bigger picture:
     * Every ID must name an asset of the organization, or the whole replace is refused
     * naming the foreign IDs, so a risk never points at another organization's asset.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param user           the admin who saves
     * @param organizationId the organization of the request
     * @param riskId         the risk
     * @param request        the IDs of the assets the risk is on from now on, and the risk version they are based on
     * @return the risk with its new links
     */
    @Override
    @Transactional
    public ComplianceRiskResponse setRiskAssets(User user, UUID organizationId, UUID riskId,
                                                ComplianceRiskAssetsRequest request) {
        ComplianceRisk risk = riskValidator.ensureRiskExists(organizationId, riskId);
        List<ComplianceAsset> assets = assetValidator.ensureAssetsExist(organizationId, request.assetIds());

        risk.getAssets().clear();
        risk.getAssets().addAll(assets);
        risk = save(risk, user);

        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, RISK_ASSETS_SET, riskId, organizationId, assets.size());

        return riskQueryService.toResponse(organizationId, risk);
    }

    /**
     * Replaces the requirements of one framework a risk of the organization is linked to.
     *
     * Step 1 - Resolve the risk, the framework and the requirements:
     * The risk must belong to the organization and the framework must exist. Every ID
     * must name a requirement of that framework, or the whole replace is refused
     * naming the IDs that do not.
     *
     * Step 2 - Replace the links of that framework only:
     * The risk's links to requirements of the named framework are removed and the new
     * ones added. Links to the requirements of other frameworks stay, so a client that
     * edits one framework never drops another's links.
     *
     * Step 3 - Save, log and return the risk:
     * The caller is recorded as the last editor, the replace is logged with the
     * framework and the count, and the answer has the same shape as a register row,
     * with the controls derived from the new requirements.
     *
     * @docType GUIDE
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param user           the admin who saves
     * @param organizationId the organization of the request
     * @param riskId         the risk
     * @param request        the framework key, the IDs of its requirements the risk links from now on, and the risk
     *                       version they are based on
     * @return the risk with its new links and derived controls
     */
    @Override
    @Transactional
    public ComplianceRiskResponse setRiskRequirements(User user, UUID organizationId, UUID riskId,
                                                      ComplianceRiskRequirementsRequest request) {
        // 1. Resolve the risk, the framework and the requirements
        ComplianceRisk risk = riskValidator.ensureRiskExists(organizationId, riskId);
        ComplianceFramework framework = frameworkValidator.ensureFrameworkExists(request.frameworkKey());
        List<ComplianceRequirement> requirements = riskValidator.ensureRequirementsInFramework(framework,
                request.requirementIds(), riskId, organizationId);

        // 2. Replace the links of that framework only
        // Links to the requirements of other frameworks stay.
        Iterator<ComplianceRequirement> linked = risk.getRequirements().iterator();
        while (linked.hasNext()) {
            if (linked.next().getFramework().getId().equals(framework.getId())) {
                linked.remove();
            }
        }
        risk.getRequirements().addAll(requirements);

        // 3. Save, log and return the risk
        risk = save(risk, user);

        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, RISK_REQUIREMENTS_SET, riskId, organizationId,
                framework.getKey(), requirements.size());

        return riskQueryService.toResponse(organizationId, risk);
    }

    /**
     * Purpose:
     * Replaces the vulnerabilities a risk of the organization is linked to.
     *
     * Bigger picture:
     * Every ID must name a live vulnerability of the organization, or the whole replace
     * is refused naming the IDs, so a risk never points at a deleted or foreign
     * vulnerability.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param user           the admin who saves
     * @param organizationId the organization of the request
     * @param riskId         the risk
     * @param request        the IDs of the vulnerabilities the risk links from now on, and the risk version they are
     *                       based on
     * @return the risk with its new links
     */
    @Override
    @Transactional
    public ComplianceRiskResponse setRiskVulnerabilities(User user, UUID organizationId, UUID riskId,
                                                         ComplianceRiskVulnerabilitiesRequest request) {
        ComplianceRisk risk = riskValidator.ensureRiskExists(organizationId, riskId);
        List<Vulnerability> vulnerabilities = riskValidator.ensureVulnerabilitiesExist(organizationId,
                request.vulnerabilityIds());

        risk.getVulnerabilities().clear();
        risk.getVulnerabilities().addAll(vulnerabilities);
        risk = save(risk, user);

        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, RISK_VULNERABILITIES_SET, riskId, organizationId,
                vulnerabilities.size());

        return riskQueryService.toResponse(organizationId, risk);
    }

    /**
     * Purpose:
     * Records the caller as the risk's last editor and writes the risk with its links.
     *
     * Bigger picture:
     * A link change is a change of the risk, so the register shows who last touched it
     * even when no column of the risk changed.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param risk the risk with its replaced links
     * @param user the admin who saves
     * @return the saved risk
     */
    private ComplianceRisk save(ComplianceRisk risk, User user) {
        risk.setUpdatedBy(user);
        return riskRepository.saveAndFlush(risk);
    }
}
