package com.korur.oba.apps.kazan.compliance.service.impl;

// 1. Framework-level
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.constant.service.ComplianceAssetServiceLogConstant;
import com.korur.oba.apps.kazan.compliance.dto.internal.ComplianceAssetLinksInternal;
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
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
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
 * @updated 2026-12-06
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class ComplianceAssetQueryServiceImpl implements ComplianceAssetQueryService {

    // Tags every log line of this service with its class.
    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(ComplianceAssetQueryServiceImpl.class);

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

    // Turns the page, amount, sortBy and direction of the request into a Spring page request.
    private final SortResolver sortResolver;

    // Records each list request and its outcome with the caller's context.
    private final LoggingService loggingService;

    // Scopes the single read of an asset to the organization of the request.
    private final ComplianceAssetValidator assetValidator;

    /**
     * Purpose:
     * Lists one page of the organization's assets that match the filters, in the requested
     * order, with their criticality, risks and controls.
     *
     * Bigger picture:
     * Feeds the asset inventory screen. Paged, since a discovery sync can bring hundreds of
     * assets; the links are read in one query each for the assets of the page only, and the
     * page keeps the total that matched, so the screen can offer the next pages.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-07
     * @param organizationId the organization of the request
     * @param query the page, the optional search, key, category and status filters and the sort
     * @return the page of matching assets, with the total that matched
     */
    @Override
    public Page<ComplianceAssetListResponse> listAssets(UUID organizationId, ComplianceAssetQueryRequest query) {
        // Record which organization asks for which page of its inventory.
        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, ComplianceAssetServiceLogConstant.ASSETS_LISTING,
                organizationId, query.getPage(), query.getAmount());
        // Read one page of the organization's assets that match the filters, in the requested order.
        Page<ComplianceAsset> pageOfMatchingAssets = assetRepository.findAll(
                ComplianceAssetSpecification.filterBy(organizationId, query), sortResolver.toPageable(query));
        // Put together what the inventory shows for each asset on the page: its criticality, risks and controls.
        List<ComplianceAssetListResponse> inventoryRows = buildInventoryRows(organizationId,
                pageOfMatchingAssets.getContent());
        // Keep the page position and the total that matched, so the screen can offer the other pages.
        Page<ComplianceAssetListResponse> inventoryPage = new PageImpl<>(inventoryRows,
                pageOfMatchingAssets.getPageable(), pageOfMatchingAssets.getTotalElements());
        // Record how many assets the page holds and how many matched, to explain a page that looks too short.
        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, ComplianceAssetServiceLogConstant.ASSETS_LISTED,
                organizationId, inventoryRows.size(), inventoryPage.getTotalElements());
        return inventoryPage;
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
     * @updated 2026-12-07
     * @param organizationId the organization of the request
     * @param asset the asset
     * @return the detail response
     */
    @Override
    public ComplianceAssetDetailResponse toDetailResponse(UUID organizationId, ComplianceAsset asset) {
        // Record which asset's detail is put together, to trace an edit screen that shows old links.
        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, ComplianceAssetServiceLogConstant.ASSET_DETAIL_BUILDING,
                asset.getId(), organizationId);
        // Read the risks, controls and last editor of this one asset with the same reads a list row uses.
        ComplianceAssetLinksInternal links = readLinks(organizationId, List.of(asset));
        // Pick this asset's risks and controls out of the groups, an empty list when it has none.
        List<ComplianceRiskSummaryResponse> risksOfTheAsset = linkGrouper.linksOf(links.risks(), asset.getId());
        List<ComplianceControlLinkProjection> controlsOfTheAsset = linkGrouper.linksOf(links.controls(),
                asset.getId());
        // Put the detail together with the criticality of the moment and the version the next update sends back.
        ComplianceAssetDetailResponse assetDetail = assetMapper.toDetailResponse(asset,
                links.users().get(asset.getUpdatedById()), deriveCriticalityOfTheMoment(asset), risksOfTheAsset,
                controlsOfTheAsset);
        // Record how many risks and controls the detail holds, to explain a detail with missing links.
        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, ComplianceAssetServiceLogConstant.ASSET_DETAIL_BUILT,
                asset.getId(), organizationId, risksOfTheAsset.size(), controlsOfTheAsset.size());
        return assetDetail;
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
     * @updated 2026-12-07
     * @param organizationId the organization of the request
     * @param assetId        the asset
     * @return the asset's {@link ComplianceAssetDetailResponse}
     * @throws com.korur.oba.dojo.exception.internal.business.NotFoundException if the organization has
     *         no asset with the ID
     */
    @Override
    public ComplianceAssetDetailResponse getAsset(UUID organizationId, UUID assetId) {
        // Record which organization asks for which asset.
        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, ComplianceAssetServiceLogConstant.ASSET_READING,
                assetId, organizationId);
        // Read the asset within the organization, so another organization's asset reads as missing.
        ComplianceAsset asset = assetValidator.ensureAssetExists(organizationId, assetId);
        // Answer the same detail a write answers, so the edit screen sees one shape.
        ComplianceAssetDetailResponse assetDetail = toDetailResponse(organizationId, asset);
        // Record that the asset was read.
        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, ComplianceAssetServiceLogConstant.ASSET_READ,
                assetId, organizationId);
        return assetDetail;
    }

    /**
     * Builds the list rows of these assets, in their order, with their risks and controls.
     *
     * Step 1 - Answer an empty list at once:
     * No assets means nothing to show, so no link query runs for nothing.
     *
     * Step 2 - Read the links and editors:
     * {@link #readLinks} reads the risks, controls and last editors of all assets in one
     * query each.
     *
     * Step 3 - Build one response per asset:
     * Each asset gets its derived criticality, its last editor and its risks and
     * controls, an empty list when it has none, in the order of the input.
     *
     * @docType GUIDE
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-07
     * @param organizationId the organization of the request
     * @param assets the assets, in the order of the answer
     * @return one response per asset
     */
    private List<ComplianceAssetListResponse> buildInventoryRows(UUID organizationId, List<ComplianceAsset> assets) {
        // 1. Answer an empty list at once
        List<ComplianceAssetListResponse> responses = new ArrayList<>();
        // No assets means nothing to show, so no link query runs for nothing.
        if (assets.isEmpty()) {
            return responses;
        }

        // 2. Read the links and editors
        ComplianceAssetLinksInternal links = readLinks(organizationId, assets);

        // 3. Build one response per asset
        // Goal: one response per asset in the order of the input, each with its editor, criticality and links.
        for (ComplianceAsset asset : assets) {
            responses.add(assetMapper.toListResponse(asset, links.users().get(asset.getUpdatedById()),
                    deriveCriticalityOfTheMoment(asset), linkGrouper.linksOf(links.risks(), asset.getId()),
                    linkGrouper.linksOf(links.controls(), asset.getId())));
        }
        return responses;
    }

    /**
     * Reads the risk and control links and the last editors of these assets, grouped by asset.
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
     * Step 4 - Load the last editors:
     * The assets keep their last editor as a plain user ID, so the users of all assets
     * are loaded in one call through {@link ComplianceUserLookup#usersByIds}.
     *
     * @docType GUIDE
     * @author Merthan Tukus
     * @since 2026-12-07
     * @updated 2026-12-07
     * @param organizationId the organization of the request
     * @param assets the assets, never empty
     * @return the links and editors of the assets
     */
    private ComplianceAssetLinksInternal readLinks(UUID organizationId, List<ComplianceAsset> assets) {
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

        // 4. Load the last editors
        List<UUID> userIds = new ArrayList<>();
        // Goal: show who saved each asset last without one user query per row. We collect every editor ID first.
        for (ComplianceAsset asset : assets) {
            userIds.add(asset.getUpdatedById());
        }
        return new ComplianceAssetLinksInternal(risks, controls, userLookup.usersByIds(userIds));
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
    private ComplianceAssetLevel deriveCriticalityOfTheMoment(ComplianceAsset asset) {
        return criticalityCalculator.criticalityOf(asset.getConfidentiality(), asset.getIntegrity(),
                asset.getAvailability());
    }
}
