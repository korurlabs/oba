package com.korur.oba.apps.kazan.compliance.service.impl;

// 1. Framework-level
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;

// 4. Internal
import static com.korur.oba.apps.kazan.compliance.constant.service.ComplianceRiskServiceLogConstant.*;

import com.korur.oba.apps.kazan.compliance.dto.internal.ComplianceRiskLinksInternal;
import com.korur.oba.apps.kazan.compliance.dto.projection.ComplianceControlLinkProjection;
import com.korur.oba.apps.kazan.compliance.dto.projection.ComplianceRiskAssetLinkProjection;
import com.korur.oba.apps.kazan.compliance.dto.projection.ComplianceRiskRequirementLinkProjection;
import com.korur.oba.apps.kazan.compliance.dto.projection.ComplianceRiskVulnerabilityLinkProjection;
import com.korur.oba.apps.kazan.compliance.dto.request.ComplianceRiskQueryRequest;
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceAssetSummaryResponse;
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceRequirementControlResponse;
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceRiskApproverResponse;
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceRiskDetailResponse;
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceRiskListResponse;
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceRiskReviewResponse;
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceRiskReviewerResponse;
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceRiskSummaryResponse;
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceRiskVulnerabilityResponse;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceRisk;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceRiskReview;
import com.korur.oba.apps.kazan.compliance.helper.ComplianceAssetCriticalityCalculator;
import com.korur.oba.apps.kazan.compliance.helper.ComplianceLinkGrouper;
import com.korur.oba.apps.kazan.compliance.helper.ComplianceRiskLevelCalculator;
import com.korur.oba.apps.kazan.compliance.helper.ComplianceRiskReviewOverdueRule;
import com.korur.oba.apps.kazan.compliance.helper.ComplianceUserLookup;
import com.korur.oba.apps.kazan.compliance.mapper.ComplianceAssetMapper;
import com.korur.oba.apps.kazan.compliance.mapper.ComplianceRiskMapper;
import com.korur.oba.apps.kazan.compliance.repository.ComplianceRiskRepository;
import com.korur.oba.apps.kazan.compliance.repository.ComplianceRiskReviewRepository;
import com.korur.oba.apps.kazan.compliance.service.ComplianceRiskQueryService;
import com.korur.oba.apps.kazan.compliance.specification.ComplianceRiskSpecification;
import com.korur.oba.apps.kazan.compliance.validator.ComplianceRiskValidator;
import com.korur.oba.apps.kazan.vulnerability.enums.VulnerabilitySeverity;
import com.korur.oba.dojo.dto.SortResolver;
import com.korur.oba.dojo.exception.internal.business.NotFoundException;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.dojo.time.BusinessCalendar;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.organization.service.OrganizationMemberQueryService;
import com.korur.oba.shrine.organization.enums.OrganizationMemberPosition;

