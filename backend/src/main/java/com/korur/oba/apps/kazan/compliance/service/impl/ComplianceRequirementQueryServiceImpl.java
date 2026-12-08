package com.korur.oba.apps.kazan.compliance.service.impl;

// 1. Framework-level
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

// 4. Internal
import static com.korur.oba.apps.kazan.compliance.constant.service.ComplianceFrameworkServiceLogConstant.*;

import com.korur.oba.apps.kazan.compliance.constant.ComplianceFrameworkConstant;
import com.korur.oba.apps.kazan.compliance.dto.internal.ComplianceRequirementApplicabilityAndLinksInternal;
import com.korur.oba.apps.kazan.compliance.dto.projection.ComplianceRequirementControlLinkProjection;
import com.korur.oba.apps.kazan.compliance.dto.request.ComplianceRequirementQueryRequest;
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceRequirementDetailResponse;
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceRequirementListResponse;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceApplicability;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceFramework;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceRequirement;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceControlOutcome;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceRequirementStatus;
import com.korur.oba.apps.kazan.compliance.helper.ComplianceReadinessCalculator;
import com.korur.oba.apps.kazan.compliance.mapper.ComplianceFrameworkMapper;
import com.korur.oba.apps.kazan.compliance.repository.ComplianceApplicabilityRepository;
import com.korur.oba.apps.kazan.compliance.repository.ComplianceControlRepository;
import com.korur.oba.apps.kazan.compliance.repository.ComplianceFrameworkRepository;
import com.korur.oba.apps.kazan.compliance.repository.ComplianceRequirementRepository;
import com.korur.oba.apps.kazan.compliance.service.ComplianceRequirementQueryService;
import com.korur.oba.apps.kazan.compliance.specification.ComplianceRequirementSpecification;
import com.korur.oba.dojo.dto.SortResolver;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.identity.service.UserQueryService;

