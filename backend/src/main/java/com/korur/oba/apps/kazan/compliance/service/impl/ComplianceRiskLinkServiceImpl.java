package com.korur.oba.apps.kazan.compliance.service.impl;

// 1. Framework-level
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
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
import com.korur.oba.apps.kazan.compliance.mapper.ComplianceLinkReplacement;
import com.korur.oba.apps.kazan.compliance.mapper.ComplianceRiskMapperHelper;
import com.korur.oba.apps.kazan.compliance.repository.ComplianceRiskRepository;
import com.korur.oba.apps.kazan.compliance.service.ComplianceRiskLinkService;
import com.korur.oba.apps.kazan.compliance.service.ComplianceRiskQueryService;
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
 * Each write checks the version the client read against the stored one, so a replace
 * from an older screen never silently drops a link someone added meanwhile. Then one
 * {@link ComplianceRiskMapperHelper} call resolves every new target against the risk's
 * organization, or against the named framework for requirements, and changes the set
 * the risk owns; the caller is recorded as the risk's last editor. A link change bumps
 * the risk's version. The score never changes through a link. The organization ADMIN
 * role is checked once per request by the access interceptor.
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

    // Loads the risk of the organization and checks the version the client read.
    private final ComplianceRiskValidator riskValidator;

    // Resolves the framework whose requirement links a replace covers.
    private final ComplianceFrameworkValidator frameworkValidator;

    // Resolves the requested IDs and applies them to the risk's link sets.
    private final ComplianceRiskMapperHelper riskMapperHelper;

    // Builds the answer of a write in the same shape as a register row.
    private final ComplianceRiskQueryService riskQueryService;

    // Records each replace for the audit trail of the logs.
    private final LoggingService loggingService;

    /**
     * Replaces the assets a risk of the organization is a scenario on.
     *
     * Step 1 - Load the risk and check its version:
     * The risk must belong to the organization, and the version the client read must
     * be the stored one, checked by {@link ComplianceRiskValidator#ensureVersion}, so a
     * replace from an older screen is refused with 409.
     *
     * Step 2 - Replace the assets:
     * One {@link ComplianceRiskMapperHelper#replaceAssets} call resolves the IDs, which
     * must all name assets of the organization or the whole replace is refused naming
     * the foreign IDs, and changes the risk's asset set to exactly those assets.
     *
     * Step 3 - Save, log and return the risk:
     * The caller is recorded as the last editor, the counts are logged, and the answer
     * has the same shape as a register row, with the bumped version.
     *
     * @docType GUIDE
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param user           the admin who saves
     * @param organizationId the organization of the request
     * @param riskId         the risk
     * @param request        the IDs of the assets the risk is on from now on, and the risk version they are based on
     * @return the risk with its new links
     * @throws com.korur.oba.dojo.exception.internal.business.ConflictException if the risk changed since
     *         the client read it
     */
    @Override
    @Transactional
    public ComplianceRiskResponse setRiskAssets(User user, UUID organizationId, UUID riskId,
                                                ComplianceRiskAssetsRequest request) {
        // 1. Load the risk and check its version
        ComplianceRisk risk = riskValidator.ensureRiskExists(organizationId, riskId);
        riskValidator.ensureVersion(organizationId, risk, request.version());

        // 2. Replace the assets
        ComplianceLinkReplacement<ComplianceAsset> change = riskMapperHelper.replaceAssets(organizationId, risk,
                request.assetIds());

        // 3. Save, log and return the risk
        risk = save(risk, user);

        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, RISK_ASSETS_SET, riskId, organizationId,
                change.linked().size(), change.added(), change.removed());

        return riskQueryService.toResponse(organizationId, risk);
    }

    /**
     * Replaces the requirements of one framework a risk of the organization is linked to.
     *
     * Step 1 - Load the risk, check its version and resolve the framework:
     * The risk must belong to the organization, the version the client read must be
     * the stored one, checked by {@link ComplianceRiskValidator#ensureVersion}, and the
     * framework must exist.
     *
     * Step 2 - Replace the links of that framework only:
     * One {@link ComplianceRiskMapperHelper#replaceRequirements} call resolves the IDs,
     * which must all name requirements of that framework or the whole replace is refused
     * naming the IDs that do not, and replaces the risk's links to that framework's
     * requirements. Links to the requirements of other frameworks stay, so a client that
     * edits one framework never drops another's links.
     *
     * Step 3 - Save, log and return the risk:
     * The caller is recorded as the last editor, the replace is logged with the
     * framework and the counts, and the answer has the same shape as a register row,
     * with the controls derived from the new requirements and the bumped version.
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
     * @throws com.korur.oba.dojo.exception.internal.business.ConflictException if the risk changed since
     *         the client read it
     */
    @Override
    @Transactional
    public ComplianceRiskResponse setRiskRequirements(User user, UUID organizationId, UUID riskId,
                                                      ComplianceRiskRequirementsRequest request) {
        // 1. Load the risk, check its version and resolve the framework
        ComplianceRisk risk = riskValidator.ensureRiskExists(organizationId, riskId);
        riskValidator.ensureVersion(organizationId, risk, request.version());
        ComplianceFramework framework = frameworkValidator.ensureFrameworkExists(request.frameworkKey());

        // 2. Replace the links of that framework only
        ComplianceLinkReplacement<ComplianceRequirement> change = riskMapperHelper.replaceRequirements(
                organizationId, risk, framework, request.requirementIds());

        // 3. Save, log and return the risk
        risk = save(risk, user);

        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, RISK_REQUIREMENTS_SET, riskId, organizationId,
                framework.getKey(), change.linked().size(), change.added(), change.removed());

        return riskQueryService.toResponse(organizationId, risk);
    }

    /**
     * Replaces the vulnerabilities a risk of the organization is linked to.
     *
     * Step 1 - Load the risk and check its version:
     * The risk must belong to the organization, and the version the client read must
     * be the stored one, checked by {@link ComplianceRiskValidator#ensureVersion}.
     *
     * Step 2 - Replace the vulnerabilities:
     * One {@link ComplianceRiskMapperHelper#replaceVulnerabilities} call resolves the
     * IDs, which must all name live vulnerabilities of the organization or the whole
     * replace is refused naming the IDs, so a risk never points at a deleted or foreign
     * vulnerability.
     *
     * Step 3 - Save, log and return the risk:
     * The caller is recorded as the last editor, the counts are logged, and the answer
     * has the same shape as a register row, with the bumped version.
     *
     * @docType GUIDE
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param user           the admin who saves
     * @param organizationId the organization of the request
     * @param riskId         the risk
     * @param request        the IDs of the vulnerabilities the risk links from now on, and the risk version they are
     *                       based on
     * @return the risk with its new links
     * @throws com.korur.oba.dojo.exception.internal.business.ConflictException if the risk changed since
     *         the client read it
     */
    @Override
    @Transactional
    public ComplianceRiskResponse setRiskVulnerabilities(User user, UUID organizationId, UUID riskId,
                                                         ComplianceRiskVulnerabilitiesRequest request) {
        // 1. Load the risk and check its version
        ComplianceRisk risk = riskValidator.ensureRiskExists(organizationId, riskId);
        riskValidator.ensureVersion(organizationId, risk, request.version());

        // 2. Replace the vulnerabilities
        ComplianceLinkReplacement<Vulnerability> change = riskMapperHelper.replaceVulnerabilities(organizationId,
                risk, request.vulnerabilityIds());

        // 3. Save, log and return the risk
        risk = save(risk, user);

        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, RISK_VULNERABILITIES_SET, riskId, organizationId,
                change.linked().size(), change.added(), change.removed());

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
