package com.korur.oba.apps.kazan.compliance.service.impl;

// 1. Framework-level
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

// 2. Third-party

// 3. Java SDK
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.dto.request.ComplianceRiskAssetsRequest;
import com.korur.oba.apps.kazan.compliance.dto.request.ComplianceRiskRequirementsRequest;
import com.korur.oba.apps.kazan.compliance.dto.request.ComplianceRiskVulnerabilitiesRequest;
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceRiskResponse;
import com.korur.oba.apps.kazan.compliance.service.ComplianceRiskLinkService;
import com.korur.oba.dojo.exception.internal.infrastructure.NotImplementedException;
import com.korur.oba.shrine.identity.entity.User;

/**
 * Purpose:
 * Implements the risk link writes of {@link ComplianceRiskLinkService}.
 *
 * Bigger picture:
 * Not implemented yet: answers 501 through {@link NotImplementedException}, so the endpoint keeps its path,
 * access rule and payloads and a call never reaches made-up data. The contract of every method is on
 * the interface.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-06
 * @updated 2026-12-06
 */
@Service
public class ComplianceRiskLinkServiceImpl implements ComplianceRiskLinkService {

    /**
     * Purpose:
     * Answers {@link ComplianceRiskLinkService#setRiskAssets} with 501.
     *
     * Bigger picture:
     * Not implemented yet: answers 501 through {@link NotImplementedException}, so the endpoint keeps its path,
     * access rule and payloads and a call never reaches made-up data.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param user the authenticated user, recorded as the risk's last editor
     * @param organizationId the organization of the request
     * @param riskId the risk
     * @param request the asset IDs and the risk version they are based on
     * @return the risk with its new assets
     * @throws NotImplementedException always, until the logic is built
     */
    @Override
    @Transactional
    public ComplianceRiskResponse setRiskAssets(User user, UUID organizationId, UUID riskId,
            ComplianceRiskAssetsRequest request) {
        throw new NotImplementedException();
    }

    /**
     * Purpose:
     * Answers {@link ComplianceRiskLinkService#setRiskRequirements} with 501.
     *
     * Bigger picture:
     * Not implemented yet: answers 501 through {@link NotImplementedException}, so the endpoint keeps its path,
     * access rule and payloads and a call never reaches made-up data.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param user the authenticated user, recorded as the risk's last editor
     * @param organizationId the organization of the request
     * @param riskId the risk
     * @param request the framework key, the requirement IDs and the risk version they are based on
     * @return the risk with its new requirements and derived controls
     * @throws NotImplementedException always, until the logic is built
     */
    @Override
    @Transactional
    public ComplianceRiskResponse setRiskRequirements(User user, UUID organizationId, UUID riskId,
            ComplianceRiskRequirementsRequest request) {
        throw new NotImplementedException();
    }

    /**
     * Purpose:
     * Answers {@link ComplianceRiskLinkService#setRiskVulnerabilities} with 501.
     *
     * Bigger picture:
     * Not implemented yet: answers 501 through {@link NotImplementedException}, so the endpoint keeps its path,
     * access rule and payloads and a call never reaches made-up data.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param user the authenticated user, recorded as the risk's last editor
     * @param organizationId the organization of the request
     * @param riskId the risk
     * @param request the vulnerability IDs and the risk version they are based on
     * @return the risk with its new vulnerabilities
     * @throws NotImplementedException always, until the logic is built
     */
    @Override
    @Transactional
    public ComplianceRiskResponse setRiskVulnerabilities(User user, UUID organizationId, UUID riskId,
            ComplianceRiskVulnerabilitiesRequest request) {
        throw new NotImplementedException();
    }
}
