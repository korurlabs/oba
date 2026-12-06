package com.korur.oba.apps.kazan.compliance.service.impl;

// 1. Framework-level
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.dto.projection.ComplianceControlLinkProjection;
import com.korur.oba.apps.kazan.compliance.dto.projection.ComplianceRiskAssetLinkProjection;
import com.korur.oba.apps.kazan.compliance.dto.request.ComplianceAssetQueryRequest;
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceAssetDetailResponse;
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceAssetListResponse;
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceRiskSummaryResponse;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceAsset;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceAssetLevel;
import com.korur.oba.apps.kazan.compliance.helper.ComplianceAssetCriticalityCalculator;
import com.korur.oba.apps.kazan.compliance.helper.ComplianceLinkGrouper;
import com.korur.oba.apps.kazan.compliance.helper.ComplianceRiskLevelCalculator;
import com.korur.oba.apps.kazan.compliance.helper.ComplianceUserLookup;
import com.korur.oba.apps.kazan.compliance.mapper.ComplianceAssetMapper;
import com.korur.oba.apps.kazan.compliance.repository.ComplianceAssetRepository;
import com.korur.oba.apps.kazan.compliance.repository.ComplianceControlRepository;
import com.korur.oba.apps.kazan.compliance.repository.ComplianceRiskRepository;
import com.korur.oba.apps.kazan.compliance.service.ComplianceAssetQueryService;
import com.korur.oba.apps.kazan.compliance.specification.ComplianceAssetSpecification;
import com.korur.oba.apps.kazan.compliance.validator.ComplianceAssetValidator;
import com.korur.oba.dojo.dto.SortResolver;
import com.korur.oba.shrine.identity.entity.User;

