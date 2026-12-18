package com.korur.oba.apps.kazan.compliance.service.impl;

// 1. Framework-level
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.constant.ComplianceAssetConstant;
import com.korur.oba.apps.kazan.compliance.constant.service.ComplianceAssetServiceLogConstant;
import com.korur.oba.apps.kazan.compliance.dto.internal.ComplianceAssetLinksInternal;
import com.korur.oba.apps.kazan.compliance.dto.projection.ComplianceAssetPartCountProjection;
import com.korur.oba.apps.kazan.compliance.dto.projection.ComplianceControlLinkProjection;
import com.korur.oba.apps.kazan.compliance.dto.projection.ComplianceRiskAssetLinkProjection;
import com.korur.oba.apps.kazan.compliance.dto.request.ComplianceAssetQueryRequest;
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceAssetDetailResponse;
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceAssetListResponse;
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceAssetSummaryResponse;
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceAssetSupplierResponse;
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceRiskSummaryResponse;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceAsset;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceDiscoverySource;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceAssetLevel;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceAssetResourceType;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceAssetSource;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceAssetStatus;
import com.korur.oba.apps.kazan.compliance.helper.ComplianceAssetCriticalityCalculator;
import com.korur.oba.apps.kazan.compliance.helper.ComplianceAssetInventoryRule;
import com.korur.oba.apps.kazan.compliance.helper.ComplianceAssetMissingRule;
import com.korur.oba.apps.kazan.compliance.helper.ComplianceLinkGrouper;
import com.korur.oba.apps.kazan.compliance.helper.ComplianceRiskLevelCalculator;
import com.korur.oba.apps.kazan.compliance.helper.ComplianceUserLookup;
import com.korur.oba.apps.kazan.compliance.mapper.ComplianceAssetMapper;
import com.korur.oba.apps.kazan.compliance.repository.ComplianceAssetRepository;
import com.korur.oba.apps.kazan.compliance.repository.ComplianceControlRepository;
import com.korur.oba.apps.kazan.compliance.repository.ComplianceDiscoverySourceRepository;
import com.korur.oba.apps.kazan.compliance.repository.ComplianceRiskRepository;
import com.korur.oba.apps.kazan.compliance.service.ComplianceAssetQueryService;
import com.korur.oba.apps.kazan.compliance.specification.ComplianceAssetSpecification;
import com.korur.oba.apps.kazan.compliance.validator.ComplianceAssetValidator;
import com.korur.oba.apps.otak.relation.service.RelationQueryService;
import com.korur.oba.dojo.dto.SortResolver;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.organization.enums.OrganizationMemberPosition;
import com.korur.oba.shrine.organization.service.OrganizationMemberQueryService;

