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
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;

// 4. Internal
import static com.korur.oba.apps.kazan.compliance.constant.service.ComplianceRiskServiceLogConstant.*;

import com.korur.oba.apps.kazan.compliance.dto.internal.ComplianceRiskLinksInternal;
import com.korur.oba.apps.kazan.compliance.dto.projection.ComplianceRequirementControlLinkProjection;
import com.korur.oba.apps.kazan.compliance.dto.projection.ComplianceRiskAssetLinkProjection;
import com.korur.oba.apps.kazan.compliance.dto.projection.ComplianceRiskRequirementLinkProjection;
import com.korur.oba.apps.kazan.compliance.dto.projection.ComplianceRiskVulnerabilityLinkProjection;
import com.korur.oba.apps.kazan.compliance.dto.request.ComplianceRiskQueryRequest;
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceAssetSummaryResponse;
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceRequirementControlResponse;
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceRiskDetailResponse;
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceRiskListResponse;
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceRiskSummaryResponse;
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceRiskVulnerabilityResponse;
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
import com.korur.oba.apps.kazan.compliance.validator.ComplianceRiskValidator;
import com.korur.oba.apps.kazan.vulnerability.enums.VulnerabilitySeverity;
import com.korur.oba.dojo.dto.SortResolver;
import com.korur.oba.dojo.exception.internal.business.NotFoundException;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;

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
 * @updated 2026-12-07
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class ComplianceRiskQueryServiceImpl implements ComplianceRiskQueryService {

    // Tags every log line of this service with its class.
    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(ComplianceRiskQueryServiceImpl.class);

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

    // Refuses a single read of a risk the organization does not have, with the register's one 404.
    private final ComplianceRiskValidator riskValidator;

    // Records each read, so a slow or surprising answer can be traced to its request.
    private final LoggingService loggingService;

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
     * @updated 2026-12-07
     * @param organizationId the organization of the request
     * @param query the optional search and link filters and the sort
     * @return the matching risks
     */
    @Override
    public List<ComplianceRiskListResponse> listRisks(UUID organizationId, ComplianceRiskQueryRequest query) {
        // Record which organization asks for its register, so a slow or surprising list can be traced to its request.
        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, RISKS_LISTING, organizationId);
        // Read the organization's risks that match the filters, in the order the register asked for.
        List<ComplianceRisk> matchingRisks = riskRepository.findAll(
                ComplianceRiskSpecification.filterBy(organizationId, query), sortResolver.toSort(query));
        // Put together each row with its level, links and the controls derived from its requirements.
        List<ComplianceRiskListResponse> riskList = buildRiskList(organizationId, matchingRisks);
        // Record how many risks the register shows, to explain a list that looks too short.
        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, RISKS_LISTED, organizationId, riskList.size());
        return riskList;
    }

    /**
     * Purpose:
     * Builds the detail response of one risk of the organization, with all its links,
     * the sorted IDs of its link sets and its version.
     *
     * Bigger picture:
     * Lets a write answer with everything the edit screen needs, so the client can send
     * its next update without reading the risk again. The links are read by
     * {@link #readLinks}, the same reads a list row uses, so a row and a detail show the
     * same values. The ID lists are taken from those same links, sorted by
     * {@link #listAssetsInTheOrderTheDatabaseSorts},
     * {@link #listRequirementsInTheOrderTheDatabaseSorts} and
     * {@link #listVulnerabilitiesInTheOrderTheDatabaseSorts}, so the risk's link sets are
     * not loaded a second time.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-07
     * @param organizationId the organization of the request
     * @param risk the risk
     * @return the detail response
     */
    @Override
    public ComplianceRiskDetailResponse toDetailResponse(UUID organizationId, ComplianceRisk risk) {
        // Record which risk's detail is built.
        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, RISK_DETAIL_BUILDING, risk.getId(), organizationId);
        // Read the risk's links and last editor with the same reads a list row uses, so both show the same values.
        ComplianceRiskLinksInternal riskLinks = readLinks(organizationId, List.of(risk));
        // Put together the detail with the sorted link lists the edit screen sends back.
        ComplianceRiskDetailResponse riskDetail = buildRiskDetail(risk, riskLinks);
        // Record how many assets, requirements and vulnerabilities the risk is linked to.
        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, RISK_DETAIL_BUILT, risk.getId(), organizationId,
                riskDetail.assetIds().size(), riskDetail.requirementIds().size(),
                riskDetail.vulnerabilityIds().size());
        return riskDetail;
    }

    /**
     * Purpose:
     * Reads one live risk of the organization with its version and the IDs of its
     * assets, requirements and vulnerabilities.
     *
     * Bigger picture:
     * Backs GET /kazan/compliance/risks/{riskId}, which an edit screen calls before it
     * shows the form. The lookup is scoped by organization and leaves deleted risks out,
     * so another organization's risk and a deleted one both read as missing, through
     * {@link ComplianceRiskValidator#ensureRiskExists}, the same check every risk write uses.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-07
     * @param organizationId the organization of the request
     * @param riskId         the risk
     * @return the risk's {@link ComplianceRiskDetailResponse}
     * @throws NotFoundException if the organization has no live risk with the ID
     */
    @Override
    public ComplianceRiskDetailResponse getRisk(UUID organizationId, UUID riskId) {
        // Record which risk is asked for and where.
        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, RISK_READING, riskId, organizationId);
        // Load the live risk of this organization; a deleted or foreign risk is answered as missing.
        ComplianceRisk risk = riskValidator.ensureRiskExists(organizationId, riskId);
        // Answer with the same detail a write of the risk returns.
        ComplianceRiskDetailResponse riskDetail = toDetailResponse(organizationId, risk);
        // Record that the risk was read.
        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, RISK_READ, riskId, organizationId);
        return riskDetail;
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
     * @updated 2026-12-07
     * @param organizationId the organization of the request
     * @param riskId the risk
     * @return the linked vulnerability IDs
     */
    @Override
    public List<UUID> getVulnerabilityIds(UUID organizationId, UUID riskId) {
        // Record which risk the vulnerability list filters on.
        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, RISK_VULNERABILITIES_READING, riskId, organizationId);
        // Read the vulnerability links of this risk; a risk of another organization has none.
        List<ComplianceRiskVulnerabilityLinkProjection> vulnerabilityLinks =
                riskRepository.findVulnerabilityLinksByRiskIds(organizationId, List.of(riskId));
        // The vulnerability list filters on the vulnerabilities alone, so only they are kept.
        List<UUID> vulnerabilitiesTheRiskNames = selectLinkedVulnerabilities(vulnerabilityLinks);
        // Record how many vulnerabilities the filter will show.
        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, RISK_VULNERABILITIES_READ, riskId, organizationId,
                vulnerabilitiesTheRiskNames.size());
        return vulnerabilitiesTheRiskNames;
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
     * @updated 2026-12-07
     * @param organizationId the organization of the request
     * @param vulnerabilityIds the vulnerabilities
     * @return the risk summaries per vulnerability ID
     */
    @Override
    public Map<UUID, List<ComplianceRiskSummaryResponse>> getRisksByVulnerabilityIds(UUID organizationId,
                                                                                    Collection<UUID> vulnerabilityIds) {
        // Record for how many vulnerabilities the risks are asked.
        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, VULNERABILITY_RISKS_READING, organizationId,
                vulnerabilityIds.size());
        // Read the risks behind every vulnerability of the page at once, each with the level of its score.
        Map<UUID, List<ComplianceRiskSummaryResponse>> risksOfEachVulnerability =
                findRisksOfEachVulnerability(organizationId, vulnerabilityIds);
        // Record how many of the vulnerabilities have a risk.
        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, VULNERABILITY_RISKS_READ, organizationId,
                risksOfEachVulnerability.size());
        return risksOfEachVulnerability;
    }

    /**
     * Purpose:
     * Reads the summaries of the organization's live risks among these IDs, each with
     * the level of its score.
     *
     * Bigger picture:
     * Serves the ticket link write, which must prove that the risk a ticket treats
     * belongs to the organization and is not deleted, and the ticket reads, which show
     * the risk of every ticket on a page from one query.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @param organizationId the organization of the request
     * @param riskIds        the risks
     * @return the risk summaries per risk ID, by risk number
     */
    @Override
    public Map<UUID, ComplianceRiskSummaryResponse> getSummariesByIds(UUID organizationId, Collection<UUID> riskIds) {
        // Record how many risks another domain asks for and where.
        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, RISK_SUMMARIES_READING, organizationId, riskIds.size());
        // Read the live risks of this organization among the IDs, each as a summary with the level of its score.
        Map<UUID, ComplianceRiskSummaryResponse> summaryOfEachRisk = findSummaryOfEachLiveRisk(organizationId,
                riskIds);
        // Record how many of them exist, so a refused link or a missing summary can be traced.
        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, RISK_SUMMARIES_READ, organizationId,
                summaryOfEachRisk.size());
        return summaryOfEachRisk;
    }

    /**
     * Purpose:
     * Reads the organization's live risks among these IDs and files each, as a summary
     * with the level of its score, under its ID.
     *
     * Bigger picture:
     * An empty ID list answers without a query, since an IN clause needs at least one
     * value. The map keeps the risk number order of the query.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @param organizationId the organization of the request
     * @param riskIds        the risks
     * @return the risk summaries per risk ID
     */
    private Map<UUID, ComplianceRiskSummaryResponse> findSummaryOfEachLiveRisk(UUID organizationId,
                                                                             Collection<UUID> riskIds) {
        Map<UUID, ComplianceRiskSummaryResponse> summaryOfEachRisk = new LinkedHashMap<>();
        // Without IDs there is nothing to look up, so no query runs.
        if (riskIds.isEmpty()) {
            return summaryOfEachRisk;
        }
        // File every live risk of the organization under its ID, with the level its score falls in.
        for (ComplianceRisk risk : riskRepository.findByOrganizationIdAndIdInOrderByNumberAsc(organizationId,
                riskIds)) {
            summaryOfEachRisk.put(risk.getId(), riskMapper.toSummaryResponse(risk,
                    levelCalculator.levelOf(risk.getScore())));
        }
        return summaryOfEachRisk;
    }

    /**
     * Purpose:
     * Picks the vulnerability IDs out of a risk's vulnerability links, in the order of the links.
     *
     * Bigger picture:
     * The riskId filter of the vulnerability list needs the IDs only.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-07
     * @updated 2026-12-07
     * @param vulnerabilityLinks the risk's vulnerability links
     * @return the linked vulnerability IDs
     */
    private static List<UUID> selectLinkedVulnerabilities(
            List<ComplianceRiskVulnerabilityLinkProjection> vulnerabilityLinks) {
        List<UUID> vulnerabilitiesTheRiskNames = new ArrayList<>();
        // Note the vulnerability of every link, in the order of the query.
        for (ComplianceRiskVulnerabilityLinkProjection link : vulnerabilityLinks) {
            vulnerabilitiesTheRiskNames.add(link.getVulnerabilityId());
        }
        return vulnerabilitiesTheRiskNames;
    }

    /**
     * Purpose:
     * Reads the risks linked to these vulnerabilities and groups them by vulnerability,
     * each as a summary with the level of its score.
     *
     * Bigger picture:
     * An empty page needs no risks, so the database is not asked.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-07
     * @updated 2026-12-07
     * @param organizationId the organization of the request
     * @param vulnerabilityIds the vulnerabilities of the page
     * @return the risk summaries per vulnerability ID
     */
    private Map<UUID, List<ComplianceRiskSummaryResponse>> findRisksOfEachVulnerability(
            UUID organizationId, Collection<UUID> vulnerabilityIds) {
        Map<UUID, List<ComplianceRiskSummaryResponse>> risksOfEachVulnerability = new HashMap<>();
        // Without vulnerabilities there is nothing to look up, so no query runs.
        if (vulnerabilityIds.isEmpty()) {
            return risksOfEachVulnerability;
        }
        // File every link under its vulnerability, in risk number order, as a summary with the risk's level.
        for (ComplianceRiskVulnerabilityLinkProjection link : riskRepository.findVulnerabilityLinksByVulnerabilityIds(
                organizationId, vulnerabilityIds)) {
            linkGrouper.addTo(risksOfEachVulnerability, link.getVulnerabilityId(),
                    riskMapper.toSummaryResponse(link, levelCalculator.levelOf(link.getRiskScore())));
        }
        return risksOfEachVulnerability;
    }

    /**
     * Builds the list rows of these risks, in their order, with all their links.
     *
     * Step 1 - Answer an empty list at once:
     * No risks means nothing to show, so no link query runs for nothing.
     *
     * Step 2 - Read the links and editors:
     * {@link #readLinks} reads the asset, requirement, control and vulnerability links and
     * the last editors of all risks in one query each.
     *
     * Step 3 - Build one response per risk:
     * Each risk gets its last editor, the level of its score, its links and the controls
     * derived from its requirements by {@link #deriveControls}, an empty list for a link
     * type it has none of, in the order of the input.
     *
     * @docType GUIDE
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-07
     * @param organizationId the organization of the request
     * @param risks the risks, in the order of the answer
     * @return one response per risk
     */
    private List<ComplianceRiskListResponse> buildRiskList(UUID organizationId, List<ComplianceRisk> risks) {
        List<ComplianceRiskListResponse> riskList = new ArrayList<>();
        // No risks means nothing to show, so no link query runs for nothing.
        if (risks.isEmpty()) {
            return riskList;
        }
        ComplianceRiskLinksInternal riskLinks = readLinks(organizationId, risks);
        // Describe every risk in the order of the input, each with its editor, level and links.
        for (ComplianceRisk risk : risks) {
            List<ComplianceRiskRequirementLinkProjection> requirementLinks = linkGrouper.linksOf(
                    riskLinks.requirements(), risk.getId());
            riskList.add(riskMapper.toListResponse(risk, riskLinks.users().get(risk.getUpdatedById()),
                    levelCalculator.levelOf(risk.getScore()), linkGrouper.linksOf(riskLinks.assets(), risk.getId()),
                    requirementLinks, deriveControls(selectRequirementsOfTheRisk(requirementLinks),
                            riskLinks.controlLinks()),
                    linkGrouper.linksOf(riskLinks.vulnerabilities(), risk.getId())));
        }
        return riskList;
    }

    /**
     * Purpose:
     * Puts together the detail of one risk from its links, with the sorted ID lists of
     * its link sets.
     *
     * Bigger picture:
     * Shows the same values as the risk's list row, plus the ID lists the edit screen
     * sends back with its next update.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-07
     * @updated 2026-12-07
     * @param risk the risk
     * @param riskLinks the links and last editor of the risk, read by {@link #readLinks}
     * @return the detail response
     */
    private ComplianceRiskDetailResponse buildRiskDetail(ComplianceRisk risk, ComplianceRiskLinksInternal riskLinks) {
        List<ComplianceAssetSummaryResponse> assetLinks = linkGrouper.linksOf(riskLinks.assets(), risk.getId());
        List<ComplianceRiskRequirementLinkProjection> requirementLinks = linkGrouper.linksOf(
                riskLinks.requirements(), risk.getId());
        List<ComplianceRiskVulnerabilityResponse> vulnerabilityLinks = linkGrouper.linksOf(
                riskLinks.vulnerabilities(), risk.getId());
        return riskMapper.toDetailResponse(risk, riskLinks.users().get(risk.getUpdatedById()),
                levelCalculator.levelOf(risk.getScore()), assetLinks, requirementLinks,
                deriveControls(selectRequirementsOfTheRisk(requirementLinks), riskLinks.controlLinks()),
                vulnerabilityLinks, listAssetsInTheOrderTheDatabaseSorts(assetLinks),
                listRequirementsInTheOrderTheDatabaseSorts(requirementLinks),
                listVulnerabilitiesInTheOrderTheDatabaseSorts(vulnerabilityLinks));
    }

    /**
     * Reads the links and last editors of these risks, grouped by risk.
     *
     * Step 1 - Collect the risk IDs:
     * The IDs of all risks are collected for the link queries.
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
     * The vulnerability links of all risks are read in one query and grouped by risk,
     * each turned into a vulnerability summary whose severity is derived from its impact
     * score with {@link VulnerabilitySeverity#fromScore}, so it matches the severity the
     * vulnerability register shows.
     *
     * Step 5 - Load the last editors:
     * The risks keep their last editor as a plain user ID, so the users of all risks are
     * loaded in one call through {@link ComplianceUserLookup#usersByIds}.
     *
     * @docType GUIDE
     * @author Merthan Tukus
     * @since 2026-12-07
     * @updated 2026-12-07
     * @param organizationId the organization of the request
     * @param risks the risks, never empty
     * @return the links and editors of the risks
     */
    private ComplianceRiskLinksInternal readLinks(UUID organizationId, List<ComplianceRisk> risks) {
        // 1. Collect the risk IDs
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
        Map<UUID, List<ComplianceRiskVulnerabilityResponse>> vulnerabilities = new HashMap<>();
        // Goal: the register shows the vulnerabilities behind each risk, each with the severity band of its impact
        // score. Each link row becomes a vulnerability summary of its risk.
        for (ComplianceRiskVulnerabilityLinkProjection link : riskRepository.findVulnerabilityLinksByRiskIds(
                organizationId, riskIds)) {
            linkGrouper.addTo(vulnerabilities, link.getRiskId(),
                    riskMapper.toVulnerabilityResponse(link, VulnerabilitySeverity.fromScore(link.getImpactScore())));
        }

        // 5. Load the last editors
        List<UUID> userIds = new ArrayList<>();
        // Goal: show who saved each risk last without one user query per row. We collect every editor ID first.
        for (ComplianceRisk risk : risks) {
            userIds.add(risk.getUpdatedById());
        }
        return new ComplianceRiskLinksInternal(assets, requirements, controlLinks, vulnerabilities,
                userLookup.usersByIds(userIds));
    }

    /**
     * Purpose:
     * Collects the requirement IDs of one risk's requirement links.
     *
     * Bigger picture:
     * {@link #deriveControls} keeps only the control links of these requirements, so a
     * risk shows the controls of its own requirements and not those of another risk read
     * in the same list.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-07
     * @updated 2026-12-07
     * @param requirementLinks the risk's requirement links
     * @return the IDs of the risk's requirements
     */
    private static Set<UUID> selectRequirementsOfTheRisk(
            List<ComplianceRiskRequirementLinkProjection> requirementLinks) {
        Set<UUID> requirementsOfTheRisk = new HashSet<>();
        // Note the requirement of every link, so the controls can be matched to this risk alone.
        for (ComplianceRiskRequirementLinkProjection link : requirementLinks) {
            requirementsOfTheRisk.add(link.getRequirementId());
        }
        return requirementsOfTheRisk;
    }

    /**
     * Purpose:
     * Derives the controls that treat a risk through its requirements: the distinct
     * controls of the risk's requirements, in the order of the control links.
     *
     * Bigger picture:
     * A risk has no control links of its own; it is treated by the controls that meet the
     * requirements it relates to. The control links arrive by control number for all
     * requirements of a list, so only those of this risk's requirements are kept, and a
     * control that meets two of them is listed once. Each kept link is mapped by
     * {@link ComplianceRiskMapper#toControlResponse}.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-07
     * @updated 2026-12-07
     * @param requirementIds the IDs of the risk's requirements
     * @param controlLinks   the control links of the requirements, by control number
     * @return the distinct controls of the risk, by control number; empty when it has no requirement
     */
    private List<ComplianceRequirementControlResponse> deriveControls(
            Set<UUID> requirementIds, List<ComplianceRequirementControlLinkProjection> controlLinks) {
        List<ComplianceRequirementControlResponse> controls = new ArrayList<>();
        Set<UUID> seen = new HashSet<>();
        // Look at every control link, in control number order; seen remembers the controls already added.
        for (ComplianceRequirementControlLinkProjection link : controlLinks) {
            // Keep a link only when it belongs to one of the risk's requirements and its control is new, so a control
            // that meets two of the requirements is listed once.
            if (requirementIds.contains(link.getRequirementId()) && seen.add(link.getControlId())) {
                controls.add(riskMapper.toControlResponse(link));
            }
        }
        return controls;
    }

    /**
     * Purpose:
     * Lists the IDs of the assets linked to a risk, sorted by their text form, for its
     * {@link ComplianceRiskDetailResponse}.
     *
     * Bigger picture:
     * Fills {@link ComplianceRiskDetailResponse#assetIds()}, the list an edit screen sends
     * back with its next update. The text order is the order PostgreSQL gives UUIDs (Java's
     * {@link UUID#compareTo} compares signed numbers and differs), so a client that sorts the
     * same way sees an unchanged set as an unchanged list. The IDs come from the asset links
     * the detail already read, so the risk's asset set is not loaded again.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-07
     * @updated 2026-12-07
     * @param assetLinks the risk's asset summaries
     * @return the asset IDs, sorted; empty when the risk has none
     */
    private static List<UUID> listAssetsInTheOrderTheDatabaseSorts(List<ComplianceAssetSummaryResponse> assetLinks) {
        Map<String, UUID> assetsByText = new TreeMap<>();
        // File each linked asset under the text of its ID; the tree map keeps the texts sorted.
        for (ComplianceAssetSummaryResponse asset : assetLinks) {
            assetsByText.put(asset.id().toString(), asset.id());
        }
        return new ArrayList<>(assetsByText.values());
    }

    /**
     * Purpose:
     * Lists the IDs of the requirements linked to a risk, sorted by their text form, for its
     * {@link ComplianceRiskDetailResponse}.
     *
     * Bigger picture:
     * Fills {@link ComplianceRiskDetailResponse#requirementIds()}, the list an edit screen sends
     * back with its next update, in the order PostgreSQL gives UUIDs, as
     * {@link #listAssetsInTheOrderTheDatabaseSorts} explains. The IDs come from the
     * requirement links the detail already read.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-07
     * @updated 2026-12-07
     * @param requirementLinks the risk's requirement links
     * @return the requirement IDs, sorted; empty when the risk has none
     */
    private static List<UUID> listRequirementsInTheOrderTheDatabaseSorts(
            List<ComplianceRiskRequirementLinkProjection> requirementLinks) {
        Map<String, UUID> requirementsByText = new TreeMap<>();
        // File each linked requirement under the text of its ID; the tree map keeps the texts sorted.
        for (ComplianceRiskRequirementLinkProjection link : requirementLinks) {
            requirementsByText.put(link.getRequirementId().toString(), link.getRequirementId());
        }
        return new ArrayList<>(requirementsByText.values());
    }

    /**
     * Purpose:
     * Lists the IDs of the vulnerabilities linked to a risk, sorted by their text form, for its
     * {@link ComplianceRiskDetailResponse}.
     *
     * Bigger picture:
     * Fills {@link ComplianceRiskDetailResponse#vulnerabilityIds()}, the list an edit screen
     * sends back with its next update, in the order PostgreSQL gives UUIDs, as
     * {@link #listAssetsInTheOrderTheDatabaseSorts} explains. The IDs come from the
     * vulnerability links the detail already read.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-07
     * @updated 2026-12-07
     * @param vulnerabilityLinks the risk's vulnerability summaries
     * @return the vulnerability IDs, sorted; empty when the risk has none
     */
    private static List<UUID> listVulnerabilitiesInTheOrderTheDatabaseSorts(
            List<ComplianceRiskVulnerabilityResponse> vulnerabilityLinks) {
        Map<String, UUID> vulnerabilitiesByText = new TreeMap<>();
        // File each linked vulnerability under the text of its ID; the tree map keeps the texts sorted.
        for (ComplianceRiskVulnerabilityResponse vulnerability : vulnerabilityLinks) {
            vulnerabilitiesByText.put(vulnerability.id().toString(), vulnerability.id());
        }
        return new ArrayList<>(vulnerabilitiesByText.values());
    }
}