/**
 * Purpose:
 * Implements {@link ComplianceRiskQueryService}: the reads of an organization's risk
 * register.
 *
 * Bigger picture:
 * A list reads its links in one query per link type for all listed risks, so the
 * number of queries does not grow with the number of risks. Levels, criticalities and
 * the requirements derived from the risk's controls are computed on every read. The
 * vulnerability services read risks through this service, so it must not depend on
 * any vulnerability service: that would close a bean cycle.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-06
 * @updated 2026-12-09
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class ComplianceRiskQueryServiceImpl implements ComplianceRiskQueryService {

    // Tags every log line of this service with its class.
    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(ComplianceRiskQueryServiceImpl.class);

    // Reads the organization's risks, their asset, control and vulnerability links, and the requirements of their
    // controls.
    private final ComplianceRiskRepository riskRepository;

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

    // Reads the review history of a risk.
    private final ComplianceRiskReviewRepository reviewRepository;

    // Business calendar that decides what today is for the overdue filter and flag.
    private final BusinessCalendar businessCalendar;

    // Decides whether a risk's review is overdue, by the rule of the overdue filter.
    private final ComplianceRiskReviewOverdueRule reviewOverdueRule;

    // Reads the positions the owners of the risks hold in the organization.
    private final OrganizationMemberQueryService organizationMemberQueryService;

    /**
     * Purpose:
     * Lists the organization's risks that match the filters, in the requested order,
     * with their level, assets, controls, derived requirements and vulnerabilities.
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
        // Today on the business calendar decides which risks are overdue for review.
        LocalDate today = businessCalendar.today();
        // Read the organization's risks that match the filters, in the order the register asked for.
        List<ComplianceRisk> matchingRisks = riskRepository.findAll(
                ComplianceRiskSpecification.filterBy(organizationId, query, today), sortResolver.toSort(query));
        // Put together each row with its level, links and the requirements its controls meet.
        List<ComplianceRiskListResponse> riskList = buildRiskList(organizationId, matchingRisks, today);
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
     * {@link #listControlsInTheOrderTheDatabaseSorts} and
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
        // Read the review history with the names of its reviewers.
        List<ComplianceRiskReviewResponse> reviewHistory = buildReviewHistory(organizationId, risk);
        // Decide on today's business day whether the review is overdue, as the register's overdue filter does.
        boolean reviewOverdue = reviewOverdueRule.isReviewOverdue(risk, businessCalendar.today());
        // Put together the detail with the sorted link lists the edit screen sends back.
        ComplianceRiskDetailResponse riskDetail = buildRiskDetail(risk, riskLinks, reviewOverdue, reviewHistory);
        // Record how many assets, controls and vulnerabilities the risk is linked to.
        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, RISK_DETAIL_BUILT, risk.getId(), organizationId,
                riskDetail.assetIds().size(), riskDetail.controlIds().size(),
                riskDetail.vulnerabilityIds().size());
        return riskDetail;
    }

    /**
     * Purpose:
     * Reads one live risk of the organization with its version and the IDs of its
     * assets, controls and vulnerabilities.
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
     * Reads the live risks of the organization among the given IDs, by risk number.
     *
     * Bigger picture:
     * The ticket domain checks and links the risks of a DRILL ticket through this method. A deleted risk is left
     * out by the soft delete of every read, and a risk of another organization is left out here.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @param organizationId the organization of the request
     * @param ids the risk IDs
     * @return the live risks of the organization found, by number
     */
    @Override
    public List<ComplianceRisk> getEntitiesByIds(UUID organizationId, Collection<UUID> ids) {
        // Record for how many risks another domain asks.
        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, RISKS_BY_IDS_READING, organizationId, ids.size());
        // Read the live risks among the IDs and keep those of this organization, by number.
        List<ComplianceRisk> risksOfTheOrganization = findRisksOfTheOrganization(organizationId, ids);
        // Record how many of them are live risks of the organization.
        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, RISKS_BY_IDS_READ, organizationId,
                risksOfTheOrganization.size());
        return risksOfTheOrganization;
    }

    /**
     * Purpose:
     * Reads the live risks among the IDs and keeps those of the organization, sorted by number.
     *
     * Bigger picture:
     * Feeds {@link #getEntitiesByIds}; no IDs means no query.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @param organizationId the organization of the request
     * @param ids the risk IDs
     * @return the live risks of the organization, by number
     */
    private List<ComplianceRisk> findRisksOfTheOrganization(UUID organizationId, Collection<UUID> ids) {
        List<ComplianceRisk> risksOfTheOrganization = new ArrayList<>();
        // No IDs means no risks to read.
        if (ids.isEmpty()) {
            return risksOfTheOrganization;
        }
        // Keep only the risks of this organization; another organization's risk reads as unknown.
        for (ComplianceRisk risk : riskRepository.findAllById(new LinkedHashSet<>(ids))) {
            if (organizationId.equals(risk.getOrganizationId())) {
                risksOfTheOrganization.add(risk);
            }
        }
        // The register lists risks by number, so the answer does too.
        risksOfTheOrganization.sort(Comparator.comparingInt(ComplianceRisk::getNumber));
        return risksOfTheOrganization;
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
     * {@link #readLinks} reads the asset, control and vulnerability links, the requirements
     * of the linked controls and the last editors of all risks in one query each.
     *
     * Step 3 - Build one response per risk:
     * Each risk gets its last editor, the level of its score, its links and the
     * requirements its controls meet, an empty list for a link type it has none of, and
     * whether its review is overdue on the given business day, in the order of the input.
     *
     * @docType GUIDE
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-07
     * @param organizationId the organization of the request
     * @param risks the risks, in the order of the answer
     * @param today the current business day, for the reviewOverdue flag of each row
     * @return one response per risk
     */
    private List<ComplianceRiskListResponse> buildRiskList(UUID organizationId, List<ComplianceRisk> risks,
                                                           LocalDate today) {
        List<ComplianceRiskListResponse> riskList = new ArrayList<>();
        // No risks means nothing to show, so no link query runs for nothing.
        if (risks.isEmpty()) {
            return riskList;
        }
        ComplianceRiskLinksInternal riskLinks = readLinks(organizationId, risks);
        // Describe every risk in the order of the input, each with its editor, owner, level and links.
        for (ComplianceRisk risk : risks) {
            riskList.add(riskMapper.toListResponse(risk, riskLinks.users().get(risk.getUpdatedById()),
                    riskMapper.toOwnerResponse(risk.getOwnerId(), riskLinks.users().get(risk.getOwnerId())),
                    riskLinks.ownerPositions().getOrDefault(risk.getOwnerId(), List.of()),
                    buildApprover(risk, riskLinks.users()), levelCalculator.levelOf(risk.getScore()),
                    linkGrouper.linksOf(riskLinks.assets(), risk.getId()),
                    linkGrouper.linksOf(riskLinks.requirements(), risk.getId()),
                    linkGrouper.linksOf(riskLinks.controls(), risk.getId()),
                    linkGrouper.linksOf(riskLinks.vulnerabilities(), risk.getId()),
                    reviewOverdueRule.isReviewOverdue(risk, today)));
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
     * @param reviewOverdue whether the risk's review is overdue on today's business day
     * @param reviewHistory the reviews of the risk, newest first, built by {@link #buildReviewHistory}
     * @return the detail response
     */
    private ComplianceRiskDetailResponse buildRiskDetail(ComplianceRisk risk, ComplianceRiskLinksInternal riskLinks,
                                                         boolean reviewOverdue,
                                                         List<ComplianceRiskReviewResponse> reviewHistory) {
        List<ComplianceAssetSummaryResponse> assetLinks = linkGrouper.linksOf(riskLinks.assets(), risk.getId());
        List<ComplianceRequirementControlResponse> controlLinks = linkGrouper.linksOf(riskLinks.controls(),
                risk.getId());
        List<ComplianceRiskVulnerabilityResponse> vulnerabilityLinks = linkGrouper.linksOf(
                riskLinks.vulnerabilities(), risk.getId());
        return riskMapper.toDetailResponse(risk, riskLinks.users().get(risk.getUpdatedById()),
                riskMapper.toOwnerResponse(risk.getOwnerId(), riskLinks.users().get(risk.getOwnerId())),
                riskLinks.ownerPositions().getOrDefault(risk.getOwnerId(), List.of()),
                buildApprover(risk, riskLinks.users()), levelCalculator.levelOf(risk.getScore()), assetLinks,
                linkGrouper.linksOf(riskLinks.requirements(), risk.getId()), controlLinks,
                vulnerabilityLinks, listAssetsInTheOrderTheDatabaseSorts(assetLinks),
                listControlsInTheOrderTheDatabaseSorts(controlLinks),
                listVulnerabilitiesInTheOrderTheDatabaseSorts(vulnerabilityLinks), reviewOverdue, reviewHistory);
    }

    /**
     * Purpose:
     * Builds the approver of a risk from the users already loaded for its page, or null when the risk has no
     * approver.
     *
     * Bigger picture:
     * Only the risk owner approves a risk, and the approver id stays on the risk as an audit record, so a member who
     * left shows with the id and without names, as an owner does. A draft, a risk never approved and an approval from
     * before the owner approved risks have no approver id and show none.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-17
     * @updated 2026-12-17
     * @param risk the risk
     * @param users the users of the page, by id, loaded by {@link #readLinks}
     * @return the approver, or null when the risk has no approver
     */
    private ComplianceRiskApproverResponse buildApprover(ComplianceRisk risk, Map<UUID, User> users) {
        // No approver id means nobody approved the risk with the owner's approval, so the response shows none.
        if (risk.getApprovedById() == null) {
            return null;
        }
        return riskMapper.toApproverResponse(risk.getApprovedById(), users.get(risk.getApprovedById()));
    }

    /**
     * Reads the review history of a risk with the names of its reviewers.
     *
     * Step 1 - Read the reviews:
     * The reviews of the risk and their reviewer ids come in one query, newest review day first, then newest
     * record first.
     *
     * Step 2 - Load the reviewers:
     * The users behind every reviewer id of the history are loaded in one call through
     * {@link ComplianceUserLookup#usersByIds}; a user who is gone is absent and shows without a name.
     *
     * Step 3 - Build one response per review:
     * The reviewers of each review are sorted by the text of their id, so the order is the same on every read.
     *
     * @docType GUIDE
     * @author Merthan Tukus
     * @since 2026-12-09
     * @updated 2026-12-09
     * @param organizationId the organization of the request
     * @param risk the risk
     * @return the reviews, newest first; empty for a risk without reviews
     */
    private List<ComplianceRiskReviewResponse> buildReviewHistory(UUID organizationId, ComplianceRisk risk) {
        // 1. Read the reviews
        List<ComplianceRiskReview> reviews = reviewRepository.findReviewsOfRisk(organizationId, risk.getId());

        // 2. Load the reviewers
        List<UUID> reviewerIds = new ArrayList<>();
        // Goal: one user query for the whole history. We collect the reviewer ids of every review first.
        for (ComplianceRiskReview review : reviews) {
            reviewerIds.addAll(review.getReviewerIds());
        }
        Map<UUID, User> users = userLookup.usersByIds(reviewerIds);

        // 3. Build one response per review
        List<ComplianceRiskReviewResponse> reviewHistory = new ArrayList<>();
        for (ComplianceRiskReview review : reviews) {
            Map<String, UUID> reviewersByText = new TreeMap<>();
            // File each reviewer under the text of its id; the tree map keeps the order stable.
            for (UUID reviewerId : review.getReviewerIds()) {
                reviewersByText.put(reviewerId.toString(), reviewerId);
            }
            List<ComplianceRiskReviewerResponse> reviewers = new ArrayList<>();
            for (UUID reviewerId : reviewersByText.values()) {
                reviewers.add(riskMapper.toReviewerResponse(reviewerId, users.get(reviewerId)));
            }
            reviewHistory.add(riskMapper.toReviewResponse(review, reviewers));
        }
        return reviewHistory;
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
     * Step 3 - Read the control links and the requirements those controls meet:
     * The control links of all risks are read in one query and grouped by risk, each
     * turned into a control summary. The requirements met by those controls are read in
     * one more query and grouped by risk, keeping each requirement once per risk by
     * {@link #selectDistinctRequirements}, since two controls of a risk may meet the same
     * requirement. A risk stores no requirements of its own: they follow from its controls.
     *
     * Step 4 - Read and group the vulnerability links:
     * The vulnerability links of all risks are read in one query and grouped by risk,
     * each turned into a vulnerability summary whose severity is derived from its impact
     * score with {@link VulnerabilitySeverity#fromScore}, so it matches the severity the
     * vulnerability register shows.
     *
     * Step 5 - Load the last editors, the owners and the approvers:
     * The risks keep their last editor, their owner and their approver as plain user IDs, so the users of all risks are
     * loaded in one call through {@link ComplianceUserLookup#usersByIds}, and the positions the owners hold in the
     * organization in one more call through {@link OrganizationMemberQueryService#findPositionsByUserIds}, never
     * one query per row.
     *
     * @docType GUIDE
     * @author Merthan Tukus
     * @since 2026-12-07
     * @updated 2026-12-09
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

        // 3. Read the control links and the requirements those controls meet
        Map<UUID, List<ComplianceRequirementControlResponse>> controls = new HashMap<>();
        // Goal: the register shows the controls chosen to treat each risk. Each link row becomes a control summary.
        for (ComplianceControlLinkProjection link : riskRepository.findControlLinksByRiskIds(organizationId,
                riskIds)) {
            linkGrouper.addTo(controls, link.getOwnerId(), riskMapper.toControlResponse(link));
        }
        Map<UUID, List<ComplianceRiskRequirementLinkProjection>> requirements = selectDistinctRequirements(
                riskRepository.findRequirementLinksByRiskIds(organizationId, riskIds));

        // 4. Read and group the vulnerability links
        Map<UUID, List<ComplianceRiskVulnerabilityResponse>> vulnerabilities = new HashMap<>();
        // Goal: the register shows the vulnerabilities behind each risk, each with the severity band of its impact
        // score. Each link row becomes a vulnerability summary of its risk.
        for (ComplianceRiskVulnerabilityLinkProjection link : riskRepository.findVulnerabilityLinksByRiskIds(
                organizationId, riskIds)) {
            linkGrouper.addTo(vulnerabilities, link.getRiskId(),
                    riskMapper.toVulnerabilityResponse(link, VulnerabilitySeverity.fromScore(link.getImpactScore())));
        }

        // 5. Load the last editors, the owners and the approvers
        List<UUID> userIds = new ArrayList<>();
        List<UUID> ownerIds = new ArrayList<>();
        // Goal: show who saved, who owns and who approved each risk without one user query per row. We collect
        // every editor, owner and approver ID first; the lookup skips the null approver of an unapproved risk.
        for (ComplianceRisk risk : risks) {
            userIds.add(risk.getUpdatedById());
            userIds.add(risk.getOwnerId());
            userIds.add(risk.getApprovedById());
            ownerIds.add(risk.getOwnerId());
        }
        Map<UUID, List<OrganizationMemberPosition>> ownerPositions =
                organizationMemberQueryService.findPositionsByUserIds(organizationId, ownerIds);
        return new ComplianceRiskLinksInternal(assets, controls, requirements, vulnerabilities,
                userLookup.usersByIds(userIds), ownerPositions);
    }

    /**
     * Purpose:
     * Groups the requirement links of the risks' controls by risk, keeping each
     * requirement once per risk, in the order of the links.
     *
     * Bigger picture:
     * The requirements of a risk follow from its controls, and two controls of one risk
     * may meet the same requirement, so the link query returns that requirement once per
     * control. The first link of each requirement is kept, so the framework and document
     * order of the query stays.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-09
     * @updated 2026-12-09
     * @param requirementLinks the requirement links of the risks' controls, in framework and document order
     * @return the distinct requirements per risk ID, in the same order
     */
    private Map<UUID, List<ComplianceRiskRequirementLinkProjection>> selectDistinctRequirements(
            List<ComplianceRiskRequirementLinkProjection> requirementLinks) {
        Map<UUID, List<ComplianceRiskRequirementLinkProjection>> requirements = new HashMap<>();
        Map<UUID, Set<UUID>> seenRequirementsOfEachRisk = new HashMap<>();
        // Look at every link in query order; a requirement already kept for the same risk is skipped.
        for (ComplianceRiskRequirementLinkProjection link : requirementLinks) {
            Set<UUID> seenRequirements = seenRequirementsOfEachRisk.get(link.getRiskId());
            if (seenRequirements == null) {
                seenRequirements = new HashSet<>();
                seenRequirementsOfEachRisk.put(link.getRiskId(), seenRequirements);
            }
            if (seenRequirements.add(link.getRequirementId())) {
                linkGrouper.addTo(requirements, link.getRiskId(), link);
            }
        }
        return requirements;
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
     * Lists the IDs of the controls linked to a risk, sorted by their text form, for its
     * {@link ComplianceRiskDetailResponse}.
     *
     * Bigger picture:
     * Fills {@link ComplianceRiskDetailResponse#controlIds()}, the list an edit screen sends
     * back with its next update, in the order PostgreSQL gives UUIDs, as
     * {@link #listAssetsInTheOrderTheDatabaseSorts} explains. The IDs come from the
     * control links the detail already read.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-09
     * @updated 2026-12-09
     * @param controlLinks the risk's control summaries
     * @return the control IDs, sorted; empty when the risk has none
     */
    private static List<UUID> listControlsInTheOrderTheDatabaseSorts(
            List<ComplianceRequirementControlResponse> controlLinks) {
        Map<String, UUID> controlsByText = new TreeMap<>();
        // File each linked control under the text of its ID; the tree map keeps the texts sorted.
        for (ComplianceRequirementControlResponse control : controlLinks) {
            controlsByText.put(control.id().toString(), control.id());
        }
        return new ArrayList<>(controlsByText.values());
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