/**
 * Purpose:
 * Implements {@link ComplianceRequirementQueryService}: builds the organization's
 * Statement of Applicability rows and derives their status.
 *
 * Bigger picture:
 * A list takes a fixed number of queries whatever its size: the requirements
 * (Specification), the organization's applicability rows of those requirements, its
 * links joined with its controls, the frameworks of the requirements and the members
 * who decided. No query runs per row. Requirements and applicability rows hold only
 * the IDs of their framework and members, so the frameworks come from
 * {@link ComplianceFrameworkRepository} and the members from the identity domain's
 * {@link UserQueryService}, each in one call per list. Only the organization's
 * applicability rows and links are read, so another organization's decisions never
 * show. The status rules live in
 * {@link ComplianceReadinessCalculator#status}, shared with the framework readiness of
 * {@link com.korur.oba.apps.kazan.compliance.service.ComplianceFrameworkQueryService}.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-06
 * @updated 2026-12-07
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class ComplianceRequirementQueryServiceImpl implements ComplianceRequirementQueryService {

    // Tags every log line of this service with its class.
    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(ComplianceRequirementQueryServiceImpl.class);

    // Reads the requirements that match the filters.
    private final ComplianceRequirementRepository requirementRepository;

    // Reads the organization's applicability rows of the listed requirements.
    private final ComplianceApplicabilityRepository applicabilityRepository;

    // Reads the organization's control links of the listed requirements, with outcomes.
    private final ComplianceControlRepository controlRepository;

    // Reads the frameworks of the listed requirements, for their keys and the default order by framework key.
    private final ComplianceFrameworkRepository frameworkRepository;

    // Reads the members who decided last, from the identity domain, for the decider's name on each row.
    private final UserQueryService userQueryService;

    // Maps a requirement with its state to the row.
    private final ComplianceFrameworkMapper frameworkMapper;

    // Applies the status rules to an applicability and the linked outcomes.
    private final ComplianceReadinessCalculator readinessCalculator;

    // Turns the request's sortBy and sortDirection into a whitelisted sort.
    private final SortResolver sortResolver;

    // Records each read, so a slow or surprising answer can be traced to its request.
    private final LoggingService loggingService;

    /**
     * Purpose:
     * Lists the requirements that match the filters as the organization's rows.
     *
     * Bigger picture:
     * Backs the Statement of Applicability table; the filters come from
     * {@link ComplianceRequirementSpecification#filterBy} and the sort from the request
     * through the whitelisting {@link SortResolver}. A requirement holds only its
     * framework ID, so the default sort groups the rows by framework ID in the database
     * ({@link ComplianceFrameworkConstant#FIELD_FRAMEWORK_ID}), and {@link #buildRequirementList}
     * puts the groups in framework key order, keeping the database order (natural code
     * order) within each framework.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-07
     * @param organizationId the organization of the request
     * @param query          the optional framework, search and applicable filters and sort
     * @return the matching rows
     */
    @Override
    public List<ComplianceRequirementListResponse> listRequirements(UUID organizationId,
                                                                    ComplianceRequirementQueryRequest query) {
        // Record which organization asks for its Statement of Applicability.
        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, REQUIREMENTS_LISTING, organizationId);
        // Turn the requested order into one the database may sort by.
        Sort requestedOrder = sortResolver.toSort(query);
        // Read the requirements that match the filters, grouped by framework when the order starts with it.
        List<ComplianceRequirement> matchingRequirements = requirementRepository.findAll(
                ComplianceRequirementSpecification.filterBy(organizationId, query), requestedOrder);
        // Build the organization's row of each requirement, with the frameworks in key order when asked.
        List<ComplianceRequirementListResponse> requirementList = buildRequirementList(organizationId,
                matchingRequirements, requestedOrder.getOrderFor(ComplianceFrameworkConstant.FIELD_FRAMEWORK_ID));
        // Record how many rows matched, to explain a table that looks too short.
        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, REQUIREMENTS_LISTED, organizationId, requirementList.size());
        return requirementList;
    }

    /**
     * Purpose:
     * Builds the {@link ComplianceRequirementDetailResponse} of one requirement for the organization.
     *
     * Bigger picture:
     * Reuses the list path ({@link #buildRequirementList}) and turns its row into the detail through
     * {@link ComplianceFrameworkMapper#toRequirementDetailResponse}, so a write such as
     * {@link com.korur.oba.apps.kazan.compliance.service.ComplianceApplicabilityService#setApplicability}
     * answers with exactly the values the list shows.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-07
     * @param organizationId the organization of the request
     * @param requirement    the requirement
     * @return the requirement's detail, with the same values as its list row
     */
    @Override
    public ComplianceRequirementDetailResponse toDetail(UUID organizationId, ComplianceRequirement requirement) {
        // Record which requirement's detail is built.
        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, REQUIREMENT_DETAIL_BUILDING, requirement.getId(),
                organizationId);
        // Build the requirement's row exactly as the list shows it, so a write and the list agree.
        ComplianceRequirementListResponse requirementRow = buildRequirementList(organizationId, List.of(requirement),
                null).getFirst();
        // Turn that row into the detail.
        ComplianceRequirementDetailResponse requirementDetail = frameworkMapper.toRequirementDetailResponse(
                requirementRow);
        // Record that the detail was built.
        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, REQUIREMENT_DETAIL_BUILT, requirement.getId(),
                organizationId);
        return requirementDetail;
    }

    /**
     * Purpose:
     * Derives the organization's status of each requirement.
     *
     * Bigger picture:
     * Lets the framework reads compute readiness from the same rules as the rows
     * ({@link #deriveRequirementStatus}), without mapping full responses. The state is loaded once by
     * {@link #load}.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-07
     * @param organizationId the organization of the request
     * @param requirements   the requirements
     * @return one status per requirement, in the same order
     */
    @Override
    public List<ComplianceRequirementStatus> deriveStatuses(UUID organizationId,
                                                            Collection<ComplianceRequirement> requirements) {
        // Record how many requirements need a status.
        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, REQUIREMENT_STATUSES_DERIVING, organizationId,
                requirements.size());
        // Read the organization's decisions and control links of those requirements at once.
        ComplianceRequirementApplicabilityAndLinksInternal applicabilityAndLinks = load(organizationId, requirements);
        // Derive each requirement's status in the given order, since the caller pairs status i with requirement i.
        List<ComplianceRequirementStatus> requirementStatuses = deriveTheStatusOfEachRequirement(applicabilityAndLinks,
                requirements);
        // Record how many statuses were derived.
        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, REQUIREMENT_STATUSES_DERIVED, organizationId,
                requirementStatuses.size());
        return requirementStatuses;
    }

    /**
     * Purpose:
     * Derives the status of each requirement, in the given order.
     *
     * Bigger picture:
     * {@link #deriveStatuses} answers one status per requirement in the input order,
     * because the framework readiness pairs status i with requirement i.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-07
     * @updated 2026-12-07
     * @param applicabilityAndLinks the loaded applicability rows and links
     * @param requirements          the requirements
     * @return one status per requirement, in the same order
     */
    private List<ComplianceRequirementStatus> deriveTheStatusOfEachRequirement(
            ComplianceRequirementApplicabilityAndLinksInternal applicabilityAndLinks,
            Collection<ComplianceRequirement> requirements) {
        List<ComplianceRequirementStatus> requirementStatuses = new ArrayList<>();
        // Goal: framework readiness counts implemented requirements. We derive each status in the input order.
        for (ComplianceRequirement requirement : requirements) {
            requirementStatuses.add(deriveRequirementStatus(applicabilityAndLinks, requirement.getId()));
        }
        return requirementStatuses;
    }

    /**
     * Purpose:
     * Maps requirements to the organization's rows, keeping their order or ordering
     * them by framework key first.
     *
     * Bigger picture:
     * Shared by the list and the single row, so both load the state in one batch through
     * {@link #load}, the frameworks in one query through
     * {@link ComplianceFrameworkRepository#findByIdInOrderByKeyAsc} and the deciders in
     * one call through {@link #loadDeciders}, then map each row with
     * {@link ComplianceFrameworkMapper#toRequirementListResponse}, passing whether the
     * requirement applies as {@link #isApplicable} decides it.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-07
     * @param organizationId the organization of the request
     * @param requirements   the requirements, in the order the database returned
     * @param frameworkOrder the sort's order by framework, applied as framework key order, or null to keep the
     *                       given order
     * @return one row per requirement, in display order
     */
    private List<ComplianceRequirementListResponse> buildRequirementList(UUID organizationId,
                                                           List<ComplianceRequirement> requirements,
                                                           Sort.Order frameworkOrder) {
        List<ComplianceRequirementListResponse> rows = new ArrayList<>();
        // Nothing matched the filters, so there is no state to load and the table shows no rows.
        if (requirements.isEmpty()) {
            return rows;
        }
        ComplianceRequirementApplicabilityAndLinksInternal state = load(organizationId, requirements);

        // 1. Read the frameworks of the requirements, ordered by key
        Set<UUID> frameworkIds = new HashSet<>();
        // Collect the framework IDs, so one query reads every framework of the list instead of one per row; the set
        // keeps each framework once although many requirements share it.
        for (ComplianceRequirement requirement : requirements) {
            frameworkIds.add(requirement.getFrameworkId());
        }
        List<ComplianceFramework> frameworks = frameworkRepository.findByIdInOrderByKeyAsc(frameworkIds);
        Map<UUID, String> frameworkKeys = new HashMap<>();
        // Goal: every row shows its framework key. We file each key under its framework ID for lookup without a query.
        for (ComplianceFramework framework : frameworks) {
            frameworkKeys.put(framework.getId(), framework.getKey());
        }

        // 2. Order by framework key when the sort asks for it
        List<ComplianceRequirement> ordered = requirements;
        // The default list order starts with the framework; the database grouped by framework ID, so we order by key.
        if (frameworkOrder != null) {
            ordered = orderByFrameworkKey(requirements, frameworks, frameworkOrder.getDirection());
        }

        // 3. Read the members who decided last
        Map<UUID, User> deciders = loadDeciders(state);

        // Goal: each Statement of Applicability row shows applicability, status and linked controls together.
        // We walk the requirements in display order and build each row from the data loaded above.
        for (ComplianceRequirement requirement : ordered) {
            UUID requirementId = requirement.getId();
            ComplianceApplicability applicability = state.applicabilityOf(requirementId);
            User updatedBy = null;
            // Only a decided requirement has a last editor; a deleted editor's ID is null and finds no user.
            if (applicability != null && applicability.getUpdatedById() != null) {
                updatedBy = deciders.get(applicability.getUpdatedById());
            }
            rows.add(frameworkMapper.toRequirementListResponse(requirement, frameworkKeys.get(requirement.getFrameworkId()),
                    applicability, updatedBy, isApplicable(applicability),
                    deriveRequirementStatus(state, requirementId), state.linksOf(requirementId)));
        }
        return rows;
    }

    /**
     * Purpose:
     * Orders requirements by the key of their framework, keeping their given order
     * within each framework.
     *
     * Bigger picture:
     * Turns the database order by framework ID into an order by framework key, which
     * the database cannot sort by since a requirement holds only the ID. The
     * requirements arrive in database order, natural code order within a framework by
     * default, so grouping them by framework in key order gives the document order of
     * each framework (A.5.2 before A.5.10), one framework after the other.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-07
     * @param requirements the requirements, in database order
     * @param frameworks   their frameworks, ordered by key ascending
     * @param direction    the direction of the order by framework
     * @return the same requirements, grouped by framework in key order
     */
    private List<ComplianceRequirement> orderByFrameworkKey(List<ComplianceRequirement> requirements,
                                                            List<ComplianceFramework> frameworks,
                                                            Sort.Direction direction) {
        Map<UUID, List<ComplianceRequirement>> byFramework = new HashMap<>();
        // Goal: rows of one framework stay together. We file each requirement under its framework, appending, so the
        // database order within a framework is kept.
        for (ComplianceRequirement requirement : requirements) {
            List<ComplianceRequirement> frameworkRequirements = byFramework.get(requirement.getFrameworkId());
            // The first requirement of a framework we meet has no list yet, so we start one and file it in the map.
            if (frameworkRequirements == null) {
                frameworkRequirements = new ArrayList<>();
                byFramework.put(requirement.getFrameworkId(), frameworkRequirements);
            }
            frameworkRequirements.add(requirement);
        }

        List<ComplianceFramework> frameworkOrder = new ArrayList<>(frameworks);
        // The frameworks arrive in ascending key order; a descending sort walks them from the last key instead.
        if (direction.isDescending()) {
            Collections.reverse(frameworkOrder);
        }

        List<ComplianceRequirement> ordered = new ArrayList<>();
        // Goal: the list reads one framework after the other in key order. We append each framework's requirements.
        for (ComplianceFramework framework : frameworkOrder) {
            List<ComplianceRequirement> frameworkRequirements = byFramework.get(framework.getId());
            // Every framework read here belongs to a listed requirement; the check only guards against a null group.
            if (frameworkRequirements == null) {
                // Skip it: there is no requirement of this framework to show.
                continue;
            }
            ordered.addAll(frameworkRequirements);
        }
        return ordered;
    }

    /**
     * Purpose:
     * Reads the members named as last editor by the loaded applicability rows, keyed by user ID.
     *
     * Bigger picture:
     * An applicability row holds only the ID of its last editor, so the names on the
     * rows come from the identity domain through
     * {@link UserQueryService#getUserEntitiesByIds}, in one call for the whole list.
     * A deleted member's ID is null in the row and is not looked up.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-07
     * @param state the loaded applicability rows
     * @return the members by ID, empty when no row names one
     */
    private Map<UUID, User> loadDeciders(ComplianceRequirementApplicabilityAndLinksInternal state) {
        Map<UUID, User> deciders = new HashMap<>();
        Set<UUID> userIds = new HashSet<>();
        // Goal: each decided row shows who decided last. We collect the editor IDs once each, so one call reads all.
        for (ComplianceApplicability row : state.applicabilities().values()) {
            // A row whose editor was deleted has no ID to look up, so only a set ID is collected.
            if (row.getUpdatedById() != null) {
                userIds.add(row.getUpdatedById());
            }
        }
        // No row names an editor, so there is nobody to read and the call is skipped.
        if (userIds.isEmpty()) {
            return deciders;
        }
        // Goal: a row finds its editor by ID without another query. We file each user under its ID.
        for (User user : userQueryService.getUserEntitiesByIds(new ArrayList<>(userIds))) {
            deciders.put(user.getId(), user);
        }
        return deciders;
    }

    /**
     * Purpose:
     * Tells whether a requirement applies to the organization, given its applicability row or null.
     *
     * Bigger picture:
     * Every requirement of a framework applies until the organization records otherwise
     * (ISO/IEC 27001 6.1.3 asks for a justification of each exclusion, not of each
     * inclusion), so a missing row counts as applicable and a row gives its own decision.
     * One place for that rule keeps the row's applicable flag
     * ({@link ComplianceFrameworkMapper#toRequirementListResponse}) and the derived status
     * ({@link #deriveRequirementStatus}) in agreement.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-07
     * @param applicability the organization's {@link ComplianceApplicability} row for the requirement, or null
     * @return true when there is no row or the row says applicable
     */
    private static boolean isApplicable(ComplianceApplicability applicability) {
        // No row means the organization never decided, and a requirement applies until it is excluded.
        if (applicability == null) {
            return true;
        }
        return applicability.isApplicable();
    }

    /**
     * Purpose:
     * Derives the status of one requirement from the organization's applicability
     * row and the outcomes of its linked controls.
     *
     * Bigger picture:
     * A requirement without an applicability row applies, decided by {@link #isApplicable}.
     * The rules themselves live in {@link ComplianceReadinessCalculator}.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-07
     * @param state         the loaded applicability rows and links
     * @param requirementId the requirement
     * @return the derived status
     */
    private ComplianceRequirementStatus deriveRequirementStatus(ComplianceRequirementApplicabilityAndLinksInternal state,
                                                 UUID requirementId) {
        boolean applicable = isApplicable(state.applicabilityOf(requirementId));

        List<ComplianceControlOutcome> outcomes = new ArrayList<>();
        // A requirement is met through its linked controls, so we collect the outcome of each one for the status rules.
        for (ComplianceRequirementControlLinkProjection link : state.linksOf(requirementId)) {
            outcomes.add(link.getOutcome());
        }
        return readinessCalculator.status(applicable, outcomes);
    }

    /**
     * Purpose:
     * Loads the organization's applicability rows and control links of a set of
     * requirements in two queries.
     *
     * Bigger picture:
     * Keeps the number of queries of a list fixed whatever its size, and reads only
     * the organization's rows, so another organization's decisions never show. The
     * queries are {@link ComplianceApplicabilityRepository#findRows} and
     * {@link ComplianceControlRepository#findRequirementLinks}.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-07
     * @param organizationId the organization of the request
     * @param requirements   the requirements
     * @return the state keyed by requirement ID, empty when there are no requirements
     */
    private ComplianceRequirementApplicabilityAndLinksInternal load(UUID organizationId,
                                                                    Collection<ComplianceRequirement> requirements) {
        Map<UUID, ComplianceApplicability> applicabilities = new HashMap<>();
        Map<UUID, List<ComplianceRequirementControlLinkProjection>> links = new HashMap<>();
        // An IN query with no IDs is pointless, so an empty input gets an empty state without touching the database.
        if (requirements.isEmpty()) {
            return new ComplianceRequirementApplicabilityAndLinksInternal(applicabilities, links);
        }

        List<UUID> ids = new ArrayList<>();
        // Collect the requirement IDs, so the two queries below read the whole list at once instead of once per row.
        for (ComplianceRequirement requirement : requirements) {
            ids.add(requirement.getId());
        }

        // File each applicability row under its requirement, so a row is found by ID without another query.
        for (ComplianceApplicability row : applicabilityRepository.findRows(organizationId, ids)) {
            applicabilities.put(row.getRequirementId(), row);
        }

        // Goal: each row lists its linked controls (KCTL-1, KCTL-2...) and the status reads their outcomes. We file
        // each link under its requirement; the query orders by control number, and appending keeps that order.
        for (ComplianceRequirementControlLinkProjection link : controlRepository.findRequirementLinks(organizationId, ids)) {
            List<ComplianceRequirementControlLinkProjection> requirementLinks = links.get(link.getRequirementId());
            // The first link of a requirement we meet has no list yet, so we start one and file it in the map.
            if (requirementLinks == null) {
                requirementLinks = new ArrayList<>();
                links.put(link.getRequirementId(), requirementLinks);
            }
            requirementLinks.add(link);
        }
        return new ComplianceRequirementApplicabilityAndLinksInternal(applicabilities, links);
    }
}