/**
 * Purpose:
 * Implements {@link ComplianceAssetQueryService}: the reads of an organization's asset
 * inventory.
 *
 * Bigger picture:
 * A list reads the risks and controls of all listed assets in one query each, so the
 * number of queries does not grow with the number of assets. Criticalities and risk
 * levels are computed on every read, never stored, so a changed rating shows at once.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-06
 * @updated 2026-12-07
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class ComplianceAssetQueryServiceImpl implements ComplianceAssetQueryService {

    // Reads the organization's assets by the list filters.
    private final ComplianceAssetRepository assetRepository;

    // Reads the risk links of the listed assets in one query.
    private final ComplianceRiskRepository riskRepository;

    // Reads the control links of the listed assets in one query.
    private final ComplianceControlRepository controlRepository;

    // Builds the asset responses and the risk summaries inside them.
    private final ComplianceAssetMapper assetMapper;

    // Derives an asset's criticality from its confidentiality, integrity and availability.
    private final ComplianceAssetCriticalityCalculator criticalityCalculator;

    // Derives the level of each linked risk from its score.
    private final ComplianceRiskLevelCalculator levelCalculator;

    // Groups the link rows by asset, keeping the order of the query.
    private final ComplianceLinkGrouper linkGrouper;

    // Loads the last editors of all listed assets in one call.
    private final ComplianceUserLookup userLookup;

    // Turns the sortBy and direction of the request into a Spring sort.
    private final SortResolver sortResolver;

    // Scopes the single read of an asset to the organization of the request.
    private final ComplianceAssetValidator assetValidator;

    /**
     * Purpose:
     * Lists the organization's assets that match the filters, in the requested order,
     * with their criticality, risks and controls.
     *
     * Bigger picture:
     * Feeds the asset inventory screen. Not paged, since an inventory holds tens of
     * assets; the links are read in one query each for the whole list.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param organizationId the organization of the request
     * @param query the optional search, key, category and status filters and the sort
     * @return the matching assets
     */
    @Override
    public List<ComplianceAssetListResponse> listAssets(UUID organizationId, ComplianceAssetQueryRequest query) {
        List<ComplianceAsset> assets = assetRepository.findAll(
                ComplianceAssetSpecification.filterBy(organizationId, query), sortResolver.toSort(query));
        return toListResponses(organizationId, assets);
    }

    /**
     * Purpose:
     * Builds the detail response of one asset of the organization, with its criticality,
     * risks, controls and version.
     *
     * Bigger picture:
     * Lets a write answer with everything the edit screen needs, so the client can send
     * its next update without reading the asset again. The links are read by
     * {@link #readLinks}, the same reads a list row uses, so a row and a detail show the
     * same values.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param organizationId the organization of the request
     * @param asset the asset
     * @return the detail response
     */
    @Override
    public ComplianceAssetDetailResponse toDetailResponse(UUID organizationId, ComplianceAsset asset) {
        AssetLinks links = readLinks(organizationId, List.of(asset));
        return assetMapper.toDetailResponse(asset, links.users().get(asset.getUpdatedById()),
                links.users().get(asset.getReviewedById()), links.parents().get(asset.getPartOfId()),
                criticalityOf(asset), linkGrouper.linksOf(links.risks(), asset.getId()),
                linkGrouper.linksOf(links.controls(), asset.getId()));
    }

    /**
     * Purpose:
     * Reads one asset of the organization with its criticality, risks, controls and
     * version.
     *
     * Bigger picture:
     * Backs GET /kazan/compliance/assets/{assetId}, which an edit screen calls before it
     * shows the form. {@link ComplianceAssetValidator#ensureAssetExists} scopes the read
     * to the organization, so another organization's asset reads as missing.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param organizationId the organization of the request
     * @param assetId        the asset
     * @return the asset's {@link ComplianceAssetDetailResponse}
     * @throws com.korur.oba.dojo.exception.internal.business.NotFoundException if the organization has
     *         no asset with the ID
     */
    @Override
    public ComplianceAssetDetailResponse getAsset(UUID organizationId, UUID assetId) {
        ComplianceAsset asset = assetValidator.ensureAssetExists(organizationId, assetId);
        return toDetailResponse(organizationId, asset);
    }

    /**
     * Builds the list rows of these assets, in their order, with their risks, controls,
     * editors and parents.
     *
     * Step 1 - Answer an empty list at once:
     * No assets means nothing to show, so no link query runs for nothing.
     *
     * Step 2 - Read the links, users and parents:
     * {@link #readLinks} reads the risks, controls, last editors, reviewers and parents of
     * all assets in one query each. The asset list and a discovery review both answer
     * with these rows, so a bulk write costs the same queries as one list page.
     *
     * Step 3 - Build one response per asset:
     * Each asset gets its derived criticality, its last editor, its reviewer, its parent
     * and its risks and controls, an empty list when it has none, in the order of the input.
     *
     * @docType GUIDE
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-07
     * @param organizationId the organization of the request
     * @param assets the assets, in the order of the answer
     * @return one response per asset
     */
    @Override
    public List<ComplianceAssetListResponse> toListResponses(UUID organizationId, List<ComplianceAsset> assets) {
        // 1. Answer an empty list at once
        List<ComplianceAssetListResponse> responses = new ArrayList<>();
        // No assets means nothing to show, so no link query runs for nothing.
        if (assets.isEmpty()) {
            return responses;
        }

        // 2. Read the links, users and parents
        AssetLinks links = readLinks(organizationId, assets);

        // 3. Build one response per asset
        // Goal: one response per asset in the order of the input, each with its editor, reviewer, parent,
        // criticality and links. A missing user or parent stays null, which the mapper turns into null names.
        for (ComplianceAsset asset : assets) {
            responses.add(assetMapper.toListResponse(asset, links.users().get(asset.getUpdatedById()),
                    links.users().get(asset.getReviewedById()), links.parents().get(asset.getPartOfId()),
                    criticalityOf(asset), linkGrouper.linksOf(links.risks(), asset.getId()),
                    linkGrouper.linksOf(links.controls(), asset.getId())));
        }
        return responses;
    }

    /**
     * Reads the risk and control links, the last editors, the reviewers and the parents of
     * these assets, grouped by asset.
     *
     * Step 1 - Collect the asset IDs:
     * The IDs of all assets are collected for the two link queries.
     *
     * Step 2 - Read and group the risk links:
     * The risk links of all assets are read in one query and grouped by asset, each
     * turned into a risk summary with the level of its score.
     *
     * Step 3 - Read and group the control links:
     * The control links of all assets are read in one query and grouped by asset.
     *
     * Step 4 - Load the last editors and reviewers:
     * The assets keep their last editor and their reviewer as plain user IDs, so the users
     * of all assets are loaded in one call through {@link ComplianceUserLookup#usersByIds}.
     *
     * Step 5 - Load the parents:
     * A LINKED find keeps the keyed asset it is part of as a plain ID, so the parents of
     * all assets are loaded in one query, scoped to the organization, for their key and name.
     *
     * @docType GUIDE
     * @author Merthan Tukus
     * @since 2026-12-07
     * @updated 2026-12-07
     * @param organizationId the organization of the request
     * @param assets the assets, never empty
     * @return the links, users and parents of the assets
     */
    private AssetLinks readLinks(UUID organizationId, List<ComplianceAsset> assets) {
        // 1. Collect the asset IDs
        List<UUID> assetIds = new ArrayList<>();
        // Goal: read the links of all assets in one query each. We collect the ID of every listed asset first.
        for (ComplianceAsset asset : assets) {
            assetIds.add(asset.getId());
        }

        // 2. Read and group the risk links
        Map<UUID, List<ComplianceRiskSummaryResponse>> risks = new HashMap<>();
        // Goal: the register shows which risks threaten each asset. Each link row becomes a risk summary of its asset.
        for (ComplianceRiskAssetLinkProjection link : riskRepository.findAssetLinksByAssetIds(organizationId,
                assetIds)) {
            linkGrouper.addTo(risks, link.getAssetId(),
                    assetMapper.toRiskSummary(link, levelCalculator.levelOf(link.getRiskScore())));
        }

        // 3. Read and group the control links
        Map<UUID, List<ComplianceControlLinkProjection>> controls = new HashMap<>();
        // Goal: the register shows which controls protect each asset. Each link row is added to its asset's group.
        for (ComplianceControlLinkProjection link : controlRepository.findAssetLinksByAssetIds(organizationId,
                assetIds)) {
            linkGrouper.addTo(controls, link.getOwnerId(), link);
        }

        // 4. Load the last editors and reviewers
        List<UUID> userIds = new ArrayList<>();
        // Goal: show who saved and who reviewed each asset without one user query per row. We collect every editor
        // and reviewer ID first; the lookup skips the null IDs of assets without one.
        for (ComplianceAsset asset : assets) {
            userIds.add(asset.getUpdatedById());
            userIds.add(asset.getReviewedById());
        }

        // 5. Load the parents
        Set<UUID> parentIds = new LinkedHashSet<>();
        // Goal: a LINKED find shows the key and name of the asset it is part of. We collect each parent ID once.
        for (ComplianceAsset asset : assets) {
            // Only a LINKED find has a parent; every other asset is skipped.
            if (asset.getPartOfId() != null) {
                parentIds.add(asset.getPartOfId());
            }
        }
        Map<UUID, ComplianceAsset> parents = new HashMap<>();
        // No LINKED find in the set means no parent to load, so no query runs for nothing.
        if (!parentIds.isEmpty()) {
            // Goal: the mapper finds each find's parent by ID. We key every loaded parent by its ID.
            for (ComplianceAsset parent : assetRepository.findByOrganizationIdAndIdInOrderByNumberAsc(organizationId,
                    parentIds)) {
                parents.put(parent.getId(), parent);
            }
        }
        return new AssetLinks(risks, controls, userLookup.usersByIds(userIds), parents);
    }

    /**
     * Purpose:
     * Derives an asset's criticality from its confidentiality, integrity and availability.
     *
     * Bigger picture:
     * A row and a detail both show the criticality of the moment, never a stored one, so
     * a change of the calculator shows on the next read.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-07
     * @updated 2026-12-07
     * @param asset the asset
     * @return the asset's criticality
     */
    private ComplianceAssetLevel criticalityOf(ComplianceAsset asset) {
        return criticalityCalculator.criticalityOf(asset.getConfidentiality(), asset.getIntegrity(),
                asset.getAvailability());
    }

    /**
     * Purpose:
     * Holds the links, users and parents of a set of assets, grouped by asset ID.
     *
     * Bigger picture:
     * Lets a list and a detail share one set of reads, so a row and a detail always show
     * the same risks, controls, editor, reviewer and parent.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-07
     * @updated 2026-12-07
     * @param risks    the risk summaries per asset ID, by risk number
     * @param controls the control links per asset ID, by control number
     * @param users    the last editors and reviewers by user ID
     * @param parents  the parents of the LINKED finds by asset ID
     */
    private record AssetLinks(Map<UUID, List<ComplianceRiskSummaryResponse>> risks,
                              Map<UUID, List<ComplianceControlLinkProjection>> controls,
                              Map<UUID, User> users,
                              Map<UUID, ComplianceAsset> parents) {
    }
}