/**
 * Purpose:
 * Implements {@link ComplianceAssetQueryService}: the reads of an organization's asset
 * inventory.
 *
 * Bigger picture:
 * A list reads the risks and controls of all listed assets in one query each, so the
 * number of queries does not grow with the number of assets. Criticalities and risk
 * levels are computed on every read, never stored, so a changed rating shows at once. The
 * missing flag and the part counts are derived on every read too, the part counts of a
 * whole page in one grouped query. The supplier names of a page are read from Otak in one call, never one per
 * row.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-06
 * @updated 2026-12-19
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

    // Reads when each discovery source last read everything, against which a find counts as missing.
    private final ComplianceDiscoverySourceRepository sourceRepository;

    // Decides whether a find is missing at its provider.
    private final ComplianceAssetMissingRule missingRule;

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

    // Decides which assets belong to the inventory, the ones another domain may link.
    private final ComplianceAssetInventoryRule inventoryRule;

    // Reads the positions the owners of the assets hold in the organization.
    private final OrganizationMemberQueryService organizationMemberQueryService;

    // Reads the names of the Otak suppliers the assets name, and the suppliers an asset may name.
    private final RelationQueryService relationQueryService;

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
     * Lists every Otak supplier of the organization that an asset may name, by name with case ignored and then
     * by id.
     *
     * Bigger picture:
     * Reads Otak through {@link RelationQueryService#getSupplierNames}, the same SUPPLIER relations of the
     * organization that {@link ComplianceAssetValidator#ensureSupplierIsSupplier} accepts, so the picker never
     * offers a supplier the write refuses.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-19
     * @updated 2026-12-19
     * @param organizationId the organization of the request
     * @return the suppliers in name order; empty when Otak holds none
     */
    @Override
    public List<ComplianceAssetSupplierResponse> listSupplierCandidates(UUID organizationId) {
        // Record which organization asks for the suppliers its assets may name.
        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE,
                ComplianceAssetServiceLogConstant.SUPPLIER_CANDIDATES_LISTING, organizationId);
        // Read the organization's suppliers from Otak, in name order.
        Map<UUID, String> supplierNames = relationQueryService.getSupplierNames(organizationId);
        // Turn each supplier into the option the picker shows, keeping the name order.
        List<ComplianceAssetSupplierResponse> supplierCandidates = buildSupplierCandidates(supplierNames);
        // Record how many suppliers the picker offers, to explain an empty picker.
        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE,
                ComplianceAssetServiceLogConstant.SUPPLIER_CANDIDATES_LISTED, organizationId,
                supplierCandidates.size());
        return supplierCandidates;
    }

    /**
     * Purpose:
     * Builds one picker option per supplier, in the order given.
     *
     * Bigger picture:
     * The map keeps the name order Otak read, so the options keep it too.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-19
     * @updated 2026-12-19
     * @param supplierNames the name per supplier id, in name order
     * @return the options, in the same order
     */
    private List<ComplianceAssetSupplierResponse> buildSupplierCandidates(Map<UUID, String> supplierNames) {
        List<ComplianceAssetSupplierResponse> supplierCandidates = new ArrayList<>();
        // Each supplier becomes one option with its id and name.
        for (Map.Entry<UUID, String> supplier : supplierNames.entrySet()) {
            supplierCandidates.add(assetMapper.toSupplierResponse(supplier.getKey(), supplier.getValue()));
        }
        return supplierCandidates;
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
     * @updated 2026-12-16
     * @param organizationId the organization of the request
     * @param asset the asset
     * @return the detail response
     */
    @Override
    public ComplianceAssetDetailResponse toDetailResponse(UUID organizationId, ComplianceAsset asset) {
        // Record which asset's detail is put together, to trace an edit screen that shows old links.
        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, ComplianceAssetServiceLogConstant.ASSET_DETAIL_BUILDING,
                asset.getId(), organizationId);
        // Read the risks, controls, last editor and owner of this one asset with the same reads a list row uses.
        ComplianceAssetLinksInternal links = readLinks(organizationId, List.of(asset));
        // Pick this asset's risks and controls out of the groups, an empty list when it has none.
        List<ComplianceRiskSummaryResponse> risksOfTheAsset = linkGrouper.linksOf(links.risks(), asset.getId());
        List<ComplianceControlLinkProjection> controlsOfTheAsset = linkGrouper.linksOf(links.controls(),
                asset.getId());
        // Put the detail together with its editor, reviewer, owner, supplier and parent, the owner's positions, the
        // criticality of the moment, whether the provider still returns it, its part counts and the version the next
        // update sends back. A missing user or parent stays null, which the mapper turns into null names or no
        // parent; an asset without an owner shows no owner and no positions.
        ComplianceAssetDetailResponse assetDetail = assetMapper.toDetailResponse(asset,
                links.users().get(asset.getUpdatedById()), links.users().get(asset.getReviewedById()),
                assetMapper.toOwnerResponse(asset.getOwnerId(), links.users().get(asset.getOwnerId())),
                findPositionsOfTheOwner(asset, links), findTheSupplier(asset, links), summarizeTheParent(asset, links),
                deriveCriticalityOfTheMoment(asset), risksOfTheAsset, controlsOfTheAsset,
                isMissingAtItsProvider(asset, links), countParts(asset, links), countMissingParts(asset, links));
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
     * Purpose:
     * Builds the list rows of several assets of the organization, in their order, with their
     * risks, controls, editors, reviewers and parents.
     *
     * Bigger picture:
     * Lets a bulk write such as a discovery review answer with rows of the list's shape. The
     * rows come from {@link #buildInventoryRows}, the same build a list page uses, so the
     * answer costs the same queries as one list page.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-07
     * @param organizationId the organization of the request
     * @param assets the assets, in the order of the answer
     * @return one row per asset; empty for no assets
     */
    @Override
    public List<ComplianceAssetListResponse> toListResponses(UUID organizationId, List<ComplianceAsset> assets) {
        // Record how many rows a bulk write asks for.
        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, ComplianceAssetServiceLogConstant.ASSET_ROWS_BUILDING,
                organizationId, assets.size());
        // Put the rows together exactly as a list page does, so a bulk answer and the list show the same values.
        List<ComplianceAssetListResponse> assetRows = buildInventoryRows(organizationId, assets);
        // Record how many rows were built.
        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, ComplianceAssetServiceLogConstant.ASSET_ROWS_BUILT,
                organizationId, assetRows.size());
        return assetRows;
    }

    /**
     * Purpose:
     * Reads the summaries of these assets of the organization, with the criticality of the moment, keyed by asset
     * ID in asset number order.
     *
     * Bigger picture:
     * Serves the domains that link to assets, such as vulnerabilities, with one query for a whole page. Every
     * asset of the organization is summarized, a retired one or a find set back for review included, so a link
     * made earlier keeps showing what it points at.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @param organizationId the organization of the request
     * @param assetIds the asset IDs, possibly empty
     * @return the summary of each asset found, by asset ID
     */
    @Override
    public Map<UUID, ComplianceAssetSummaryResponse> getAssetSummariesByIds(UUID organizationId,
                                                                           Collection<UUID> assetIds) {
        // Record how many asset summaries another domain asks for and where.
        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, ComplianceAssetServiceLogConstant.ASSET_SUMMARIES_READING,
                organizationId, assetIds.size());
        // Read the organization's assets among the IDs; an ID of another organization reads as absent.
        List<ComplianceAsset> assetsOfTheOrganization = findAssetsOfTheOrganization(organizationId, assetIds);
        // Summarize each asset with its criticality of the moment, keyed by its ID.
        Map<UUID, ComplianceAssetSummaryResponse> assetSummaries = buildAssetSummaries(assetsOfTheOrganization);
        // Record how many of the requested assets exist, so a link that shows nothing can be traced.
        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, ComplianceAssetServiceLogConstant.ASSET_SUMMARIES_READ,
                organizationId, assetSummaries.size());
        return assetSummaries;
    }

    /**
     * Purpose:
     * Finds the assets among these IDs that another domain may link: assets of the organization that are in the
     * inventory and active, by number.
     *
     * Bigger picture:
     * {@link ComplianceAssetInventoryRule} decides the inventory, the same rule the risk and control links use, so
     * every link points at an asset an auditor finds in the inventory. A retired asset is left out, since a new
     * weakness cannot expose an asset that is no longer in use.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @param organizationId the organization of the request
     * @param assetIds the asset IDs, possibly empty
     * @return the linkable assets, by number
     */
    @Override
    public List<ComplianceAsset> getLinkableEntitiesByIds(UUID organizationId, Collection<UUID> assetIds) {
        // Record how many assets another domain wants to link and where.
        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, ComplianceAssetServiceLogConstant.LINKABLE_ASSETS_FINDING,
                organizationId, assetIds.size());
        // Read the organization's assets among the IDs; an ID of another organization reads as absent.
        List<ComplianceAsset> assetsOfTheOrganization = findAssetsOfTheOrganization(organizationId, assetIds);
        // Keep only the active assets of the inventory.
        List<ComplianceAsset> linkableAssets = selectActiveInventoryAssets(assetsOfTheOrganization);
        // Record how many of them may be linked, so a refused link can be traced to the others.
        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, ComplianceAssetServiceLogConstant.LINKABLE_ASSETS_FOUND,
                organizationId, linkableAssets.size());
        return linkableAssets;
    }

    /**
     * Purpose:
     * Reads the organization's assets among these IDs, by number.
     *
     * Bigger picture:
     * An empty list answers without a query, since an IN clause needs at least one value.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @param organizationId the organization of the request
     * @param assetIds the asset IDs
     * @return the assets found, by number
     */
    private List<ComplianceAsset> findAssetsOfTheOrganization(UUID organizationId, Collection<UUID> assetIds) {
        // Without IDs there is nothing to look up, so no query runs.
        if (assetIds.isEmpty()) {
            return new ArrayList<>();
        }
        return assetRepository.findByOrganizationIdAndIdInOrderByNumberAsc(organizationId, assetIds);
    }

    /**
     * Purpose:
     * Summarizes each asset with its criticality of the moment, keyed by asset ID in the order given.
     *
     * Bigger picture:
     * The caller groups the summaries by its own links, so the map keeps the asset number order of the query.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @param assets the assets, by number
     * @return the summaries by asset ID
     */
    private Map<UUID, ComplianceAssetSummaryResponse> buildAssetSummaries(List<ComplianceAsset> assets) {
        Map<UUID, ComplianceAssetSummaryResponse> assetSummaries = new LinkedHashMap<>();
        // Each asset is shown with its key, name and the criticality its three levels give today.
        for (ComplianceAsset asset : assets) {
            assetSummaries.put(asset.getId(), assetMapper.toAssetSummary(asset, deriveCriticalityOfTheMoment(asset)));
        }
        return assetSummaries;
    }

    /**
     * Purpose:
     * Picks the assets that are in the inventory and active, keeping their order.
     *
     * Bigger picture:
     * Only such an asset carries a key, an owner and C/I/A and is still in use, so only it may be newly linked.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @param assets the assets, by number
     * @return the active inventory assets among them
     */
    private List<ComplianceAsset> selectActiveInventoryAssets(List<ComplianceAsset> assets) {
        List<ComplianceAsset> activeInventoryAssets = new ArrayList<>();
        // An asset outside the inventory or retired cannot be newly linked, so it is left out.
        for (ComplianceAsset asset : assets) {
            if (inventoryRule.isInTheInventory(asset) && asset.getStatus() == ComplianceAssetStatus.ACTIVE) {
                activeInventoryAssets.add(asset);
            }
        }
        return activeInventoryAssets;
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
     * Each asset gets its derived criticality, its last editor, its reviewer, its parent,
     * its risks and controls (an empty list when it has none), whether it is missing and
     * its part counts, in the order of the input.
     *
     * @docType GUIDE
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-16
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

        // 2. Read the links, users and parents
        ComplianceAssetLinksInternal links = readLinks(organizationId, assets);

        // 3. Build one response per asset
        // Goal: one response per asset in the order of the input, each with its editor, reviewer, owner and the
        // owner's positions, supplier, parent, criticality, links, missing flag and part counts. A missing user or
        // parent stays null, which the mapper turns into null names or no parent; an asset without an owner shows no
        // owner and no positions, and one without a supplier shows no supplier.
        for (ComplianceAsset asset : assets) {
            responses.add(assetMapper.toListResponse(asset, links.users().get(asset.getUpdatedById()),
                    links.users().get(asset.getReviewedById()),
                    assetMapper.toOwnerResponse(asset.getOwnerId(), links.users().get(asset.getOwnerId())),
                    findPositionsOfTheOwner(asset, links), findTheSupplier(asset, links),
                    summarizeTheParent(asset, links),
                    deriveCriticalityOfTheMoment(asset), linkGrouper.linksOf(links.risks(), asset.getId()),
                    linkGrouper.linksOf(links.controls(), asset.getId()), isMissingAtItsProvider(asset, links),
                    countParts(asset, links), countMissingParts(asset, links)));
        }
        return responses;
    }

    /**
     * Reads the risk and control links, the last editors, the reviewers, the owners and their
     * positions, the parents, the part counts and the supplier names of these assets, grouped by
     * asset, and the last complete sync of each source.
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
     * Step 4 - Load the last editors, reviewers and owners:
     * The assets keep their last editor, their reviewer and their owner as plain user IDs, so
     * the users of all assets are loaded in one call through {@link ComplianceUserLookup#usersByIds},
     * and the positions the owners hold in the organization in one more call through
     * {@link OrganizationMemberQueryService#findPositionsByUserIds}, never one query per row. A
     * discovered asset not yet in scope has no owner and is left out of the positions call.
     *
     * Step 5 - Load the parents:
     * A LINKED find keeps the keyed asset it is part of as a plain ID, so the parents of
     * all assets are loaded in one query, scoped to the organization, for their key and name.
     *
     * Step 6 - Count the parts:
     * The parts of all assets and the missing ones among them are counted in one grouped
     * query, so a page costs the same queries however many parts its assets have.
     *
     * Step 7 - Read the last complete sync of each source:
     * A find is missing against the last successful sync of its source, so the sync state of
     * the organization's sources is read once, keyed by source.
     *
     * Step 8 - Read the supplier names:
     * An asset keeps its Otak supplier as a plain relation ID, so the names of all suppliers the
     * assets name are read in one call through {@link RelationQueryService#getNames}, scoped to
     * the organization. Otak answers without a query when no asset names a supplier.
     *
     * @docType GUIDE
     * @author Merthan Tukus
     * @since 2026-12-07
     * @updated 2026-12-16
     * @param organizationId the organization of the request
     * @param assets the assets, never empty
     * @return the links, users, parents and part counts of the assets and the sync times of the sources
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

        // 4. Load the last editors, reviewers and owners
        List<UUID> userIds = new ArrayList<>();
        List<UUID> ownerIds = new ArrayList<>();
        // Goal: show who saved, who reviewed and who owns each asset without one user query per row. We collect
        // every editor, reviewer and owner ID first; the user lookup skips the null IDs of assets without one.
        for (ComplianceAsset asset : assets) {
            userIds.add(asset.getUpdatedById());
            userIds.add(asset.getReviewedById());
            userIds.add(asset.getOwnerId());
            // A discovered asset not yet in scope has no owner, so it has no positions to read.
            if (asset.getOwnerId() != null) {
                ownerIds.add(asset.getOwnerId());
            }
        }
        Map<UUID, List<OrganizationMemberPosition>> ownerPositions =
                organizationMemberQueryService.findPositionsByUserIds(organizationId, ownerIds);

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

        // 6. Count the parts
        Map<UUID, ComplianceAssetPartCountProjection> partCounts = new HashMap<>();
        // Goal: each row shows how many finds are part of it. We key every count by the asset it belongs to.
        for (ComplianceAssetPartCountProjection partCount : assetRepository.countPartsByAssetIds(organizationId,
                assetIds)) {
            partCounts.put(partCount.getAssetId(), partCount);
        }

        // 7. Read the last complete sync of each source
        Map<ComplianceAssetSource, Instant> lastSucceededAtBySource = new HashMap<>();
        // Goal: each find is compared with the last complete read of its own source. A source that never succeeded
        // is left out, so none of its finds counts as missing.
        for (ComplianceDiscoverySource sourceState : sourceRepository.findByOrganizationId(organizationId)) {
            // Only a source that once read everything can tell which finds are gone.
            if (sourceState.getLastSucceededAt() != null) {
                lastSucceededAtBySource.put(sourceState.getSource(), sourceState.getLastSucceededAt());
            }
        }

        // 8. Read the supplier names
        Set<UUID> supplierIds = new LinkedHashSet<>();
        // Goal: each asset shows the name of its Otak supplier without one Otak query per row. We collect each
        // supplier ID once; an asset that names no supplier is skipped.
        for (ComplianceAsset asset : assets) {
            // Only an asset that names a supplier has a name to read.
            if (asset.getSupplierId() != null) {
                supplierIds.add(asset.getSupplierId());
            }
        }
        Map<UUID, String> supplierNames = relationQueryService.getNames(organizationId, supplierIds);
        return new ComplianceAssetLinksInternal(risks, controls, userLookup.usersByIds(userIds), ownerPositions,
                parents, partCounts, lastSucceededAtBySource, supplierNames);
    }

    /**
     * Purpose:
     * Builds the summary of the keyed asset a LINKED find is part of, with that asset's criticality.
     *
     * Bigger picture:
     * A part shows which asset it belongs to without a second read; the parent was loaded with the page.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @param asset the asset
     * @param links the links read for the page
     * @return the parent's summary, or null when the asset is not part of another
     */
    private ComplianceAssetSummaryResponse summarizeTheParent(ComplianceAsset asset,
                                                              ComplianceAssetLinksInternal links) {
        ComplianceAsset parent = links.parents().get(asset.getPartOfId());
        // Only a LINKED find has a parent; for any other asset there is nothing to show.
        if (parent == null) {
            return null;
        }
        return assetMapper.toAssetSummary(parent, deriveCriticalityOfTheMoment(parent));
    }

    /**
     * Purpose:
     * Returns the positions the asset's owner holds in the organization, in the order of the position list.
     *
     * Bigger picture:
     * The grouped positions have no entry for an owner without a position, and an asset without an owner has none
     * either; both show an empty list, never null, so a client reads one shape.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-16
     * @updated 2026-12-16
     * @param asset the asset
     * @param links the links read for the page
     * @return the owner's positions; empty when there are none
     */
    private List<OrganizationMemberPosition> findPositionsOfTheOwner(ComplianceAsset asset,
                                                                     ComplianceAssetLinksInternal links) {
        // A discovered asset not yet in scope has no owner, so there is nobody whose positions to show.
        if (asset.getOwnerId() == null) {
            return List.of();
        }
        List<OrganizationMemberPosition> positions = links.ownerPositions().get(asset.getOwnerId());
        // An owner without a position has no grouped entry.
        if (positions == null) {
            return List.of();
        }
        return positions;
    }

    /**
     * Purpose:
     * Builds the Otak supplier the asset names, with the name read for the page.
     *
     * Bigger picture:
     * The supplier names are keyed by relation ID; an asset that names no supplier, or whose supplier Otak no
     * longer holds, shows no supplier.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-19
     * @updated 2026-12-19
     * @param asset the asset
     * @param links the links read for the page
     * @return the supplier, or null when the asset names none
     */
    private ComplianceAssetSupplierResponse findTheSupplier(ComplianceAsset asset,
                                                            ComplianceAssetLinksInternal links) {
        // An asset without a supplier has no name to look up.
        if (asset.getSupplierId() == null) {
            return null;
        }
        return assetMapper.toSupplierResponse(asset.getSupplierId(), links.supplierNames().get(asset.getSupplierId()));
    }

    /**
     * Purpose:
     * Answers whether the last complete sync of the asset's source no longer returned it.
     *
     * Bigger picture:
     * The rule lives in {@link ComplianceAssetMissingRule}, the same rule the missing filter applies in the
     * database, so a row flagged missing is the row the filter keeps.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @param asset the asset
     * @param links the links read for the page
     * @return true when the provider no longer returns the find
     */
    private boolean isMissingAtItsProvider(ComplianceAsset asset, ComplianceAssetLinksInternal links) {
        return missingRule.isMissing(asset, links.lastSucceededAtBySource().get(asset.getSource()));
    }

    /**
     * Purpose:
     * Returns how many finds are part of the asset.
     *
     * Bigger picture:
     * The grouped count has no entry for an asset without parts, which counts as zero.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @param asset the asset
     * @param links the links read for the page
     * @return the number of parts
     */
    private int countParts(ComplianceAsset asset, ComplianceAssetLinksInternal links) {
        ComplianceAssetPartCountProjection partCount = links.partCounts().get(asset.getId());
        // An asset without parts has no counted row.
        if (partCount == null) {
            return 0;
        }
        return Math.toIntExact(partCount.getPartCount());
    }

    /**
     * Purpose:
     * Returns how many of the asset's parts are missing.
     *
     * Bigger picture:
     * The grouped count has no entry for an asset without parts, which counts as zero.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @param asset the asset
     * @param links the links read for the page
     * @return the number of missing parts
     */
    private int countMissingParts(ComplianceAsset asset, ComplianceAssetLinksInternal links) {
        ComplianceAssetPartCountProjection partCount = links.partCounts().get(asset.getId());
        // An asset without parts has no counted row.
        if (partCount == null) {
            return 0;
        }
        return Math.toIntExact(partCount.getMissingPartCount());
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

    /**
     * Purpose:
     * Reads several assets of the organization by ID.
     *
     * Bigger picture:
     * One query for all IDs; an ID of another organization or of no asset is absent from the map.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @param organizationId the organization of the request
     * @param assetIds       the asset IDs
     * @return the assets by ID; empty for no IDs
     */
    @Override
    public Map<UUID, ComplianceAsset> getEntitiesByIds(UUID organizationId, Collection<UUID> assetIds) {
        // Record which organization asks for how many assets.
        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, ComplianceAssetServiceLogConstant.ASSETS_FOR_LINKS_READING,
                organizationId, assetIds.size());
        // The organization's assets among the IDs.
        List<ComplianceAsset> assets = findAssetsOfTheOrganization(organizationId, assetIds);
        // Index them by ID.
        Map<UUID, ComplianceAsset> assetsById = indexById(assets);
        // Record how many of the IDs named an asset of the organization.
        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, ComplianceAssetServiceLogConstant.ASSETS_FOR_LINKS_READ,
                organizationId, assetsById.size());
        return assetsById;
    }

    /**
     * Purpose:
     * Reads the assets of the organization that a provider knows by these ids, among the given types.
     *
     * Bigger picture:
     * One query for all ids, served by the unique key on organization, type and external id, so each id names at
     * most one asset per type. Every status and review state is returned.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @param organizationId the organization
     * @param externalIds    the provider ids, lower case for Azure
     * @param resourceTypes  the types to keep
     * @return the assets by external id; empty for no ids or no types
     */
    @Override
    public Map<String, ComplianceAsset> getEntitiesByExternalIds(UUID organizationId, Collection<String> externalIds,
                                                                 Collection<ComplianceAssetResourceType> resourceTypes) {
        // Record which organization asks for how many provider ids.
        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, ComplianceAssetServiceLogConstant.ASSETS_FOR_LINKS_READING,
                organizationId, externalIds.size());
        // The organization's assets of those types with those provider ids.
        List<ComplianceAsset> assets = findAssetsByExternalIds(organizationId, externalIds, resourceTypes);
        // Index them by provider id.
        Map<String, ComplianceAsset> assetsByExternalId = indexByExternalId(assets);
        // Record how many of the ids named an asset of the organization.
        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, ComplianceAssetServiceLogConstant.ASSETS_FOR_LINKS_READ,
                organizationId, assetsByExternalId.size());
        return assetsByExternalId;
    }

    /**
     * Purpose:
     * Lists the IDs of the organization's assets whose provider resource name contains the search, case ignored.
     *
     * Bigger picture:
     * The wildcards of LIKE in the search are escaped, so a search for "100%" matches only that text.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @param organizationId the organization of the request
     * @param search         the search text, not blank
     * @return the matching asset IDs, possibly none
     */
    @Override
    public List<UUID> getIdsByResourceNameSearch(UUID organizationId, String search) {
        // Record which organization searches its assets by resource name.
        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE,
                ComplianceAssetServiceLogConstant.ASSETS_BY_RESOURCE_NAME_SEARCHING, organizationId);
        // The search as a LIKE pattern that matches anywhere, with its own wildcards escaped.
        String pattern = buildContainsPattern(search);
        // The organization's assets whose resource name matches.
        List<UUID> assetIds = assetRepository.findIdsByOrganizationIdAndResourceNameLike(organizationId, pattern);
        // Record how many assets matched.
        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, ComplianceAssetServiceLogConstant.ASSETS_FOR_LINKS_READ,
                organizationId, assetIds.size());
        return assetIds;
    }

    /**
     * Purpose:
     * Reads the organization's assets of these types with these provider ids.
     *
     * Bigger picture:
     * No ids or no types means no query, since an empty IN list reads nothing anyway.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @param organizationId the organization
     * @param externalIds    the provider ids
     * @param resourceTypes  the types to keep
     * @return the assets
     */
    private List<ComplianceAsset> findAssetsByExternalIds(UUID organizationId, Collection<String> externalIds,
                                                          Collection<ComplianceAssetResourceType> resourceTypes) {
        // Nothing asked, nothing to read.
        if (externalIds.isEmpty() || resourceTypes.isEmpty()) {
            return new ArrayList<>();
        }
        return assetRepository.findByOrganizationIdAndExternalIdInAndResourceTypeIn(organizationId, externalIds,
                resourceTypes);
    }

    /**
     * Purpose:
     * Indexes assets by their ID.
     *
     * Bigger picture:
     * Lets the caller meet each of its links with its asset without a search.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @param assets the assets
     * @return the assets by ID
     */
    private static Map<UUID, ComplianceAsset> indexById(List<ComplianceAsset> assets) {
        Map<UUID, ComplianceAsset> assetsById = new HashMap<>();
        // Note every asset under its ID.
        for (ComplianceAsset asset : assets) {
            assetsById.put(asset.getId(), asset);
        }
        return assetsById;
    }

    /**
     * Purpose:
     * Indexes assets by their provider id.
     *
     * Bigger picture:
     * Lets the caller meet each provider id it holds with its asset without a search.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @param assets the assets
     * @return the assets by external id
     */
    private static Map<String, ComplianceAsset> indexByExternalId(List<ComplianceAsset> assets) {
        Map<String, ComplianceAsset> assetsByExternalId = new HashMap<>();
        // Note every asset under its provider id.
        for (ComplianceAsset asset : assets) {
            assetsByExternalId.put(asset.getExternalId(), asset);
        }
        return assetsByExternalId;
    }

    /**
     * Purpose:
     * Builds a lower case LIKE pattern that matches the search anywhere.
     *
     * Bigger picture:
     * A percent or underscore typed by the user matches itself, not any text.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @param search the search text
     * @return the pattern
     */
    private static String buildContainsPattern(String search) {
        String escaped = search.strip().toLowerCase(Locale.ROOT)
                .replaceAll(ComplianceAssetConstant.LIKE_SPECIAL_CHARACTERS_PATTERN,
                        ComplianceAssetConstant.LIKE_ESCAPED_REPLACEMENT);
        return ComplianceAssetConstant.LIKE_WILDCARD + escaped + ComplianceAssetConstant.LIKE_WILDCARD;
    }
}
