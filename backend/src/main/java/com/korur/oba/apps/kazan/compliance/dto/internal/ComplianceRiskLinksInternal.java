package com.korur.oba.apps.kazan.compliance.dto.internal;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.List;
import java.util.Map;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.dto.projection.ComplianceRiskRequirementLinkProjection;
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceAssetSummaryResponse;
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceRequirementControlResponse;
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceRiskVulnerabilityResponse;
import com.korur.oba.apps.kazan.compliance.service.impl.ComplianceRiskQueryServiceImpl;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.organization.enums.OrganizationMemberPosition;

/**
 * Purpose:
 * Holds the links, last editors and owners of a set of risks, grouped by risk ID.
 *
 * Bigger picture:
 * Read once by {@link ComplianceRiskQueryServiceImpl} for a list or a detail, so a row
 * and a detail always show the same assets, controls, requirements, vulnerabilities and
 * editor and owner. The controls are the risk's own links; the requirements are derived from them.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-07
 * @updated 2026-12-09
 * @param assets          the asset summaries per risk ID, by asset number
 * @param controls        the control summaries per risk ID, by control number
 * @param requirements    the distinct requirements met by each risk's controls, per risk ID, in framework and
 *                        document order
 * @param vulnerabilities the vulnerability summaries per risk ID, by vulnerability number
 * @param users           the last editors, the owners and the approvers by user ID
 * @param ownerPositions  the positions the owners hold in the organization by user ID, each in the order of the
 *                        position list; an owner without one is absent
 */
public record ComplianceRiskLinksInternal(

        // The assets each risk is a scenario on, per risk ID, by asset number.
        Map<UUID, List<ComplianceAssetSummaryResponse>> assets,

        // The controls chosen to treat each risk, per risk ID, by control number.
        Map<UUID, List<ComplianceRequirementControlResponse>> controls,

        // The requirements met by each risk's controls, once each, per risk ID, in framework and document order.
        Map<UUID, List<ComplianceRiskRequirementLinkProjection>> requirements,

        // The vulnerabilities each risk cites, per risk ID, by vulnerability number.
        Map<UUID, List<ComplianceRiskVulnerabilityResponse>> vulnerabilities,

        // The last editors, the owners and the approvers of the risks, by user ID.
        Map<UUID, User> users,

        // The positions the owners hold in the organization, by user ID; an owner without a position is absent.
        Map<UUID, List<OrganizationMemberPosition>> ownerPositions
) {
}
