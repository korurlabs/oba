package com.korur.oba.apps.kazan.compliance.service.impl;

// 1. Framework-level
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;

// 4. Internal
import static com.korur.oba.apps.kazan.compliance.constant.service.ComplianceControlServiceLogConstant.*;

import com.korur.oba.apps.kazan.compliance.dto.request.ComplianceControlQueryRequest;
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceControlDetailResponse;
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceControlListResponse;
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceRequirementControlResponse;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceAsset;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceControl;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceRequirement;
import com.korur.oba.apps.kazan.compliance.mapper.ComplianceControlMapper;
import com.korur.oba.apps.kazan.compliance.repository.ComplianceControlRepository;
import com.korur.oba.apps.kazan.compliance.service.ComplianceControlQueryService;
import com.korur.oba.apps.kazan.compliance.specification.ComplianceControlSpecification;
import com.korur.oba.apps.kazan.compliance.validator.ComplianceControlValidator;
import com.korur.oba.dojo.dto.SortResolver;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;

/**
 * Purpose:
 * Implements {@link ComplianceControlQueryService}: reads an organization's controls.
 *
 * Bigger picture:
 * All methods run within a read-only transaction and read only the controls of
 * the request's organization, through {@link ComplianceControlSpecification}, so one
 * organization never sees another's controls. The organization role is checked once
 * per request by the access interceptor
 * ({@link com.korur.oba.dojo.security.interceptor.RequiredUserAccessInterceptor}).
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-05
 * @updated 2026-12-09
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class ComplianceControlQueryServiceImpl implements ComplianceControlQueryService {

    // Tags every log line of this service with its class.
    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(ComplianceControlQueryServiceImpl.class);

    // Reads the controls that match the filters.
    private final ComplianceControlRepository controlRepository;

    // Maps the controls to the list rows and the single control to its detail.
    private final ComplianceControlMapper controlMapper;

    // Loads one control of the organization and answers a missing or foreign one with 404.
    private final ComplianceControlValidator controlValidator;

    // Turns the request's sortBy and sortDirection into a whitelisted sort.
    private final SortResolver sortResolver;

    // Records each read, so a slow or surprising answer can be traced to its request.
    private final LoggingService loggingService;

    /**
     * Purpose:
     * Lists the organization's controls that match the query, in the requested order.
     *
     * Bigger picture:
     * Backs the Controls page and the CLI control list. The filters come from
     * {@link ComplianceControlSpecification#filterBy}, which always scopes the query to
     * the organization, and the sort from the whitelisting {@link SortResolver}.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-05
     * @updated 2026-12-07
     * @param organizationId the organization of the request
     * @param query          the optional status and key filters, search and sort
     * @return the matching controls, as {@link ComplianceControlListResponse} rows
     */
    @Override
    public List<ComplianceControlListResponse> listControls(UUID organizationId, ComplianceControlQueryRequest query) {
        // Record which organization asks for its controls.
        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, CONTROLS_LISTING, organizationId);
        // Read the organization's controls that match the filters, in the requested order.
        List<ComplianceControl> matchingControls = controlRepository.findAll(
                ComplianceControlSpecification.filterBy(organizationId, query), sortResolver.toSort(query));
        // Turn each control into the row the list shows.
        List<ComplianceControlListResponse> controlList = controlMapper.toListResponses(matchingControls);
        // Record how many controls matched, to explain a list that looks too short.
        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, CONTROLS_LISTED, organizationId, controlList.size());
        return controlList;
    }

    /**
     * Purpose:
     * Reads one control of the organization with its version and requirement IDs.
     *
     * Bigger picture:
     * Backs GET /kazan/compliance/controls/{controlId}, which an edit screen calls before
     * it shows the form. {@link ComplianceControlValidator#ensureControlExists} scopes the
     * read to the organization, and {@link #toDetailResponse} shapes the answer.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-07
     * @param organizationId the organization of the request
     * @param controlId      the control
     * @return the control's {@link ComplianceControlDetailResponse}
     * @throws com.korur.oba.dojo.exception.internal.business.NotFoundException if the organization has
     *         no control with the ID
     */
    @Override
    public ComplianceControlDetailResponse getControl(UUID organizationId, UUID controlId) {
        // Record which control is asked for.
        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, CONTROL_READING, controlId, organizationId);
        // Load the control; a control of another organization reads as missing.
        ComplianceControl control = controlValidator.ensureControlExists(organizationId, controlId);
        // Answer with the same detail every write of a control returns.
        ComplianceControlDetailResponse controlDetail = toDetailResponse(control);
        // Record that the control was read.
        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, CONTROL_READ, controlId, organizationId);
        return controlDetail;
    }

    /**
     * Purpose:
     * Builds the detail of a control the caller already loaded and checked.
     *
     * Bigger picture:
     * The single place that shapes a {@link ComplianceControlDetailResponse}: {@link #getControl}
     * and every write of {@link ComplianceControlServiceImpl} answer through it.
     * {@link #listRequirementsInTheOrderTheDatabaseSorts} and {@link #listAssetsInTheOrderTheDatabaseSorts}
     * read the IDs from the control's own link sets inside the caller's transaction, and
     * {@link ComplianceControlMapper#toDetailResponse}
     * copies them with the fields.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-07
     * @param control the control, with its requirement and asset sets still loadable in this transaction
     * @return the control's {@link ComplianceControlDetailResponse}
     */
    @Override
    public ComplianceControlDetailResponse toDetailResponse(ComplianceControl control) {
        // Record which control's detail is built.
        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, CONTROL_DETAIL_BUILDING, control.getId(),
                control.getOrganizationId());
        // The edit screen compares the requirements in a stable order, so they are listed sorted.
        List<UUID> requirementsTheControlServes = listRequirementsInTheOrderTheDatabaseSorts(control);
        // The edit screen compares the assets the same way, so they are listed sorted too.
        List<UUID> assetsTheControlProtects = listAssetsInTheOrderTheDatabaseSorts(control);
        // Copy the control's fields with those requirements and assets into the detail.
        ComplianceControlDetailResponse controlDetail = controlMapper.toDetailResponse(control,
                requirementsTheControlServes, assetsTheControlProtects);
        // Record how many requirements and assets the control is linked to.
        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, CONTROL_DETAIL_BUILT, control.getId(),
                control.getOrganizationId(), requirementsTheControlServes.size(), assetsTheControlProtects.size());
        return controlDetail;
    }

    /**
     * Purpose:
     * Reads the controls of the organization among the given IDs, by control number.
     *
     * Bigger picture:
     * The ticket domain checks and links the controls of a DRILL ticket through this method. A control of
     * another organization is left out by the query.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @param organizationId the organization of the request
     * @param ids            the control IDs
     * @return the controls of the organization found, by number
     */
    @Override
    public List<ComplianceControl> getEntitiesByIds(UUID organizationId, Collection<UUID> ids) {
        // Record for how many controls another domain asks.
        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, CONTROLS_BY_IDS_READING, organizationId, ids.size());
        // Read the controls of this organization among the IDs, by number.
        List<ComplianceControl> controlsOfTheOrganization = findControlsOfTheOrganization(organizationId, ids);
        // Record how many of them are controls of the organization.
        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, CONTROLS_BY_IDS_READ, organizationId,
                controlsOfTheOrganization.size());
        return controlsOfTheOrganization;
    }

    /**
     * Purpose:
     * Reads the summaries of the organization's controls among these IDs.
     *
     * Bigger picture:
     * Serves the ticket link write, which must prove that the control a ticket implements
     * belongs to the organization, and the ticket reads, which show the control of every
     * ticket on a page from one query.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-09
     * @updated 2026-12-09
     * @param organizationId the organization of the request
     * @param controlIds     the controls
     * @return the control summaries per control ID, by control number
     */
    @Override
    public Map<UUID, ComplianceRequirementControlResponse> getSummariesByIds(UUID organizationId,
                                                                             Collection<UUID> controlIds) {
        // Record how many controls another domain asks for and where.
        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, CONTROL_SUMMARIES_READING, organizationId,
                controlIds.size());
        // Read the controls of this organization among the IDs, each as a summary.
        Map<UUID, ComplianceRequirementControlResponse> summaryOfEachControl = findSummaryOfEachControl(
                organizationId, controlIds);
        // Record how many of them exist, so a refused link or a missing summary can be traced.
        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, CONTROL_SUMMARIES_READ, organizationId,
                summaryOfEachControl.size());
        return summaryOfEachControl;
    }

    /**
     * Purpose:
     * Reads the controls of the organization among the IDs, by number.
     *
     * Bigger picture:
     * Feeds {@link #getEntitiesByIds}; no IDs means no query.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @param organizationId the organization of the request
     * @param ids            the control IDs
     * @return the controls of the organization, by number
     */
    private List<ComplianceControl> findControlsOfTheOrganization(UUID organizationId, Collection<UUID> ids) {
        // No IDs means no controls to read.
        if (ids.isEmpty()) {
            return new ArrayList<>();
        }
        return controlRepository.findByOrganizationIdAndIdInOrderByNumberAsc(organizationId, new LinkedHashSet<>(ids));
    }

    /**
     * Purpose:
     * Reads the organization's controls among these IDs and files each, as a summary,
     * under its ID.
     *
     * Bigger picture:
     * An empty ID list answers without a query, since an IN clause needs at least one
     * value. The map keeps the control number order of the query.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-09
     * @updated 2026-12-09
     * @param organizationId the organization of the request
     * @param controlIds     the controls
     * @return the control summaries per control ID
     */
    private Map<UUID, ComplianceRequirementControlResponse> findSummaryOfEachControl(UUID organizationId,
                                                                                     Collection<UUID> controlIds) {
        Map<UUID, ComplianceRequirementControlResponse> summaryOfEachControl = new LinkedHashMap<>();
        // Without IDs there is nothing to look up, so no query runs.
        if (controlIds.isEmpty()) {
            return summaryOfEachControl;
        }
        // File every control of the organization under its ID; a foreign or deleted one is not found.
        for (ComplianceControl control : controlRepository.findByOrganizationIdAndIdInOrderByNumberAsc(
                organizationId, controlIds)) {
            summaryOfEachControl.put(control.getId(), controlMapper.toControlResponse(control));
        }
        return summaryOfEachControl;
    }

    /**
     * Purpose:
     * Lists the IDs of a control's linked requirements, sorted by their text form, for its
     * {@link ComplianceControlDetailResponse}.
     *
     * Bigger picture:
     * Fills {@link ComplianceControlDetailResponse#requirementIds()} through
     * {@link ComplianceControlMapper#toDetailResponse}, so the edit screen reads the links in the
     * order it will compare them, after a read and after every write. The text order is the order
     * PostgreSQL gives UUIDs (Java's {@link UUID#compareTo} compares signed numbers and
     * differs), so a client that sorts the same way sees an unchanged set as an unchanged
     * list. A missing set reads as no links, so the answer is never null and a client can
     * always send it back.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-07
     * @param control the control, with its requirement set still loadable in this transaction
     * @return the requirement IDs, sorted; empty when the control serves none
     */
    private static List<UUID> listRequirementsInTheOrderTheDatabaseSorts(ComplianceControl control) {
        List<UUID> requirementsTheControlServes = new ArrayList<>();
        // A control built without its link set serves no requirement, so the answer is an empty list, never null.
        if (control.getRequirements() == null) {
            return requirementsTheControlServes;
        }

        Map<String, UUID> requirementsByText = new TreeMap<>();
        // Goal: a stable order the edit screen can compare with what it sends back. We file each linked
        // requirement's ID under its text, and the tree map keeps the texts sorted.
        for (ComplianceRequirement requirement : control.getRequirements()) {
            requirementsByText.put(requirement.getId().toString(), requirement.getId());
        }
        requirementsTheControlServes.addAll(requirementsByText.values());
        return requirementsTheControlServes;
    }

    /**
     * Purpose:
     * Lists the IDs of the assets a control protects, sorted by their text form, for its
     * {@link ComplianceControlDetailResponse}.
     *
     * Bigger picture:
     * Fills {@link ComplianceControlDetailResponse#assetIds()} through
     * {@link ComplianceControlMapper#toDetailResponse}, the list an edit screen sends back as
     * {@link com.korur.oba.apps.kazan.compliance.dto.request.ComplianceControlUpdateRequest#assetIds()}.
     * It uses the same text order as {@link #listRequirementsInTheOrderTheDatabaseSorts}, the order
     * PostgreSQL gives UUIDs. A missing set reads as no links, so the answer is never null and a
     * client can always send it back.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-07
     * @param control the control, with its asset set still loadable in this transaction
     * @return the asset IDs, sorted; empty when the control protects none
     */
    private static List<UUID> listAssetsInTheOrderTheDatabaseSorts(ComplianceControl control) {
        List<UUID> assetsTheControlProtects = new ArrayList<>();
        // A control built without its asset set protects no asset, so the answer is an empty list, never null.
        if (control.getAssets() == null) {
            return assetsTheControlProtects;
        }

        Map<String, UUID> assetsByText = new TreeMap<>();
        // Goal: a stable order the edit screen can compare with what it sends back. We file each linked asset's ID
        // under its text, and the tree map keeps the texts sorted.
        for (ComplianceAsset asset : control.getAssets()) {
            assetsByText.put(asset.getId().toString(), asset.getId());
        }
        assetsTheControlProtects.addAll(assetsByText.values());
        return assetsTheControlProtects;
    }
}
