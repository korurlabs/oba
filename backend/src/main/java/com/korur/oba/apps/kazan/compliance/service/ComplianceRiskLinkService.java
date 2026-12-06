package com.korur.oba.apps.kazan.compliance.service;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.dto.request.ComplianceRiskAssetsRequest;
import com.korur.oba.apps.kazan.compliance.dto.request.ComplianceRiskRequirementsRequest;
import com.korur.oba.apps.kazan.compliance.dto.request.ComplianceRiskVulnerabilitiesRequest;
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceRiskResponse;
import com.korur.oba.shrine.identity.entity.User;

/**
 * Replaces the links of a risk to assets, requirements and vulnerabilities. A link
 * holds only the two IDs: links that stay are kept, new ones are added and missing
 * ones are deleted. Every method answers the full risk, so the derived controls refresh. The
 * organization ADMIN role is checked by the access interceptor.
 */
public interface ComplianceRiskLinkService {

    /**
     * Replaces the assets a risk of the organization is a scenario on. The list must
     * name at least one asset, and every asset must belong to the organization.
     *
     * @param user           the authenticated user, recorded as the risk's last editor
     * @param organizationId the organization of the request
     * @param riskId         the risk
     * @param request        the asset IDs
     * @return the risk with its new assets
     */
    ComplianceRiskResponse setRiskAssets(User user, UUID organizationId, UUID riskId,
                                         ComplianceRiskAssetsRequest request);

    /**
     * Replaces the links of a risk of the organization to the requirements of one
     * framework; links to other frameworks stay and an empty list unlinks the
     * framework. Every ID must be a requirement of the named framework.
     *
     * @param user           the authenticated user, recorded as the risk's last editor
     * @param organizationId the organization of the request
     * @param riskId         the risk
     * @param request        the framework key and the requirement IDs
     * @return the risk with its new requirements and derived controls
     */
    ComplianceRiskResponse setRiskRequirements(User user, UUID organizationId, UUID riskId,
                                               ComplianceRiskRequirementsRequest request);

    /**
     * Replaces the vulnerabilities that make a risk of the organization more likely;
     * an empty list unlinks them all. Every ID must be a live vulnerability of the
     * organization. The score is not changed.
     *
     * @param user           the authenticated user, recorded as the risk's last editor
     * @param organizationId the organization of the request
     * @param riskId         the risk
     * @param request        the vulnerability IDs
     * @return the risk with its new vulnerabilities
     */
    ComplianceRiskResponse setRiskVulnerabilities(User user, UUID organizationId, UUID riskId,
                                                  ComplianceRiskVulnerabilitiesRequest request);
}
