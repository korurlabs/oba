package com.korur.oba.apps.kazan.runbook.service.impl;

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
import static com.korur.oba.apps.kazan.runbook.constant.service.RunbookServiceLogConstant.*;

import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceAssetSummaryResponse;
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceRequirementControlResponse;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceAsset;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceControl;
import com.korur.oba.apps.kazan.compliance.service.ComplianceAssetQueryService;
import com.korur.oba.apps.kazan.compliance.service.ComplianceControlQueryService;
import com.korur.oba.apps.kazan.runbook.dto.request.RunbookQueryRequest;
import com.korur.oba.apps.kazan.runbook.dto.response.RunbookDetailResponse;
import com.korur.oba.apps.kazan.runbook.dto.response.RunbookListResponse;
import com.korur.oba.apps.kazan.runbook.entity.Runbook;
import com.korur.oba.apps.kazan.runbook.mapper.RunbookMapper;
import com.korur.oba.apps.kazan.runbook.repository.RunbookRepository;
import com.korur.oba.apps.kazan.runbook.service.RunbookQueryService;
import com.korur.oba.apps.kazan.runbook.specification.RunbookSpecification;
import com.korur.oba.apps.kazan.runbook.validator.RunbookValidator;
import com.korur.oba.dojo.dto.SortResolver;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.identity.service.UserQueryService;

