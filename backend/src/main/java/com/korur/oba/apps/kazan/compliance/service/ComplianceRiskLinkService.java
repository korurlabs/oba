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
 * Purpose:
 * Replaces the links of a risk to assets, requirements and vulnerabilities. A link holds only the two
 * IDs: links that stay are kept, new ones are added and missing ones are deleted. Every method answers
 * the full risk, so the derived controls refresh. The organization ADMIN role is checked by the access
 * interceptor.
 *
 * Bigger picture:
 * Called by {@link com.korur.oba.apps.kazan.compliance.controller.ComplianceRiskController} for the three link
 * endpoints. Kept apart from {@link ComplianceRiskService} because links are replaced as whole lists, one kind
 * at a time, while the risk fields are written as one record. The risk owns the join rows, so a link change
 * bumps its version: every request names the version the client read, and a write against a risk that changed
 * since is refused with 409 and the stored version instead of overwriting the newer change.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-06
 * @updated 2026-12-06
 */
public interface ComplianceRiskLinkService {

    /**
     * Purpose:
     * Replaces the assets a risk of the organization is a scenario on. The list must name at least one
     * asset, and every asset must belong to the organization.
     *
     * Bigger picture:
     * A risk is a scenario on assets, so the list may not be empty; the risk's level does not change with
     * its assets.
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
     */
    ComplianceRiskResponse setRiskAssets(User user, UUID organizationId, UUID riskId,
                                         ComplianceRiskAssetsRequest request);

    /**
     * Purpose:
     * Replaces the links of a risk of the organization to the requirements of one framework; links to
     * other frameworks stay and an empty list unlinks the framework. Every ID must be a requirement of the
     * named framework.
     *
     * Bigger picture:
     * Links are replaced per framework, so editing the ISO/IEC 27001 links never drops the links of
     * another framework. The controls of a risk are derived from these requirements, so the answer carries
     * the new controls.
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
     */
    ComplianceRiskResponse setRiskRequirements(User user, UUID organizationId, UUID riskId,
                                               ComplianceRiskRequirementsRequest request);

    /**
     * Purpose:
     * Replaces the vulnerabilities that make a risk of the organization more likely; an empty list unlinks
     * them all. Every ID must be a live vulnerability of the organization. The score is not changed.
     *
     * Bigger picture:
     * Shows why a risk is likely. Likelihood and impact are set by the assessor, so the score stays as it
     * is.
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
     */
    ComplianceRiskResponse setRiskVulnerabilities(User user, UUID organizationId, UUID riskId,
                                                  ComplianceRiskVulnerabilitiesRequest request);
}
