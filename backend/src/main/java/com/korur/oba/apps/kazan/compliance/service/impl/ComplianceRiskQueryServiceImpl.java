package com.korur.oba.apps.kazan.compliance.service.impl;

// 1. Framework-level
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.dto.projection.ComplianceRequirementControlLinkProjection;
import com.korur.oba.apps.kazan.compliance.dto.projection.ComplianceRiskAssetLinkProjection;
import com.korur.oba.apps.kazan.compliance.dto.projection.ComplianceRiskRequirementLinkProjection;
import com.korur.oba.apps.kazan.compliance.dto.projection.ComplianceRiskVulnerabilityLinkProjection;
import com.korur.oba.apps.kazan.compliance.dto.request.ComplianceRiskQueryRequest;
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceAssetSummaryResponse;
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceRiskResponse;
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceRiskSummaryResponse;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceRisk;
import com.korur.oba.apps.kazan.compliance.helper.ComplianceAssetCriticalityCalculator;
import com.korur.oba.apps.kazan.compliance.helper.ComplianceRiskLevelCalculator;
import com.korur.oba.apps.kazan.compliance.mapper.ComplianceAssetMapper;
import com.korur.oba.apps.kazan.compliance.mapper.ComplianceRiskMapper;
import com.korur.oba.apps.kazan.compliance.repository.ComplianceControlRepository;
import com.korur.oba.apps.kazan.compliance.repository.ComplianceRiskRepository;
import com.korur.oba.apps.kazan.compliance.service.ComplianceRiskQueryService;
import com.korur.oba.apps.kazan.compliance.specification.ComplianceRiskSpecification;
import com.korur.oba.dojo.dto.SortResolver;

/**
 * Implements the reads of an organization's risk register. A list reads its links
 * in one query per link type for all listed risks, so the number of queries does not
 * grow with the number of risks. Levels, criticalities and the controls derived from
 * the requirements are computed on every read.
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class ComplianceRiskQueryServiceImpl implements ComplianceRiskQueryService {

    private final ComplianceRiskRepository riskRepository;
    private final ComplianceControlRepository controlRepository;
    private final ComplianceRiskMapper riskMapper;
    private final ComplianceAssetMapper assetMapper;
    private final ComplianceRiskLevelCalculator levelCalculator;
    private final ComplianceAssetCriticalityCalculator criticalityCalculator;
    private final SortResolver sortResolver;

    @Override
    public List<ComplianceRiskResponse> listRisks(UUID organizationId, ComplianceRiskQueryRequest query) {
        List<ComplianceRisk> risks = riskRepository.findAll(ComplianceRiskSpecification.filterBy(organizationId, query),
                sortResolver.toSort(query));
        return toResponses(organizationId, risks);
    }

    @Override
    public ComplianceRiskResponse toResponse(UUID organizationId, ComplianceRisk risk) {
        return toResponses(organizationId, List.of(risk)).get(0);
    }

    @Override
    public List<UUID> getVulnerabilityIds(UUID organizationId, UUID riskId) {
        List<UUID> ids = new ArrayList<>();
        for (ComplianceRiskVulnerabilityLinkProjection link : riskRepository.findVulnerabilityLinksByRiskIds(
                organizationId, List.of(riskId))) {
            ids.add(link.getVulnerabilityId());
        }
        return ids;
    }

    @Override
    public Map<UUID, List<ComplianceRiskSummaryResponse>> getRisksByVulnerabilityIds(UUID organizationId,
                                                                                    Collection<UUID> vulnerabilityIds) {
        Map<UUID, List<ComplianceRiskSummaryResponse>> risks = new HashMap<>();
        if (vulnerabilityIds.isEmpty()) {
            return risks;
        }
        for (ComplianceRiskVulnerabilityLinkProjection link : riskRepository.findVulnerabilityLinksByVulnerabilityIds(
                organizationId, vulnerabilityIds)) {
            addTo(risks, link.getVulnerabilityId(),
                    riskMapper.toSummaryResponse(link, levelCalculator.levelOf(link.getRiskScore())));
        }
        return risks;
    }

    /**
     * Builds the responses of these risks, in their order, with all their links read
     * in one query per link type.
     */
    private List<ComplianceRiskResponse> toResponses(UUID organizationId, List<ComplianceRisk> risks) {
        List<ComplianceRiskResponse> responses = new ArrayList<>();
        if (risks.isEmpty()) {
            return responses;
        }
        List<UUID> riskIds = new ArrayList<>();
        for (ComplianceRisk risk : risks) {
            riskIds.add(risk.getId());
        }

        Map<UUID, List<ComplianceAssetSummaryResponse>> assets = new HashMap<>();
        for (ComplianceRiskAssetLinkProjection link : riskRepository.findAssetLinksByRiskIds(organizationId,
                riskIds)) {
            addTo(assets, link.getRiskId(), assetMapper.toAssetSummary(link,
                    criticalityCalculator.criticalityOf(link.getConfidentiality(), link.getIntegrity(),
                            link.getAvailability())));
        }

        Map<UUID, List<ComplianceRiskRequirementLinkProjection>> requirements = new HashMap<>();
        Set<UUID> requirementIds = new LinkedHashSet<>();
        for (ComplianceRiskRequirementLinkProjection link : riskRepository.findRequirementLinksByRiskIds(
                organizationId, riskIds)) {
            addTo(requirements, link.getRiskId(), link);
            requirementIds.add(link.getRequirementId());
        }
        List<ComplianceRequirementControlLinkProjection> controlLinks = new ArrayList<>();
        if (!requirementIds.isEmpty()) {
            controlLinks = controlRepository.findRequirementLinks(organizationId, requirementIds);
        }

        Map<UUID, List<ComplianceRiskVulnerabilityLinkProjection>> vulnerabilities = new HashMap<>();
        for (ComplianceRiskVulnerabilityLinkProjection link : riskRepository.findVulnerabilityLinksByRiskIds(
                organizationId, riskIds)) {
            addTo(vulnerabilities, link.getRiskId(), link);
        }

        for (ComplianceRisk risk : risks) {
            responses.add(riskMapper.toResponse(risk, levelCalculator.levelOf(risk.getScore()),
                    linksOf(assets, risk.getId()), linksOf(requirements, risk.getId()), controlLinks,
                    linksOf(vulnerabilities, risk.getId())));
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
