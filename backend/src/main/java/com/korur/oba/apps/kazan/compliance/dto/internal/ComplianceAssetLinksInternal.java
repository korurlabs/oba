package com.korur.oba.apps.kazan.compliance.dto.internal;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.dto.projection.ComplianceAssetPartCountProjection;
import com.korur.oba.apps.kazan.compliance.dto.projection.ComplianceControlLinkProjection;
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceRiskSummaryResponse;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceAsset;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceAssetSource;
import com.korur.oba.apps.kazan.compliance.service.impl.ComplianceAssetQueryServiceImpl;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.organization.enums.OrganizationMemberPosition;

/**
 * Purpose:
 * Holds the links, users, owner positions, parents, part counts and supplier names of a set of assets, grouped
 * by asset ID, and the last complete sync of each discovery source.
 *
 * Bigger picture:
 * Read once by {@link ComplianceAssetQueryServiceImpl} for a list or a detail, so a row
 * and a detail always show the same risks, controls, editor, reviewer, owner, parent, missing flag,
 * part counts and supplier.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-07
 * @updated 2026-12-19
 * @param risks    the risk summaries per asset ID, by risk number
 * @param controls the control links per asset ID, by control number
 * @param users    the last editors, reviewers and owners by user ID
 * @param ownerPositions the positions the owners hold in the organization by user ID, each in the order of the
 *                       position list; an owner without one is absent
 * @param parents  the parents of the LINKED finds by asset ID
 * @param partCounts the part and missing part counts by asset ID; an asset without parts has no entry
 * @param lastSucceededAtBySource the start of each source's last complete sync; a source that never
 *                                succeeded has no entry
 * @param supplierNames the names of the Otak suppliers the assets name, by relation ID; a supplier gone from
 *                      Otak is absent
 */
public record ComplianceAssetLinksInternal(

        // The risks each asset is a scenario of, per asset ID, by risk number.
        Map<UUID, List<ComplianceRiskSummaryResponse>> risks,

        // The controls that protect each asset, per asset ID, by control number.
        Map<UUID, List<ComplianceControlLinkProjection>> controls,

        // The last editors, reviewers and owners of the assets, by user ID.
        Map<UUID, User> users,

        // The positions the owners hold in the organization, by user ID; an owner without a position is absent.
        Map<UUID, List<OrganizationMemberPosition>> ownerPositions,

        // The assets the LINKED finds are part of, by asset ID.
        Map<UUID, ComplianceAsset> parents,

        // The part counts of the assets that have parts, by asset ID.
        Map<UUID, ComplianceAssetPartCountProjection> partCounts,

        // The start of the last complete sync of each source that ever succeeded.
        Map<ComplianceAssetSource, Instant> lastSucceededAtBySource,

        // The names of the Otak suppliers the assets name, by relation ID.
        Map<UUID, String> supplierNames
) {
}
