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
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.constant.ComplianceRiskConstant;
import com.korur.oba.apps.kazan.compliance.constant.ComplianceRiskExceptionLogConstant;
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
import com.korur.oba.apps.kazan.compliance.entity.ComplianceAsset;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceRequirement;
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
import com.korur.oba.apps.kazan.exception.ExceptionDomainKazanError;
import com.korur.oba.apps.kazan.vulnerability.entity.Vulnerability;
import com.korur.oba.apps.kazan.vulnerability.enums.VulnerabilitySeverity;
import com.korur.oba.dojo.dto.SortResolver;
import com.korur.oba.dojo.exception.internal.business.NotFoundException;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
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

    // Logs a single read of a risk the organization does not have.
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
     * @updated 2026-12-06
     * @param organizationId the organization of the request
     * @param query the optional search and link filters and the sort
     * @return the matching risks
     */
    @Override
    public List<ComplianceRiskListResponse> listRisks(UUID organizationId, ComplianceRiskQueryRequest query) {
        List<ComplianceRisk> risks = riskRepository.findAll(ComplianceRiskSpecification.filterBy(organizationId, query),
                sortResolver.toSort(query));
        return toListResponses(organizationId, risks);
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
     * same values, and the ID lists come from the risk's own link sets inside this
     * transaction, sorted by {@link #sortedAssetIds}, {@link #sortedRequirementIds} and
     * {@link #sortedVulnerabilityIds}.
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
        RiskLinks links = readLinks(organizationId, List.of(risk));
        List<ComplianceRiskRequirementLinkProjection> requirementLinks = linkGrouper.linksOf(links.requirements(),
                risk.getId());
        return riskMapper.toDetailResponse(risk, links.users().get(risk.getUpdatedById()),
                levelCalculator.levelOf(risk.getScore()), linkGrouper.linksOf(links.assets(), risk.getId()),
                requirementLinks, deriveControls(requirementIdsOf(requirementLinks), links.controlLinks()),
                linkGrouper.linksOf(links.vulnerabilities(), risk.getId()), sortedAssetIds(risk),
                sortedRequirementIds(risk), sortedVulnerabilityIds(risk));
    }

    /**
     * Purpose:
     * Reads one live risk of the organization with its version and the IDs of its
     * assets, requirements and vulnerabilities.
     *
     * Bigger picture:
     * Backs GET /kazan/compliance/risks/{riskId}, which an edit screen calls before it
     * shows the form. The lookup is scoped by organization and leaves deleted risks out,
     * so another organization's risk and a deleted one both read as missing. It reads the
     * repository instead of calling
     * {@link com.korur.oba.apps.kazan.compliance.validator.ComplianceRiskValidator#ensureRiskExists}:
     * that validator depends on the vulnerability query service, which depends on this
     * service, so injecting it here would close a bean cycle.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param organizationId the organization of the request
     * @param riskId         the risk
     * @return the risk's {@link ComplianceRiskDetailResponse}
     * @throws NotFoundException if the organization has no live risk with the ID
     */
    @Override
    public ComplianceRiskDetailResponse getRisk(UUID organizationId, UUID riskId) {
        Optional<ComplianceRisk> risk = riskRepository.findByIdAndOrganizationId(riskId, organizationId);
        // A missing, foreign or deleted risk is refused with the same 404, so its existence does not leak.
        if (risk.isEmpty()) {
            loggingService.error(LOG_PREFIX, LogLayer.SERVICE, ComplianceRiskExceptionLogConstant.RISK_NOT_FOUND,
                    riskId, organizationId);
            throw new NotFoundException(ExceptionDomainKazanError.NOT_COMPLIANCE_RISK_FOUND,
                    Map.of(ComplianceRiskConstant.FIELD_RISK_ID, riskId));
        }
        return toDetailResponse(organizationId, risk.get());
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
    private List<ComplianceRiskListResponse> toListResponses(UUID organizationId, List<ComplianceRisk> risks) {
        // 1. Answer an empty list at once
        List<ComplianceRiskListResponse> responses = new ArrayList<>();
        // No risks means nothing to show, so no link query runs for nothing.
        if (risks.isEmpty()) {
            return responses;
        }

        // 2. Read the links and editors
        RiskLinks links = readLinks(organizationId, risks);

        // 3. Build one response per risk
        // Goal: one response per risk in the order of the input, each with its editor, level and links.
        for (ComplianceRisk risk : risks) {
            List<ComplianceRiskRequirementLinkProjection> requirementLinks = linkGrouper.linksOf(links.requirements(),
                    risk.getId());
            responses.add(riskMapper.toListResponse(risk, links.users().get(risk.getUpdatedById()),
                    levelCalculator.levelOf(risk.getScore()), linkGrouper.linksOf(links.assets(), risk.getId()),
                    requirementLinks, deriveControls(requirementIdsOf(requirementLinks), links.controlLinks()),
                    linkGrouper.linksOf(links.vulnerabilities(), risk.getId())));
        }
        return responses;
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
    private RiskLinks readLinks(UUID organizationId, List<ComplianceRisk> risks) {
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
        return new RiskLinks(assets, requirements, controlLinks, vulnerabilities, userLookup.usersByIds(userIds));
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
    private static Set<UUID> requirementIdsOf(List<ComplianceRiskRequirementLinkProjection> requirementLinks) {
        Set<UUID> requirementIds = new HashSet<>();
        // Goal: know which requirements belong to this risk. We note the requirement of every link.
        for (ComplianceRiskRequirementLinkProjection link : requirementLinks) {
            requirementIds.add(link.getRequirementId());
        }
        return requirementIds;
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
        // Goal: the risk shows the controls that treat it through its requirements. The links arrive by control
        // number; seen remembers the controls already added.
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
     * same way sees an unchanged set as an unchanged list. The IDs come from the risk's own
     * link set, not from the display links, so the caller must still be inside the
     * transaction that loaded the risk. A missing set reads as no links, so the answer is
     * never null.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-07
     * @updated 2026-12-07
     * @param risk the risk, with its asset set still loadable in this transaction
     * @return the asset IDs, sorted; empty when the risk has none
     */
    private static List<UUID> sortedAssetIds(ComplianceRisk risk) {
        List<UUID> ids = new ArrayList<>();
        // A risk built without its asset set concerns no asset, so the answer is an empty list, never null.
        if (risk.getAssets() == null) {
            return ids;
        }

        Map<String, UUID> sorted = new TreeMap<>();
        // Goal: a stable order the edit screen can compare with what it sends back. We file each linked asset's ID
        // under its text, and the tree map keeps the texts sorted.
        for (ComplianceAsset item : risk.getAssets()) {
            sorted.put(item.getId().toString(), item.getId());
        }
        ids.addAll(sorted.values());
        return ids;
    }

    /**
     * Purpose:
     * Lists the IDs of the requirements linked to a risk, sorted by their text form, for its
     * {@link ComplianceRiskDetailResponse}.
     *
     * Bigger picture:
     * Fills {@link ComplianceRiskDetailResponse#requirementIds()}, the list an edit screen sends
     * back with its next update. The text order is the order PostgreSQL gives UUIDs (Java's
     * {@link UUID#compareTo} compares signed numbers and differs), so a client that sorts the
     * same way sees an unchanged set as an unchanged list. The IDs come from the risk's own
     * link set, not from the display links, so the caller must still be inside the
     * transaction that loaded the risk. A missing set reads as no links, so the answer is
     * never null.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-07
     * @updated 2026-12-07
     * @param risk the risk, with its requirement set still loadable in this transaction
     * @return the requirement IDs, sorted; empty when the risk has none
     */
    private static List<UUID> sortedRequirementIds(ComplianceRisk risk) {
        List<UUID> ids = new ArrayList<>();
        // A risk built without its requirement set relates to no requirement, so the answer is an empty list, never null.
        if (risk.getRequirements() == null) {
            return ids;
        }

        Map<String, UUID> sorted = new TreeMap<>();
        // Goal: a stable order the edit screen can compare with what it sends back. We file each linked requirement's ID
        // under its text, and the tree map keeps the texts sorted.
        for (ComplianceRequirement item : risk.getRequirements()) {
            sorted.put(item.getId().toString(), item.getId());
        }
        ids.addAll(sorted.values());
        return ids;
    }

    /**
     * Purpose:
     * Lists the IDs of the vulnerabilities linked to a risk, sorted by their text form, for its
     * {@link ComplianceRiskDetailResponse}.
     *
     * Bigger picture:
     * Fills {@link ComplianceRiskDetailResponse#vulnerabilityIds()}, the list an edit screen sends
     * back with its next update. The text order is the order PostgreSQL gives UUIDs (Java's
     * {@link UUID#compareTo} compares signed numbers and differs), so a client that sorts the
     * same way sees an unchanged set as an unchanged list. The IDs come from the risk's own
     * link set, not from the display links, so the caller must still be inside the
     * transaction that loaded the risk. A missing set reads as no links, so the answer is
     * never null.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-07
     * @updated 2026-12-07
     * @param risk the risk, with its vulnerability set still loadable in this transaction
     * @return the vulnerability IDs, sorted; empty when the risk has none
     */
    private static List<UUID> sortedVulnerabilityIds(ComplianceRisk risk) {
        List<UUID> ids = new ArrayList<>();
        // A risk built without its vulnerability set has no vulnerability, so the answer is an empty list, never null.
        if (risk.getVulnerabilities() == null) {
            return ids;
        }

        Map<String, UUID> sorted = new TreeMap<>();
        // Goal: a stable order the edit screen can compare with what it sends back. We file each linked vulnerability's ID
        // under its text, and the tree map keeps the texts sorted.
        for (Vulnerability item : risk.getVulnerabilities()) {
            sorted.put(item.getId().toString(), item.getId());
        }
        ids.addAll(sorted.values());
        return ids;
    }

    /**
     * Purpose:
     * Holds the links and last editors of a set of risks, grouped by risk ID.
     *
     * Bigger picture:
     * Lets a list and a detail share one set of reads, so a row and a detail always show
     * the same assets, requirements, controls, vulnerabilities and editor.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-07
     * @updated 2026-12-07
     * @param assets          the asset summaries per risk ID, by asset number
     * @param requirements    the requirement links per risk ID, in framework and document order
     * @param controlLinks    the control links of all linked requirements, by control number
     * @param vulnerabilities the vulnerability summaries per risk ID, by vulnerability number
     * @param users           the last editors by user ID
     */
    private record RiskLinks(Map<UUID, List<ComplianceAssetSummaryResponse>> assets,
                             Map<UUID, List<ComplianceRiskRequirementLinkProjection>> requirements,
                             List<ComplianceRequirementControlLinkProjection> controlLinks,
                             Map<UUID, List<ComplianceRiskVulnerabilityResponse>> vulnerabilities,
                             Map<UUID, User> users) {
    }
}
