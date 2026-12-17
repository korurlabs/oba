package com.korur.oba.apps.kazan.playbook.service.impl;

// 1. Framework-level
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

// 4. Internal
import static com.korur.oba.apps.kazan.playbook.constant.service.PlaybookServiceLogConstant.*;

import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceAssetSummaryResponse;
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceRequirementControlResponse;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceControl;
import com.korur.oba.apps.kazan.compliance.service.ComplianceAssetQueryService;
import com.korur.oba.apps.kazan.compliance.service.ComplianceControlQueryService;
import com.korur.oba.apps.kazan.playbook.dto.request.PlaybookQueryRequest;
import com.korur.oba.apps.kazan.playbook.dto.response.PlaybookDetailResponse;
import com.korur.oba.apps.kazan.playbook.dto.response.PlaybookListResponse;
import com.korur.oba.apps.kazan.playbook.dto.response.PlaybookRunbookResponse;
import com.korur.oba.apps.kazan.playbook.entity.Playbook;
import com.korur.oba.apps.kazan.playbook.mapper.PlaybookMapper;
import com.korur.oba.apps.kazan.playbook.repository.PlaybookRepository;
import com.korur.oba.apps.kazan.playbook.service.PlaybookQueryService;
import com.korur.oba.apps.kazan.playbook.specification.PlaybookSpecification;
import com.korur.oba.apps.kazan.playbook.validator.PlaybookValidator;
import com.korur.oba.apps.kazan.runbook.entity.Runbook;
import com.korur.oba.apps.kazan.runbook.service.RunbookQueryService;
import com.korur.oba.dojo.dto.SortResolver;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.identity.service.UserQueryService;

