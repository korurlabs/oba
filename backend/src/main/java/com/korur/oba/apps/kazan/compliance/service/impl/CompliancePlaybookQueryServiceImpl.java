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
import static com.korur.oba.apps.kazan.compliance.constant.service.CompliancePlaybookServiceLogConstant.*;

import com.korur.oba.apps.kazan.compliance.dto.request.CompliancePlaybookQueryRequest;
import com.korur.oba.apps.kazan.compliance.dto.response.CompliancePlaybookDetailResponse;
import com.korur.oba.apps.kazan.compliance.dto.response.CompliancePlaybookListResponse;
import com.korur.oba.apps.kazan.compliance.entity.CompliancePlaybook;
import com.korur.oba.apps.kazan.compliance.helper.ComplianceUserLookup;
import com.korur.oba.apps.kazan.compliance.mapper.CompliancePlaybookMapper;
import com.korur.oba.apps.kazan.compliance.repository.CompliancePlaybookRepository;
import com.korur.oba.apps.kazan.compliance.service.CompliancePlaybookQueryService;
import com.korur.oba.apps.kazan.compliance.specification.CompliancePlaybookSpecification;
import com.korur.oba.apps.kazan.compliance.validator.CompliancePlaybookValidator;
import com.korur.oba.dojo.dto.SortResolver;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.identity.entity.User;

/**
 * Purpose:
 * Reads the playbooks of an organization: the list, one detail, and the keys other domains show.
 *
 * Bigger picture:
 * Read-only transactions. Depends on no service of another domain except the user lookup, so the vulnerability and
 * drill services can depend on it without a cycle.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-08
 * @updated 2026-12-08
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class CompliancePlaybookQueryServiceImpl implements CompliancePlaybookQueryService {

    // Tags every log line of this service with its class.
    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(CompliancePlaybookQueryServiceImpl.class);

    // Reads the organization's playbooks.
    private final CompliancePlaybookRepository playbookRepository;

    // Builds the list rows and the detail.
    private final CompliancePlaybookMapper playbookMapper;

    // Refuses a single read of a playbook the organization does not have, with one 404.
    private final CompliancePlaybookValidator playbookValidator;

    // Loads the last editor of a playbook for its detail.
    private final ComplianceUserLookup userLookup;

    // Turns the sortBy and direction of the request into a Spring sort.
    private final SortResolver sortResolver;

    // Records each read, so a slow or surprising answer can be traced to its request.
    private final LoggingService loggingService;

    @Override
    public List<CompliancePlaybookListResponse> listPlaybooks(UUID organizationId,
                                                              CompliancePlaybookQueryRequest query) {
        // Record which organization asks for its playbooks.
        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, PLAYBOOKS_LISTING, organizationId);
        // Read the organization's playbooks that match the filters, in the order asked for.
        List<CompliancePlaybook> matchingPlaybooks = playbookRepository.findAll(
                CompliancePlaybookSpecification.filterBy(organizationId, query), sortResolver.toSort(query));
        // Describe every playbook with its step count, in the same order.
        List<CompliancePlaybookListResponse> playbookList = buildPlaybookList(matchingPlaybooks);
        // Record how many playbooks the list shows.
        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, PLAYBOOKS_LISTED, organizationId, playbookList.size());
        return playbookList;
    }

    @Override
    public CompliancePlaybookDetailResponse getPlaybook(UUID organizationId, UUID playbookId) {
        // Record which playbook is asked for and where.
        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, PLAYBOOK_READING, playbookId, organizationId);
        // Load the live playbook of this organization; a deleted or foreign playbook is answered as missing.
        CompliancePlaybook playbook = playbookValidator.ensurePlaybookExists(organizationId, playbookId);
        // Answer with the same detail a write of the playbook returns.
        CompliancePlaybookDetailResponse playbookDetail = toDetailResponse(playbook);
        // Record that the playbook was read.
        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, PLAYBOOK_READ, playbookId, organizationId);
        return playbookDetail;
    }

    @Override
    public CompliancePlaybookDetailResponse toDetailResponse(CompliancePlaybook playbook) {
        // Record which playbook's detail is built.
        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, PLAYBOOK_DETAIL_BUILDING, playbook.getId(),
                playbook.getOrganizationId());
        // Load the member who last saved the playbook; a deleted member leaves no name.
        User lastEditor = findLastEditor(playbook);
        // Put the detail together with the editor's name.
        CompliancePlaybookDetailResponse playbookDetail = playbookMapper.toDetailResponse(playbook, lastEditor);
        // Record how many steps the detail shows.
        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, PLAYBOOK_DETAIL_BUILT, playbook.getId(),
                playbook.getOrganizationId(), playbookDetail.steps().size());
        return playbookDetail;
    }

    @Override
    public CompliancePlaybook getEntityById(UUID organizationId, UUID playbookId) {
        // Record which playbook another feature asks for and where.
        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, PLAYBOOK_READING, playbookId, organizationId);
        // Load the live playbook of this organization; a deleted or foreign playbook is answered as missing.
        CompliancePlaybook playbook = playbookValidator.ensurePlaybookExists(organizationId, playbookId);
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

    private List<CompliancePlaybookListResponse> buildPlaybookList(List<CompliancePlaybook> playbooks) {
        List<CompliancePlaybookListResponse> playbookList = new ArrayList<>();
        // Describe every playbook in the order of the query, with how many steps it has.
        for (CompliancePlaybook playbook : playbooks) {
            playbookList.add(playbookMapper.toListResponse(playbook, playbook.getSteps().size()));
        }
        return playbookList;
    }

    private User findLastEditor(CompliancePlaybook playbook) {
        List<UUID> editors = new ArrayList<>();
        editors.add(playbook.getUpdatedById());
        // The lookup skips a null ID, which a deleted member leaves behind, so the detail then shows no name.
        Map<UUID, User> users = userLookup.usersByIds(editors);
        return users.get(playbook.getUpdatedById());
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
        for (CompliancePlaybook playbook : playbookRepository.findByOrganizationIdAndIdIn(organizationId, wanted)) {
            keyOfEachPlaybook.put(playbook.getId(), playbook.getKey());
        }
        return keyOfEachPlaybook;
    }
}
