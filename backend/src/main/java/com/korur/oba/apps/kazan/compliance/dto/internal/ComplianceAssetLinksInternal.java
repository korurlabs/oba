package com.korur.oba.apps.kazan.compliance.dto.internal;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.List;
import java.util.Map;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.dto.projection.ComplianceControlLinkProjection;
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceRiskSummaryResponse;
import com.korur.oba.apps.kazan.compliance.service.impl.ComplianceAssetQueryServiceImpl;
import com.korur.oba.shrine.identity.entity.User;

/**
 * Purpose:
 * Holds the links and last editors of a set of assets, grouped by asset ID.
 *
 * Bigger picture:
 * Read once by {@link ComplianceAssetQueryServiceImpl} for a list or a detail, so a row
 * and a detail always show the same risks, controls and editor.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-07
 * @updated 2026-12-07
 * @param risks    the risk summaries per asset ID, by risk number
 * @param controls the control links per asset ID, by control number
 * @param users    the last editors by user ID
 */
public record ComplianceAssetLinksInternal(

        // The risks each asset is a scenario of, per asset ID, by risk number.
        Map<UUID, List<ComplianceRiskSummaryResponse>> risks,

        // The controls that protect each asset, per asset ID, by control number.
        Map<UUID, List<ComplianceControlLinkProjection>> controls,

        // The last editors of the assets, by user ID.
        Map<UUID, User> users
) {
}
