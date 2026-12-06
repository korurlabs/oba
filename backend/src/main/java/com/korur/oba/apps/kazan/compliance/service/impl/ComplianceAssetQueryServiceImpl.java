package com.korur.oba.apps.kazan.compliance.service.impl;

// 1. Framework-level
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
import com.korur.oba.apps.kazan.compliance.dto.projection.ComplianceControlLinkProjection;
import com.korur.oba.apps.kazan.compliance.dto.projection.ComplianceRiskAssetLinkProjection;
import com.korur.oba.apps.kazan.compliance.dto.request.ComplianceAssetQueryRequest;
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceAssetResponse;
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceRiskSummaryResponse;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceAsset;
import com.korur.oba.apps.kazan.compliance.helper.ComplianceAssetCriticalityCalculator;
import com.korur.oba.apps.kazan.compliance.helper.ComplianceLinkGrouper;
import com.korur.oba.apps.kazan.compliance.helper.ComplianceRiskLevelCalculator;
import com.korur.oba.apps.kazan.compliance.mapper.ComplianceAssetMapper;
import com.korur.oba.apps.kazan.compliance.repository.ComplianceAssetRepository;
import com.korur.oba.apps.kazan.compliance.repository.ComplianceControlRepository;
import com.korur.oba.apps.kazan.compliance.repository.ComplianceRiskRepository;
import com.korur.oba.apps.kazan.compliance.service.ComplianceAssetQueryService;
import com.korur.oba.apps.kazan.compliance.specification.ComplianceAssetSpecification;
import com.korur.oba.dojo.dto.SortResolver;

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

    // Turns the sortBy and direction of the request into a Spring sort.
    private final SortResolver sortResolver;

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
    public List<ComplianceAssetResponse> listAssets(UUID organizationId, ComplianceAssetQueryRequest query) {
        List<ComplianceAsset> assets = assetRepository.findAll(
                ComplianceAssetSpecification.filterBy(organizationId, query), sortResolver.toSort(query));
        return toResponses(organizationId, assets);
    }

    /**
     * Purpose:
     * Builds the response of one asset of the organization, with its criticality,
     * risks and controls.
     *
     * Bigger picture:
     * Lets a write answer with the same shape as one row of the list, so the client
     * can replace the row without reading the list again.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param organizationId the organization of the request
     * @param asset the asset
     * @return the response
     */
    @Override
    public ComplianceAssetResponse toResponse(UUID organizationId, ComplianceAsset asset) {
        return toResponses(organizationId, List.of(asset)).get(0);
    }

    /**
     * Builds the responses of these assets, in their order, with their risks and controls.
     *
     * Step 1 - Collect the asset IDs:
     * An empty list answers at once, so no link query runs for nothing. Otherwise the
     * IDs of all assets are collected for the two link queries.
     *
     * Step 2 - Read and group the risk links:
     * The risk links of all assets are read in one query and grouped by asset, each
     * turned into a risk summary with the level of its score.
     *
     * Step 3 - Read and group the control links:
     * The control links of all assets are read in one query and grouped by asset.
     *
     * Step 4 - Build one response per asset:
     * Each asset gets its derived criticality and its risks and controls, an empty list
     * when it has none, in the order of the input.
     *
     * @docType GUIDE
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param organizationId the organization of the request
     * @param assets the assets, in the order of the answer
     * @return one response per asset
     */
    @Override
    public List<ComplianceAssetResponse> toResponses(UUID organizationId, List<ComplianceAsset> assets) {
        // 1. Collect the asset IDs
        List<ComplianceAssetResponse> responses = new ArrayList<>();
        if (assets.isEmpty()) {
            return responses;
        }
        List<UUID> assetIds = new ArrayList<>();
        for (ComplianceAsset asset : assets) {
            assetIds.add(asset.getId());
        }

        // 2. Read and group the risk links
        Map<UUID, List<ComplianceRiskSummaryResponse>> risks = new HashMap<>();
        for (ComplianceRiskAssetLinkProjection link : riskRepository.findAssetLinksByAssetIds(organizationId,
                assetIds)) {
            linkGrouper.addTo(risks, link.getAssetId(),
                    assetMapper.toRiskSummary(link, levelCalculator.levelOf(link.getRiskScore())));
        }

        // 3. Read and group the control links
        Map<UUID, List<ComplianceControlLinkProjection>> controls = new HashMap<>();
        for (ComplianceControlLinkProjection link : controlRepository.findAssetLinksByAssetIds(organizationId,
                assetIds)) {
            linkGrouper.addTo(controls, link.getOwnerId(), link);
        }

        // 4. Build one response per asset
        for (ComplianceAsset asset : assets) {
            responses.add(assetMapper.toResponse(asset, criticalityCalculator.criticalityOf(
                            asset.getConfidentiality(), asset.getIntegrity(), asset.getAvailability()),
                    linkGrouper.linksOf(risks, asset.getId()), linkGrouper.linksOf(controls, asset.getId())));
        }
        return responses;
    }
}