/**
 * Purpose:
 * Reads the playbooks of an organization: the list, one detail, the keys other domains show and the playbooks that
 * use a runbook.
 *
 * Bigger picture:
 * Read-only transactions. Reads runbooks through the playbook's runbook set and the runbook query service, and
 * depends on no command service, so the runbook command service can ask it which playbooks use a runbook without a
 * cycle. A playbook links no asset itself: the detail shows the assets of its runbooks, so the two never disagree.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-09
 * @updated 2026-12-17
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class PlaybookQueryServiceImpl implements PlaybookQueryService {

    // Tags every log line of this service with its class.
    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(PlaybookQueryServiceImpl.class);

    // Reads the organization's playbooks.
    private final PlaybookRepository playbookRepository;

    // Builds the list rows, the runbook responses and the detail.
    private final PlaybookMapper playbookMapper;

    // Refuses a single read of a playbook the organization does not have, with one 404.
    private final PlaybookValidator playbookValidator;

    // Loads the last editor of a playbook for its detail.
    private final UserQueryService userQueryService;

    // Reads the assets the playbook's runbooks act on, never the runbook repository.
    private final RunbookQueryService runbookQueryService;

    // Reads the summaries of the controls a playbook implements, never the compliance repository.
    private final ComplianceControlQueryService controlQueryService;

    // Reads the summaries of the assets of a playbook's runbooks, never the compliance repository.
    private final ComplianceAssetQueryService assetQueryService;

    // Turns the sortBy and direction of the request into a Spring sort.
    private final SortResolver sortResolver;

    // Records each read, so a slow or surprising answer can be traced to its request.
    private final LoggingService loggingService;

    @Override
    public List<PlaybookListResponse> listPlaybooks(UUID organizationId, PlaybookQueryRequest query) {
        // Record which organization asks for its playbooks.
        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, PLAYBOOKS_LISTING, organizationId);
        // Read the organization's playbooks that match the filters, in the order asked for.
        List<Playbook> matchingPlaybooks = playbookRepository.findAll(
                PlaybookSpecification.filterBy(organizationId, query), sortResolver.toSort(query));
        // Describe every playbook with its runbook count, in the same order.
        List<PlaybookListResponse> playbookList = buildPlaybookList(matchingPlaybooks);
        // Record how many playbooks the list shows.
        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, PLAYBOOKS_LISTED, organizationId, playbookList.size());
        return playbookList;
    }

    @Override
    public PlaybookDetailResponse getPlaybook(UUID organizationId, UUID playbookId) {
        // Record which playbook is asked for and where.
        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, PLAYBOOK_READING, playbookId, organizationId);
        // Load the live playbook of this organization; a deleted or foreign playbook is answered as missing.
        Playbook playbook = playbookValidator.ensurePlaybookExists(organizationId, playbookId);
        // Answer with the same detail a write of the playbook returns.
        PlaybookDetailResponse playbookDetail = toDetailResponse(playbook);
        // Record that the playbook was read.
        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, PLAYBOOK_READ, playbookId, organizationId);
        return playbookDetail;
    }

    @Override
    public PlaybookDetailResponse toDetailResponse(Playbook playbook) {
        // Record which playbook's detail is built.
        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, PLAYBOOK_DETAIL_BUILDING, playbook.getId(),
                playbook.getOrganizationId());
        // Describe every runbook with its key and title, by runbook number.
        List<PlaybookRunbookResponse> runbooks = buildRunbooks(playbook);
        // Load the member who last saved the playbook; a deleted member leaves no name.
        User lastEditor = findLastEditor(playbook);
        // Describe the controls the playbook implements with their key and name, by control number.
        List<ComplianceRequirementControlResponse> controls = buildControls(playbook);
        // Read in one query the distinct assets its live runbooks act on; the playbook links none itself.
        List<UUID> runbookAssetIds = runbookQueryService.listAssetIdsByRunbookIds(playbook.getOrganizationId(),
                collectRunbookIds(playbook));
        // Describe those assets with their key and name, by asset number.
        List<ComplianceAssetSummaryResponse> assets = new ArrayList<>(
                assetQueryService.getAssetSummariesByIds(playbook.getOrganizationId(), runbookAssetIds).values());
        // Put the detail together with the runbooks, the links and the editor's name.
        PlaybookDetailResponse playbookDetail = playbookMapper.toDetailResponse(playbook, lastEditor, runbooks,
                controls, assets);
        // Record how many runbooks and links the detail shows.
        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, PLAYBOOK_DETAIL_BUILT, playbook.getId(),
                playbook.getOrganizationId(), runbooks.size(), controls.size(), assets.size());
        return playbookDetail;
    }

    @Override
    public Playbook getEntityById(UUID organizationId, UUID playbookId) {
        // Record which playbook another feature asks for and where.
        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, PLAYBOOK_READING, playbookId, organizationId);
        // Load the live playbook of this organization; a deleted or foreign playbook is answered as missing.
        Playbook playbook = playbookValidator.ensurePlaybookExists(organizationId, playbookId);
        // Record that the playbook was read.
        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, PLAYBOOK_READ, playbookId, organizationId);
        return playbook;
    }

    @Override
    public Map<UUID, String> getKeysByIds(UUID organizationId, Collection<UUID> playbookIds) {
        // Record for how many playbooks another domain asks the keys.
        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, PLAYBOOK_KEYS_READING, organizationId,
                playbookIds.size());
        // Read the live playbooks of the organization among the IDs and note each one's key.
        Map<UUID, String> keyOfEachPlaybook = findKeyOfEachPlaybook(organizationId, playbookIds);
        // Record how many of them are live playbooks of the organization.
        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, PLAYBOOK_KEYS_READ, organizationId,
                keyOfEachPlaybook.size());
        return keyOfEachPlaybook;
    }

    @Override
    public Map<UUID, Playbook> getEntitiesByIds(UUID organizationId, Collection<UUID> playbookIds) {
        // Record for how many playbooks another domain asks.
        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, PLAYBOOKS_BY_IDS_READING, organizationId,
                playbookIds.size());
        // Read the live playbooks of the organization among the IDs in one query and note each under its ID.
        Map<UUID, Playbook> playbooksById = indexLivePlaybooks(organizationId, playbookIds);
        // Record how many of them are live playbooks of the organization.
        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, PLAYBOOKS_BY_IDS_READ, organizationId,
                playbooksById.size());
        return playbooksById;
    }

    @Override
    public List<String> listKeysByRunbookId(UUID organizationId, UUID runbookId) {
        // Record which runbook the runbook domain asks about.
        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, PLAYBOOK_KEYS_BY_RUNBOOK_READING, runbookId,
                organizationId);
        // Read the keys of the live playbooks of the organization whose set holds the runbook.
        List<String> playbookKeys = playbookRepository.findKeysByOrganizationIdAndRunbookId(organizationId,
                runbookId);
        // Record how many playbooks use the runbook.
        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, PLAYBOOK_KEYS_BY_RUNBOOK_READ, runbookId,
                organizationId, playbookKeys.size());
        return playbookKeys;
    }

    private List<PlaybookListResponse> buildPlaybookList(List<Playbook> playbooks) {
        List<PlaybookListResponse> playbookList = new ArrayList<>();
        // Describe every playbook in the order of the query, with how many runbooks it combines.
        for (Playbook playbook : playbooks) {
            playbookList.add(playbookMapper.toListResponse(playbook, playbook.getRunbooks().size()));
        }
        return playbookList;
    }

    private List<PlaybookRunbookResponse> buildRunbooks(Playbook playbook) {
        // The set holds the live runbooks only: Hibernate leaves a runbook soft deleted behind the delete check out,
        // so no runbook read is needed. The playbook keeps no order, so the detail lists them by runbook number.
        List<Runbook> runbooksByNumber = new ArrayList<>(playbook.getRunbooks());
        runbooksByNumber.sort(Comparator.comparingInt(Runbook::getNumber));
        List<PlaybookRunbookResponse> runbooks = new ArrayList<>();
        for (Runbook runbook : runbooksByNumber) {
            runbooks.add(playbookMapper.toRunbookResponse(runbook));
        }
        return runbooks;
    }

    private List<ComplianceRequirementControlResponse> buildControls(Playbook playbook) {
        List<UUID> controlIds = new ArrayList<>();
        for (ComplianceControl control : playbook.getControls()) {
            controlIds.add(control.getId());
        }
        // The compliance domain reads every summary in one query, by control number, and leaves out a control of
        // another organization, so a link can never show one.
        return new ArrayList<>(controlQueryService.getSummariesByIds(playbook.getOrganizationId(), controlIds)
                .values());
    }

    private static List<UUID> collectRunbookIds(Playbook playbook) {
        List<UUID> runbookIds = new ArrayList<>();
        // The set holds the live runbooks only, so a runbook soft deleted behind the delete check adds no assets.
        for (Runbook runbook : playbook.getRunbooks()) {
            runbookIds.add(runbook.getId());
        }
        return runbookIds;
    }

    private User findLastEditor(Playbook playbook) {
        UUID editorId = playbook.getUpdatedById();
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

    private static Set<UUID> selectNamedPlaybooks(Collection<UUID> playbookIds) {
        Set<UUID> wanted = new LinkedHashSet<>();
        // A null entry names no playbook, so only real IDs are looked up.
        for (UUID playbookId : playbookIds) {
            if (playbookId != null) {
                wanted.add(playbookId);
            }
        }
        return wanted;
    }

    private Map<UUID, String> findKeyOfEachPlaybook(UUID organizationId, Collection<UUID> playbookIds) {
        Map<UUID, String> keyOfEachPlaybook = new HashMap<>();
        // Note the key of every live playbook of the organization; foreign and deleted ones stay out.
        for (Playbook playbook : findLivePlaybooks(organizationId, playbookIds)) {
            keyOfEachPlaybook.put(playbook.getId(), playbook.getKey());
        }
        return keyOfEachPlaybook;
    }

    private Map<UUID, Playbook> indexLivePlaybooks(UUID organizationId, Collection<UUID> playbookIds) {
        Map<UUID, Playbook> playbooksById = new HashMap<>();
        // Note every live playbook of the organization under its ID; foreign and deleted ones stay out.
        for (Playbook playbook : findLivePlaybooks(organizationId, playbookIds)) {
            playbooksById.put(playbook.getId(), playbook);
        }
        return playbooksById;
    }

    private List<Playbook> findLivePlaybooks(UUID organizationId, Collection<UUID> playbookIds) {
        Set<UUID> wanted = selectNamedPlaybooks(playbookIds);
        // Without IDs there is nothing to look up, so no query runs.
        if (wanted.isEmpty()) {
            return List.of();
        }
        return playbookRepository.findByOrganizationIdAndIdIn(organizationId, wanted);
    }
}
