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
import com.korur.oba.apps.kazan.compliance.helper.ComplianceLinkGrouper;
import com.korur.oba.apps.kazan.compliance.helper.ComplianceRiskLevelCalculator;
import com.korur.oba.apps.kazan.compliance.helper.ComplianceUserLookup;
import com.korur.oba.apps.kazan.compliance.mapper.ComplianceAssetMapper;
import com.korur.oba.apps.kazan.compliance.mapper.ComplianceRiskMapper;
import com.korur.oba.apps.kazan.compliance.repository.ComplianceControlRepository;
import com.korur.oba.apps.kazan.compliance.repository.ComplianceRiskRepository;
import com.korur.oba.apps.kazan.compliance.service.ComplianceRiskQueryService;
import com.korur.oba.apps.kazan.compliance.specification.ComplianceRiskSpecification;
import com.korur.oba.dojo.dto.SortResolver;
import com.korur.oba.shrine.identity.entity.User;

/**
 * Purpose:
 * Implements {@link ComplianceRiskQueryService}: the reads of an organization's risk
 * register.
 *
 * Bigger picture:
 * A list reads its links in one query per link type for all listed risks, so the
 * number of queries does not grow with the number of risks. Levels, criticalities and
 * the controls derived from the requirements are computed on every read. The
 * vulnerability services read risks through this service, so it must not depend on
 * any vulnerability service: that would close a bean cycle.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-06
 * @updated 2026-12-06
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class ComplianceRiskQueryServiceImpl implements ComplianceRiskQueryService {

    // Reads the organization's risks and their asset, requirement and vulnerability links.
    private final ComplianceRiskRepository riskRepository;

    // Reads the controls that meet the linked requirements, from which a risk's controls are derived.
    private final ComplianceControlRepository controlRepository;

    // Builds the risk responses and the risk summaries of the vulnerability side.
    private final ComplianceRiskMapper riskMapper;

    // Builds the asset summaries inside a risk response.
    private final ComplianceAssetMapper assetMapper;

    // Derives the level of a risk from its score.
    private final ComplianceRiskLevelCalculator levelCalculator;

    // Derives each linked asset's criticality from its confidentiality, integrity and availability.
    private final ComplianceAssetCriticalityCalculator criticalityCalculator;

    // Groups the link rows by risk or vulnerability, keeping the order of the query.
    private final ComplianceLinkGrouper linkGrouper;

    // Loads the last editors of all listed risks in one call.
    private final ComplianceUserLookup userLookup;

    // Turns the sortBy and direction of the request into a Spring sort.
    private final SortResolver sortResolver;

    /**
     * Purpose:
     * Lists the organization's risks that match the filters, in the requested order,
     * with their level, assets, requirements, derived controls and vulnerabilities.
     *
     * Bigger picture:
     * Feeds the risk register. Not paged, since a register holds tens of risks; the
     * links are read in one query per link type for the whole list.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param organizationId the organization of the request
     * @param query the optional search and link filters and the sort
     * @return the matching risks
     */
    @Override
    public List<ComplianceRiskResponse> listRisks(UUID organizationId, ComplianceRiskQueryRequest query) {
        List<ComplianceRisk> risks = riskRepository.findAll(ComplianceRiskSpecification.filterBy(organizationId, query),
                sortResolver.toSort(query));
        return toResponses(organizationId, risks);
    }

    /**
     * Purpose:
     * Builds the response of one risk of the organization, with all its links.
     *
     * Bigger picture:
     * Lets a write answer with the same shape as one row of the register, so the client
     * can replace the row without reading the list again.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param organizationId the organization of the request
     * @param risk the risk
     * @return the response
     */
    @Override
    public ComplianceRiskResponse toResponse(UUID organizationId, ComplianceRisk risk) {
        return toResponses(organizationId, List.of(risk)).get(0);
    }

    /**
     * Purpose:
     * Reads the IDs of the vulnerabilities linked to a risk of the organization.
     *
     * Bigger picture:
     * Feeds the riskId filter of the vulnerability list. A risk of no or another
     * organization gives an empty list, so the filter shows nothing instead of failing.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param organizationId the organization of the request
     * @param riskId the risk
     * @return the linked vulnerability IDs
     */
    @Override
    public List<UUID> getVulnerabilityIds(UUID organizationId, UUID riskId) {
        List<UUID> ids = new ArrayList<>();
        for (ComplianceRiskVulnerabilityLinkProjection link : riskRepository.findVulnerabilityLinksByRiskIds(
                organizationId, List.of(riskId))) {
            ids.add(link.getVulnerabilityId());
        }
        return ids;
    }

    /**
     * Purpose:
     * Reads the risks linked to each of these vulnerabilities of the organization, by
     * risk number, with the level of each risk.
     *
     * Bigger picture:
     * Feeds the risks list of the vulnerability response in one query for a whole page
     * of vulnerabilities. A vulnerability without risks has no entry, and an empty input
     * answers without a query.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param organizationId the organization of the request
     * @param vulnerabilityIds the vulnerabilities
     * @return the risk summaries per vulnerability ID
     */
    @Override
    public Map<UUID, List<ComplianceRiskSummaryResponse>> getRisksByVulnerabilityIds(UUID organizationId,
                                                                                    Collection<UUID> vulnerabilityIds) {
        Map<UUID, List<ComplianceRiskSummaryResponse>> risks = new HashMap<>();
        if (vulnerabilityIds.isEmpty()) {
            return risks;
        }
        for (ComplianceRiskVulnerabilityLinkProjection link : riskRepository.findVulnerabilityLinksByVulnerabilityIds(
                organizationId, vulnerabilityIds)) {
            linkGrouper.addTo(risks, link.getVulnerabilityId(),
                    riskMapper.toSummaryResponse(link, levelCalculator.levelOf(link.getRiskScore())));
        }
        return risks;
    }

    /**
     * Builds the responses of these risks, in their order, with all their links.
     *
     * Step 1 - Collect the risk IDs:
     * An empty list answers at once, so no link query runs for nothing. Otherwise the
     * IDs of all risks are collected for the link queries.
     *
     * Step 2 - Read and group the asset links:
     * The asset links of all risks are read in one query and grouped by risk, each
     * turned into an asset summary with its derived criticality.
     *
     * Step 3 - Read the requirement links and the controls that meet them:
     * The requirement links of all risks are read in one query and grouped by risk.
     * The controls linked to any of those requirements are read in one more query,
     * skipped when no risk has a requirement, so each risk's controls can be derived.
     *
     * Step 4 - Read and group the vulnerability links:
     * The vulnerability links of all risks are read in one query and grouped by risk.
     *
     * Step 5 - Load the last editors:
     * The risks keep their last editor as a plain user ID, so the users of all risks are
     * loaded in one call through {@link ComplianceUserLookup#usersByIds}.
     *
     * Step 6 - Build one response per risk:
     * Each risk gets its last editor, the level of its score and its links, an empty list for a link type
     * it has none of, in the order of the input; the mapper derives its controls from
     * its requirements.
     *
     * @docType GUIDE
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param organizationId the organization of the request
     * @param risks the risks, in the order of the answer
     * @return one response per risk
     */
    private List<ComplianceRiskResponse> toResponses(UUID organizationId, List<ComplianceRisk> risks) {
        // 1. Collect the risk IDs
        List<ComplianceRiskResponse> responses = new ArrayList<>();
        // No risks means nothing to show, so no link query runs for nothing.
        if (risks.isEmpty()) {
            return responses;
        }
        List<UUID> riskIds = new ArrayList<>();
        // Goal: read the links of all risks in one query each. We collect the ID of every listed risk first.
        for (ComplianceRisk risk : risks) {
            riskIds.add(risk.getId());
        }

        // 2. Read and group the asset links
        Map<UUID, List<ComplianceAssetSummaryResponse>> assets = new HashMap<>();
        // Goal: the register shows the assets each risk is a scenario on. Each link row becomes an asset summary.
        for (ComplianceRiskAssetLinkProjection link : riskRepository.findAssetLinksByRiskIds(organizationId,
                riskIds)) {
            linkGrouper.addTo(assets, link.getRiskId(), assetMapper.toAssetSummary(link,
                    criticalityCalculator.criticalityOf(link.getConfidentiality(), link.getIntegrity(),
                            link.getAvailability())));
        }

        // 3. Read the requirement links and the controls that meet them
        Map<UUID, List<ComplianceRiskRequirementLinkProjection>> requirements = new HashMap<>();
        Set<UUID> requirementIds = new LinkedHashSet<>();
        // Goal: derive each risk's controls from its requirements. We group the links and note every requirement once.
        for (ComplianceRiskRequirementLinkProjection link : riskRepository.findRequirementLinksByRiskIds(
                organizationId, riskIds)) {
            linkGrouper.addTo(requirements, link.getRiskId(), link);
            requirementIds.add(link.getRequirementId());
        }
        List<ComplianceRequirementControlLinkProjection> controlLinks = new ArrayList<>();
        // Without any linked requirement there are no controls to derive, so the control query is skipped.
        if (!requirementIds.isEmpty()) {
            controlLinks = controlRepository.findRequirementLinks(organizationId, requirementIds);
        }

        // 4. Read and group the vulnerability links
        Map<UUID, List<ComplianceRiskVulnerabilityLinkProjection>> vulnerabilities = new HashMap<>();
        // Goal: the register shows the vulnerabilities behind each risk. Each link row is added to its risk's group.
        for (ComplianceRiskVulnerabilityLinkProjection link : riskRepository.findVulnerabilityLinksByRiskIds(
                organizationId, riskIds)) {
            linkGrouper.addTo(vulnerabilities, link.getRiskId(), link);
        }

        // 5. Load the last editors
        List<UUID> userIds = new ArrayList<>();
        // Goal: show who saved each risk last without one user query per row. We collect every editor ID first.
        for (ComplianceRisk risk : risks) {
            userIds.add(risk.getUpdatedById());
        }
        Map<UUID, User> users = userLookup.usersByIds(userIds);

        // 6. Build one response per risk
        // Goal: one response per risk in the order of the input, each with its editor, level and links.
        for (ComplianceRisk risk : risks) {
            responses.add(riskMapper.toResponse(risk, users.get(risk.getUpdatedById()),
                    levelCalculator.levelOf(risk.getScore()),
                    linkGrouper.linksOf(assets, risk.getId()), linkGrouper.linksOf(requirements, risk.getId()),
                    controlLinks, linkGrouper.linksOf(vulnerabilities, risk.getId())));
        }
        return responses;
    }
}
