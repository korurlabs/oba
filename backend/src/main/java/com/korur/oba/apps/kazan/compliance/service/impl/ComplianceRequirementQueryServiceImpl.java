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
import java.util.List;
import java.util.Map;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.dto.projection.ComplianceRequirementControlLinkProjection;
import com.korur.oba.apps.kazan.compliance.dto.request.ComplianceRequirementQueryRequest;
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceRequirementResponse;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceApplicability;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceRequirement;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceControlOutcome;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceRequirementStatus;
import com.korur.oba.apps.kazan.compliance.helper.ComplianceReadinessCalculator;
import com.korur.oba.apps.kazan.compliance.mapper.ComplianceFrameworkMapper;
import com.korur.oba.apps.kazan.compliance.repository.ComplianceApplicabilityRepository;
import com.korur.oba.apps.kazan.compliance.repository.ComplianceControlRepository;
import com.korur.oba.apps.kazan.compliance.repository.ComplianceRequirementRepository;
import com.korur.oba.apps.kazan.compliance.service.ComplianceRequirementQueryService;
import com.korur.oba.apps.kazan.compliance.specification.ComplianceRequirementSpecification;
import com.korur.oba.dojo.dto.SortResolver;

/**
 * Purpose:
 * Implements {@link ComplianceRequirementQueryService}: builds the organization's
 * Statement of Applicability rows and derives their status.
 *
 * Bigger picture:
 * A list takes a fixed number of queries whatever its size: the requirements
 * (Specification), the organization's applicability rows of those requirements, its
 * links joined with its controls, and the members who decided. No query runs per
 * row. Only the organization's applicability rows and links are read, so another
 * organization's decisions never show. The status rules live in
 * {@link ComplianceReadinessCalculator#status}, shared with the framework readiness of
 * {@link com.korur.oba.apps.kazan.compliance.service.ComplianceFrameworkQueryService}.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-06
 * @updated 2026-12-06
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class ComplianceRequirementQueryServiceImpl implements ComplianceRequirementQueryService {

    // Reads the requirements that match the filters.
    private final ComplianceRequirementRepository requirementRepository;

    // Reads the organization's applicability rows of the listed requirements.
    private final ComplianceApplicabilityRepository applicabilityRepository;

    // Reads the organization's control links of the listed requirements, with outcomes.
    private final ComplianceControlRepository controlRepository;

    // Maps a requirement with its state to the row.
    private final ComplianceFrameworkMapper frameworkMapper;

    // Applies the status rules to an applicability and the linked outcomes.
    private final ComplianceReadinessCalculator readinessCalculator;

    // Turns the request's sortBy and sortDirection into a whitelisted sort.
    private final SortResolver sortResolver;

    /**
     * Purpose:
     * Holds the organization's applicability rows and links of a set of requirements,
     * each keyed by requirement ID.
     *
     * Bigger picture:
     * Loaded once per list by {@link ComplianceRequirementQueryServiceImpl#load(UUID, Collection)}, so building the rows
     * runs no query per requirement.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param applicabilities the organization's applicability row per requirement ID
     * @param links           the organization's control links per requirement ID
     */
    private record State(Map<UUID, ComplianceApplicability> applicabilities,
                         Map<UUID, List<ComplianceRequirementControlLinkProjection>> links) {

        /**
         * Purpose:
         * Returns the organization's applicability row of one requirement.
         *
         * Bigger picture:
         * A requirement without a row applies, which the caller ({@link #statusOf}) decides
     * from null; no row means the organization never changed the default.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-06
         * @updated 2026-12-06
         * @param requirementId the requirement
         * @return the row, or null when the organization never decided
         */
        ComplianceApplicability applicabilityOf(UUID requirementId) {
            return applicabilities.get(requirementId);
        }

        /**
         * Purpose:
         * Returns the organization's control links of one requirement.
         *
         * Bigger picture:
         * An unlinked requirement gets an empty list, so callers never check for null.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-06
         * @updated 2026-12-06
         * @param requirementId the requirement
         * @return the links in control number order, empty when none
         */
        List<ComplianceRequirementControlLinkProjection> linksOf(UUID requirementId) {
            List<ComplianceRequirementControlLinkProjection> requirementLinks = links.get(requirementId);
            // No control of the organization covers this requirement yet (a gap). An empty list lets the status say so.
            if (requirementLinks == null) {
                return List.of();
            }
            return requirementLinks;
        }
    }

    /**
     * Purpose:
     * Lists the requirements that match the filters as the organization's rows.
     *
     * Bigger picture:
     * Backs the Statement of Applicability table; the filters come from
     * {@link ComplianceRequirementSpecification#filterBy} and the sort from the request
     * through the whitelisting {@link SortResolver}. The rows are built by {@link #toRows}.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param organizationId the organization of the request
     * @param query          the optional framework, search and applicable filters and sort
     * @return the matching rows
     */
    @Override
    public List<ComplianceRequirementResponse> listRequirements(UUID organizationId,
                                                                ComplianceRequirementQueryRequest query) {
        List<ComplianceRequirement> requirements = requirementRepository.findAll(
                ComplianceRequirementSpecification.filterBy(organizationId, query), sortResolver.toSort(query));
        return toRows(organizationId, requirements);
    }

    /**
     * Purpose:
     * Builds the row of one requirement for the organization.
     *
     * Bigger picture:
     * Reuses the list path ({@link #toRows}), so a write such as
     * {@link com.korur.oba.apps.kazan.compliance.service.ComplianceApplicabilityService#setApplicability}
     * answers with exactly the row the list shows.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param organizationId the organization of the request
     * @param requirement    the requirement
     * @return the row
     */
    @Override
    public ComplianceRequirementResponse toRow(UUID organizationId, ComplianceRequirement requirement) {
        return toRows(organizationId, List.of(requirement)).getFirst();
    }

    /**
     * Purpose:
     * Derives the organization's status of each requirement.
     *
     * Bigger picture:
     * Lets the framework reads compute readiness from the same rules as the rows
     * ({@link #statusOf}), without mapping full responses. The state is loaded once by
     * {@link #load}.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param organizationId the organization of the request
     * @param requirements   the requirements
     * @return one status per requirement, in the same order
     */
    @Override
    public List<ComplianceRequirementStatus> deriveStatuses(UUID organizationId,
                                                            Collection<ComplianceRequirement> requirements) {
        State state = load(organizationId, requirements);
        List<ComplianceRequirementStatus> statuses = new ArrayList<>();
        // Goal: framework readiness counts implemented requirements. We derive each status in the input order,
        // because the caller pairs status i with requirement i.
        for (ComplianceRequirement requirement : requirements) {
            statuses.add(statusOf(state, requirement.getId()));
        }
        return statuses;
    }

    /**
     * Purpose:
     * Maps requirements to the organization's rows, keeping their order.
     *
     * Bigger picture:
     * Shared by the list and the single row, so both load the state in one batch through
     * {@link #load} and map each row with {@link ComplianceFrameworkMapper#toRequirementResponse}.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param organizationId the organization of the request
     * @param requirements   the requirements, in display order
     * @return one row per requirement, in the same order
     */
    private List<ComplianceRequirementResponse> toRows(UUID organizationId, List<ComplianceRequirement> requirements) {
        List<ComplianceRequirementResponse> rows = new ArrayList<>();
        // Nothing matched the filters, so there is no state to load and the table shows no rows.
        if (requirements.isEmpty()) {
            return rows;
        }
        State state = load(organizationId, requirements);

        // Goal: each Statement of Applicability row shows applicability, status and linked controls together.
        // We walk the requirements in display order and build each row from the state loaded above.
        for (ComplianceRequirement requirement : requirements) {
            UUID requirementId = requirement.getId();
            rows.add(frameworkMapper.toRequirementResponse(requirement, state.applicabilityOf(requirementId),
                    statusOf(state, requirementId), state.linksOf(requirementId)));
        }
        return rows;
    }

    /**
     * Purpose:
     * Derives the status of one requirement from the organization's applicability
     * row and the outcomes of its linked controls.
     *
     * Bigger picture:
     * A requirement without an applicability row applies. The rules themselves live
     * in {@link ComplianceReadinessCalculator}.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param state         the loaded applicability rows and links
     * @param requirementId the requirement
     * @return the derived status
     */
    private ComplianceRequirementStatus statusOf(State state, UUID requirementId) {
        ComplianceApplicability row = state.applicabilityOf(requirementId);
        // No row means the organization never decided, and a requirement applies by default.
        boolean applicable = row == null || row.isApplicable();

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
     * @updated 2026-12-06
     * @param organizationId the organization of the request
     * @param requirements   the requirements
     * @return the state keyed by requirement ID, empty when there are no requirements
     */
    private State load(UUID organizationId, Collection<ComplianceRequirement> requirements) {
        Map<UUID, ComplianceApplicability> applicabilities = new HashMap<>();
        Map<UUID, List<ComplianceRequirementControlLinkProjection>> links = new HashMap<>();
        // An IN query with no IDs is pointless, so an empty input gets an empty state without touching the database.
        if (requirements.isEmpty()) {
            return new State(applicabilities, links);
        }

        List<UUID> ids = new ArrayList<>();
        // Collect the requirement IDs, so the two queries below read the whole list at once instead of once per row.
        for (ComplianceRequirement requirement : requirements) {
            ids.add(requirement.getId());
        }

        // File each applicability row under its requirement, so a row is found by ID without another query.
        for (ComplianceApplicability row : applicabilityRepository.findRows(organizationId, ids)) {
            applicabilities.put(row.getRequirement().getId(), row);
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
        return new State(applicabilities, links);
    }
}
