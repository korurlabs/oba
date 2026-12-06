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
 * Implements the replacement of a risk's links. Each write checks every new target
 * against the risk's organization, or against the named framework for requirements,
 * replaces the set the risk owns, and records the caller as the risk's last editor.
 * The score never changes through a link.
 */
@Service
@RequiredArgsConstructor
public class ComplianceRiskLinkServiceImpl implements ComplianceRiskLinkService {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(ComplianceRiskLinkServiceImpl.class);

    private final ComplianceRiskRepository riskRepository;
    private final ComplianceRiskValidator riskValidator;
    private final ComplianceAssetValidator assetValidator;
    private final ComplianceFrameworkValidator frameworkValidator;
    private final ComplianceRiskQueryService riskQueryService;
    private final LoggingService loggingService;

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

    @Override
    @Transactional
    public ComplianceRiskResponse setRiskRequirements(User user, UUID organizationId, UUID riskId,
                                                      ComplianceRiskRequirementsRequest request) {
        ComplianceRisk risk = riskValidator.ensureRiskExists(organizationId, riskId);
        ComplianceFramework framework = frameworkValidator.ensureFrameworkExists(request.frameworkKey());
        List<ComplianceRequirement> requirements = riskValidator.ensureRequirementsInFramework(framework,
                request.requirementIds(), riskId, organizationId);

        // Links to the requirements of other frameworks stay.
        Iterator<ComplianceRequirement> linked = risk.getRequirements().iterator();
        while (linked.hasNext()) {
            if (linked.next().getFramework().getId().equals(framework.getId())) {
                linked.remove();
            }
        }
        risk.getRequirements().addAll(requirements);
        risk = save(risk, user);

        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, RISK_REQUIREMENTS_SET, riskId, organizationId,
                framework.getKey(), requirements.size());

        return riskQueryService.toResponse(organizationId, risk);
    }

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
     * Records the caller as the risk's last editor and writes the risk with its links.
     */
    private ComplianceRisk save(ComplianceRisk risk, User user) {
        risk.setUpdatedBy(user);
        return riskRepository.saveAndFlush(risk);
    }
}
