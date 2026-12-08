package com.korur.oba.apps.kazan.playbook.service.impl;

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
import static com.korur.oba.apps.kazan.playbook.constant.service.PlaybookServiceLogConstant.*;

import com.korur.oba.apps.kazan.playbook.dto.request.PlaybookQueryRequest;
import com.korur.oba.apps.kazan.playbook.dto.response.PlaybookDetailResponse;
import com.korur.oba.apps.kazan.playbook.dto.response.PlaybookListResponse;
import com.korur.oba.apps.kazan.playbook.entity.Playbook;
import com.korur.oba.apps.kazan.playbook.mapper.PlaybookMapper;
import com.korur.oba.apps.kazan.playbook.repository.PlaybookRepository;
import com.korur.oba.apps.kazan.playbook.service.PlaybookQueryService;
import com.korur.oba.apps.kazan.playbook.specification.PlaybookSpecification;
import com.korur.oba.apps.kazan.playbook.validator.PlaybookValidator;
import com.korur.oba.dojo.dto.SortResolver;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.identity.service.UserQueryService;

/**
 * Purpose:
 * Reads the playbooks of an organization: the list, one detail, and the keys other domains show.
 *
 * Bigger picture:
 * Read-only transactions. Depends on no service of another domain except the user lookup, so the vulnerability and
 * ticket services can depend on it without a cycle.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-08
 * @updated 2026-12-08
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class PlaybookQueryServiceImpl implements PlaybookQueryService {

    // Tags every log line of this service with its class.
    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(PlaybookQueryServiceImpl.class);

    // Reads the organization's playbooks.
    private final PlaybookRepository playbookRepository;

    // Builds the list rows and the detail.
    private final PlaybookMapper playbookMapper;

    // Refuses a single read of a playbook the organization does not have, with one 404.
    private final PlaybookValidator playbookValidator;

    // Loads the last editor of a playbook for its detail.
    private final UserQueryService userQueryService;

    // Turns the sortBy and direction of the request into a Spring sort.
    private final SortResolver sortResolver;

    // Records each read, so a slow or surprising answer can be traced to its request.
    private final LoggingService loggingService;

    @Override
    public List<PlaybookListResponse> listPlaybooks(UUID organizationId,
                                                    PlaybookQueryRequest query) {
        // Record which organization asks for its playbooks.
        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, PLAYBOOKS_LISTING, organizationId);
        // Read the organization's playbooks that match the filters, in the order asked for.
        List<Playbook> matchingPlaybooks = playbookRepository.findAll(
                PlaybookSpecification.filterBy(organizationId, query), sortResolver.toSort(query));
        // Describe every playbook with its step count, in the same order.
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
        // Load the member who last saved the playbook; a deleted member leaves no name.
        User lastEditor = findLastEditor(playbook);
        // Put the detail together with the editor's name.
        PlaybookDetailResponse playbookDetail = playbookMapper.toDetailResponse(playbook, lastEditor);
        // Record how many steps the detail shows.
        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, PLAYBOOK_DETAIL_BUILT, playbook.getId(),
                playbook.getOrganizationId(), playbookDetail.steps().size());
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
        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, PLAYBOOK_KEYS_READING, organizationId, playbookIds.size());
        // Read the live playbooks of the organization among the IDs and note each one's key.
        Map<UUID, String> keyOfEachPlaybook = findKeyOfEachPlaybook(organizationId, playbookIds);
        // Record how many of them are live playbooks of the organization.
        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, PLAYBOOK_KEYS_READ, organizationId,
                keyOfEachPlaybook.size());
        return keyOfEachPlaybook;
    }

    private List<PlaybookListResponse> buildPlaybookList(List<Playbook> playbooks) {
        List<PlaybookListResponse> playbookList = new ArrayList<>();
        // Describe every playbook in the order of the query, with how many steps it has.
        for (Playbook playbook : playbooks) {
            playbookList.add(playbookMapper.toListResponse(playbook, playbook.getSteps().size()));
        }
        return playbookList;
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

    private Map<UUID, String> findKeyOfEachPlaybook(UUID organizationId, Collection<UUID> playbookIds) {
        Set<UUID> wanted = new LinkedHashSet<>();
        // A null entry names no playbook, so only real IDs are looked up.
        for (UUID playbookId : playbookIds) {
            if (playbookId != null) {
                wanted.add(playbookId);
            }
        }
        Map<UUID, String> keyOfEachPlaybook = new HashMap<>();
        // Without IDs there is nothing to look up, so no query runs.
        if (wanted.isEmpty()) {
            return keyOfEachPlaybook;
        }
        // Note the key of every live playbook of the organization; foreign and deleted ones stay out.
        for (Playbook playbook : playbookRepository.findByOrganizationIdAndIdIn(organizationId, wanted)) {
            keyOfEachPlaybook.put(playbook.getId(), playbook.getKey());
        }
        return keyOfEachPlaybook;
    }
}