/**
 * Purpose:
 * Reads the runbooks of an organization: the list, one detail, and the keys other domains show.
 *
 * Bigger picture:
 * Read-only transactions. Depends on no service of another domain except the user lookup and the compliance control
 * and asset reads, none of which reads runbooks, so the vulnerability, ticket and playbook services can depend on it
 * without a cycle.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-08
 * @updated 2026-12-17
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class RunbookQueryServiceImpl implements RunbookQueryService {

    // Tags every log line of this service with its class.
    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(RunbookQueryServiceImpl.class);

    // Reads the organization's runbooks.
    private final RunbookRepository runbookRepository;

    // Builds the list rows and the detail.
    private final RunbookMapper runbookMapper;

    // Refuses a single read of a runbook the organization does not have, with one 404.
    private final RunbookValidator runbookValidator;

    // Loads the last editor of a runbook for its detail.
    private final UserQueryService userQueryService;

    // Reads the summaries of the controls a runbook implements, never the compliance repository.
    private final ComplianceControlQueryService controlQueryService;

    // Reads the summaries of the assets a runbook acts on, never the compliance repository.
    private final ComplianceAssetQueryService assetQueryService;

    // Turns the sortBy and direction of the request into a Spring sort.
    private final SortResolver sortResolver;

    // Records each read, so a slow or surprising answer can be traced to its request.
    private final LoggingService loggingService;

    @Override
    public List<RunbookListResponse> listRunbooks(UUID organizationId,
                                                  RunbookQueryRequest query) {
        // Record which organization asks for its runbooks.
        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, RUNBOOKS_LISTING, organizationId);
        // Read the organization's runbooks that match the filters, in the order asked for.
        List<Runbook> matchingRunbooks = runbookRepository.findAll(
                RunbookSpecification.filterBy(organizationId, query), sortResolver.toSort(query));
        // Describe every runbook with its step count, in the same order.
        List<RunbookListResponse> runbookList = buildRunbookList(matchingRunbooks);
        // Record how many runbooks the list shows.
        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, RUNBOOKS_LISTED, organizationId, runbookList.size());
        return runbookList;
    }

    @Override
    public RunbookDetailResponse getRunbook(UUID organizationId, UUID runbookId) {
        // Record which runbook is asked for and where.
        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, RUNBOOK_READING, runbookId, organizationId);
        // Load the live runbook of this organization; a deleted or foreign runbook is answered as missing.
        Runbook runbook = runbookValidator.ensureRunbookExists(organizationId, runbookId);
        // Answer with the same detail a write of the runbook returns.
        RunbookDetailResponse runbookDetail = toDetailResponse(runbook);
        // Record that the runbook was read.
        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, RUNBOOK_READ, runbookId, organizationId);
        return runbookDetail;
    }

    @Override
    public RunbookDetailResponse toDetailResponse(Runbook runbook) {
        // Record which runbook's detail is built.
        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, RUNBOOK_DETAIL_BUILDING, runbook.getId(),
                runbook.getOrganizationId());
        // Load the member who last saved the runbook; a deleted member leaves no name.
        User lastEditor = findLastEditor(runbook);
        // Describe the controls the runbook implements with their key and name, by control number.
        List<ComplianceRequirementControlResponse> controls = buildControls(runbook);
        // Describe the assets the runbook acts on with their key and name, by asset number.
        List<ComplianceAssetSummaryResponse> assets = buildAssets(runbook);
        // Put the detail together with the editor's name and the links.
        RunbookDetailResponse runbookDetail = runbookMapper.toDetailResponse(runbook, lastEditor, controls, assets);
        // Record how many steps and links the detail shows.
        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, RUNBOOK_DETAIL_BUILT, runbook.getId(),
                runbook.getOrganizationId(), runbookDetail.steps().size(), controls.size(), assets.size());
        return runbookDetail;
    }

    @Override
    public Runbook getEntityById(UUID organizationId, UUID runbookId) {
        // Record which runbook another feature asks for and where.
        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, RUNBOOK_READING, runbookId, organizationId);
        // Load the live runbook of this organization; a deleted or foreign runbook is answered as missing.
        Runbook runbook = runbookValidator.ensureRunbookExists(organizationId, runbookId);
        // Record that the runbook was read.
        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, RUNBOOK_READ, runbookId, organizationId);
        return runbook;
    }

    @Override
    public Map<UUID, String> getKeysByIds(UUID organizationId, Collection<UUID> runbookIds) {
        // Record for how many runbooks another domain asks the keys.
        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, RUNBOOK_KEYS_READING, organizationId, runbookIds.size());
        // Read the live runbooks of the organization among the IDs and note each one's key.
        Map<UUID, String> keyOfEachRunbook = findKeyOfEachRunbook(organizationId, runbookIds);
        // Record how many of them are live runbooks of the organization.
        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, RUNBOOK_KEYS_READ, organizationId,
                keyOfEachRunbook.size());
        return keyOfEachRunbook;
    }

    @Override
    public Map<UUID, Runbook> getEntitiesByIds(UUID organizationId, Collection<UUID> runbookIds) {
        // Record for how many runbooks another domain asks.
        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, RUNBOOKS_BY_IDS_READING, organizationId,
                runbookIds.size());
        // Read the live runbooks of the organization among the IDs in one query and note each under its ID.
        Map<UUID, Runbook> runbooksById = indexLiveRunbooks(organizationId, runbookIds);
        // Record how many of them are live runbooks of the organization.
        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, RUNBOOKS_BY_IDS_READ, organizationId,
                runbooksById.size());
        return runbooksById;
    }

    @Override
    public List<UUID> listAssetIdsByRunbookIds(UUID organizationId, Collection<UUID> runbookIds) {
        // Record for how many runbooks another domain asks the assets.
        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, RUNBOOK_ASSETS_READING, organizationId, runbookIds.size());
        // Read the distinct assets of the live runbooks of the organization among the IDs in one query.
        List<UUID> assetIds = findAssetsOfRunbooks(organizationId, runbookIds);
        // Record how many distinct assets the runbooks act on.
        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, RUNBOOK_ASSETS_READ, organizationId, assetIds.size());
        return assetIds;
    }

    private List<RunbookListResponse> buildRunbookList(List<Runbook> runbooks) {
        List<RunbookListResponse> runbookList = new ArrayList<>();
        // Describe every runbook in the order of the query, with how many steps it has.
        for (Runbook runbook : runbooks) {
            runbookList.add(runbookMapper.toListResponse(runbook, runbook.getSteps().size()));
        }
        return runbookList;
    }

    private List<ComplianceRequirementControlResponse> buildControls(Runbook runbook) {
        List<UUID> controlIds = new ArrayList<>();
        for (ComplianceControl control : runbook.getControls()) {
            controlIds.add(control.getId());
        }
        // The compliance domain reads every summary in one query, by control number, and leaves out a control of
        // another organization, so a link can never show one.
        return new ArrayList<>(controlQueryService.getSummariesByIds(runbook.getOrganizationId(), controlIds).values());
    }

    private List<ComplianceAssetSummaryResponse> buildAssets(Runbook runbook) {
        List<UUID> assetIds = new ArrayList<>();
        for (ComplianceAsset asset : runbook.getAssets()) {
            assetIds.add(asset.getId());
        }
        // The compliance domain reads every summary in one query, by asset number, and leaves out an asset of
        // another organization, so a link can never show one.
        return new ArrayList<>(assetQueryService.getAssetSummariesByIds(runbook.getOrganizationId(), assetIds)
                .values());
    }

    private List<UUID> findAssetsOfRunbooks(UUID organizationId, Collection<UUID> runbookIds) {
        // Without runbooks there are no assets to read, so no query runs.
        if (runbookIds.isEmpty()) {
            return new ArrayList<>();
        }
        return runbookRepository.findAssetIdsByRunbookIds(organizationId, runbookIds);
    }

    private User findLastEditor(Runbook runbook) {
        UUID editorId = runbook.getUpdatedById();
        // A deleted member leaves a null ID behind, so there is nobody to load and the detail shows no name.
        if (editorId == null) {
            return null;
        }
        List<UUID> editors = new ArrayList<>();
        editors.add(editorId);
        // A user the identity domain no longer finds is absent from the answer, so the detail then shows no name.
        for (User user : userQueryService.getUserEntitiesByIds(editors)) {
            if (editorId.equals(user.getId())) {
                return user;
            }
        }
        return null;
    }

    private Map<UUID, String> findKeyOfEachRunbook(UUID organizationId, Collection<UUID> runbookIds) {
        Map<UUID, String> keyOfEachRunbook = new HashMap<>();
        // Note the key of every live runbook of the organization; foreign and deleted ones stay out.
        for (Runbook runbook : findLiveRunbooks(organizationId, runbookIds)) {
            keyOfEachRunbook.put(runbook.getId(), runbook.getKey());
        }
        return keyOfEachRunbook;
    }

    private Map<UUID, Runbook> indexLiveRunbooks(UUID organizationId, Collection<UUID> runbookIds) {
        Map<UUID, Runbook> runbooksById = new HashMap<>();
        // Note every live runbook of the organization under its ID; foreign and deleted ones stay out.
        for (Runbook runbook : findLiveRunbooks(organizationId, runbookIds)) {
            runbooksById.put(runbook.getId(), runbook);
        }
        return runbooksById;
    }

    private List<Runbook> findLiveRunbooks(UUID organizationId, Collection<UUID> runbookIds) {
        Set<UUID> wanted = new LinkedHashSet<>();
        // A null entry names no runbook, so only real IDs are looked up.
        for (UUID runbookId : runbookIds) {
            if (runbookId != null) {
                wanted.add(runbookId);
            }
        }
        // Without IDs there is nothing to look up, so no query runs.
        if (wanted.isEmpty()) {
            return List.of();
        }
        return runbookRepository.findByOrganizationIdAndIdIn(organizationId, wanted);
    }
}
