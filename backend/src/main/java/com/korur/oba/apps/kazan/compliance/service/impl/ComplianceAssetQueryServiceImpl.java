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
import com.korur.oba.apps.kazan.compliance.helper.ComplianceRiskLevelCalculator;
import com.korur.oba.apps.kazan.compliance.mapper.ComplianceAssetMapper;
import com.korur.oba.apps.kazan.compliance.repository.ComplianceAssetRepository;
import com.korur.oba.apps.kazan.compliance.repository.ComplianceControlRepository;
import com.korur.oba.apps.kazan.compliance.repository.ComplianceRiskRepository;
import com.korur.oba.apps.kazan.compliance.service.ComplianceAssetQueryService;
import com.korur.oba.apps.kazan.compliance.specification.ComplianceAssetSpecification;
import com.korur.oba.dojo.dto.SortResolver;

/**
 * Implements the reads of an organization's asset inventory. A list reads the risks
 * and controls of all listed assets in one query each, so the number of queries does
 * not grow with the number of assets. Criticalities and risk levels are computed on
 * every read.
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class ComplianceAssetQueryServiceImpl implements ComplianceAssetQueryService {

    private final ComplianceAssetRepository assetRepository;
    private final ComplianceRiskRepository riskRepository;
    private final ComplianceControlRepository controlRepository;
    private final ComplianceAssetMapper assetMapper;
    private final ComplianceAssetCriticalityCalculator criticalityCalculator;
    private final ComplianceRiskLevelCalculator levelCalculator;
    private final SortResolver sortResolver;

    @Override
    public List<ComplianceAssetResponse> listAssets(UUID organizationId, ComplianceAssetQueryRequest query) {
        List<ComplianceAsset> assets = assetRepository.findAll(
                ComplianceAssetSpecification.filterBy(organizationId, query), sortResolver.toSort(query));
        return toResponses(organizationId, assets);
    }

    @Override
    public ComplianceAssetResponse toResponse(UUID organizationId, ComplianceAsset asset) {
        return toResponses(organizationId, List.of(asset)).get(0);
    }

    /**
     * Builds the responses of these assets, in their order, with their risks and
     * controls read in one query each.
     */
    private List<ComplianceAssetResponse> toResponses(UUID organizationId, List<ComplianceAsset> assets) {
        List<ComplianceAssetResponse> responses = new ArrayList<>();
        if (assets.isEmpty()) {
            return responses;
        }
        List<UUID> assetIds = new ArrayList<>();
        for (ComplianceAsset asset : assets) {
            assetIds.add(asset.getId());
        }

        Map<UUID, List<ComplianceRiskSummaryResponse>> risks = new HashMap<>();
        for (ComplianceRiskAssetLinkProjection link : riskRepository.findAssetLinksByAssetIds(organizationId,
                assetIds)) {
            addTo(risks, link.getAssetId(),
                    assetMapper.toRiskSummary(link, levelCalculator.levelOf(link.getRiskScore())));
        }

        Map<UUID, List<ComplianceControlLinkProjection>> controls = new HashMap<>();
        for (ComplianceControlLinkProjection link : controlRepository.findAssetLinksByAssetIds(organizationId,
                assetIds)) {
            addTo(controls, link.getOwnerId(), link);
        }

        for (ComplianceAsset asset : assets) {
            responses.add(assetMapper.toResponse(asset, criticalityCalculator.criticalityOf(
                            asset.getConfidentiality(), asset.getIntegrity(), asset.getAvailability()),
                    linksOf(risks, asset.getId()), linksOf(controls, asset.getId())));
        }
        return responses;
    }

    /**
     * Adds the value to the list of its key, starting the list on the first value.
     */
    private static <T> void addTo(Map<UUID, List<T>> groups, UUID key, T value) {
        List<T> group = groups.get(key);
        if (group == null) {
            group = new ArrayList<>();
            groups.put(key, group);
        }
        group.add(value);
    }

    /**
     * Returns the list of the key, or an empty list when the key has no values.
     */
    private static <T> List<T> linksOf(Map<UUID, List<T>> groups, UUID key) {
        List<T> group = groups.get(key);
        if (group == null) {
            return new ArrayList<>();
        }
        return group;
    }
}
