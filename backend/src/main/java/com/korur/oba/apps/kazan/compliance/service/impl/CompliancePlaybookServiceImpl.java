package com.korur.oba.apps.kazan.compliance.service.impl;

// 1. Framework-level
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

// 4. Internal
import static com.korur.oba.apps.kazan.compliance.constant.service.CompliancePlaybookServiceLogConstant.*;

import com.korur.oba.apps.kazan.compliance.constant.CompliancePlaybookConstant;
import com.korur.oba.apps.kazan.compliance.dto.request.CompliancePlaybookCreateRequest;
import com.korur.oba.apps.kazan.compliance.dto.request.CompliancePlaybookUpdateRequest;
import com.korur.oba.apps.kazan.compliance.dto.response.CompliancePlaybookDetailResponse;
import com.korur.oba.apps.kazan.compliance.entity.CompliancePlaybook;
import com.korur.oba.apps.kazan.compliance.mapper.CompliancePlaybookMapper;
import com.korur.oba.apps.kazan.compliance.repository.CompliancePlaybookRepository;
import com.korur.oba.apps.kazan.compliance.service.CompliancePlaybookQueryService;
import com.korur.oba.apps.kazan.compliance.service.CompliancePlaybookService;
import com.korur.oba.apps.kazan.compliance.service.ComplianceSettingQueryService;
import com.korur.oba.apps.kazan.compliance.service.ComplianceSettingService;
import com.korur.oba.apps.kazan.compliance.validator.CompliancePlaybookValidator;
import com.korur.oba.apps.kazan.vulnerability.service.VulnerabilityQueryService;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.identity.entity.User;

/**
 * Purpose:
 * Creates, updates and soft deletes the playbooks of an organization.
 *
 * Bigger picture:
 * The number of a new playbook comes from the organization's playbook counter under the settings row lock, and the
 * key joins it with the prefix in force. An update is checked against the version the client read. A delete asks the
 * vulnerability domain, through its query service, which vulnerabilities still name the playbook, and the validator
 * refuses the delete while any do. The validator also takes the drills that use the playbook, read in
 * {@link #findDrillKeysUsing}.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-08
 * @updated 2026-12-08
 */
@Service
@RequiredArgsConstructor
public class CompliancePlaybookServiceImpl implements CompliancePlaybookService {

    // Tags every log line of this service with its class.
    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(CompliancePlaybookServiceImpl.class);

    // Saves and deletes the organization's playbooks.
    private final CompliancePlaybookRepository playbookRepository;

    // Copies the request fields onto a new or existing playbook.
    private final CompliancePlaybookMapper playbookMapper;

    // Checks that the playbook exists, that an update is based on the stored version and that a delete is allowed.
    private final CompliancePlaybookValidator playbookValidator;

    // Builds the answer of a write in the same shape as a read.
    private final CompliancePlaybookQueryService playbookQueryService;

    // Hands out the next playbook number under the settings row lock.
    private final ComplianceSettingService settingService;

    // Reads the playbook key prefix in force for the organization.
    private final ComplianceSettingQueryService settingQueryService;

    // Names the vulnerabilities that still use a playbook an admin tries to delete.
    private final VulnerabilityQueryService vulnerabilityQueryService;

    // Records each write for the audit trail of the logs.
    private final LoggingService loggingService;

    @Override
    @Transactional
    public CompliancePlaybookDetailResponse createPlaybook(User user, UUID organizationId,
                                                           CompliancePlaybookCreateRequest request) {
        // Record who starts to create a playbook in which organization.
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, PLAYBOOK_CREATING, user.getId(), organizationId);
        // Copy the request onto a new playbook with stripped texts.
        CompliancePlaybook playbook = playbookMapper.toEntity(request);
        // The counter's upsert holds the settings row lock, so two creates at once never get the same number.
        int number = settingService.nextPlaybookNumber(organizationId);
        // Read the prefix after that lock and join it with the number into the key.
        String key = buildKey(organizationId, number);
        // Set every column the row needs before the first flush, so it is never written without them.
        assignNewPlaybook(playbook, user, organizationId, number, key);
        playbook = playbookRepository.saveAndFlush(playbook);
        // Record the key and the number of steps the playbook was stored with.
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, PLAYBOOK_CREATED, playbook.getId(), organizationId, key,
                playbook.getSteps().size());
        // Answer in the same shape as a read, so the screen needs no second read.
        return playbookQueryService.toDetailResponse(playbook);
    }

    @Override
    @Transactional
    public CompliancePlaybookDetailResponse updatePlaybook(User user, UUID organizationId, UUID playbookId,
                                                           CompliancePlaybookUpdateRequest request) {
        // Record who starts to edit which playbook.
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, PLAYBOOK_UPDATING, playbookId, user.getId(), organizationId);
        // Load the playbook of this organization, so another organization's playbook reads as missing.
        CompliancePlaybook playbook = playbookValidator.ensurePlaybookExists(organizationId, playbookId);
        // Refuse the edit when someone saved the playbook after this client read it.
        playbookValidator.ensureVersion(organizationId, playbook, request.version());
        // Copy the new title, description and steps.
        playbookMapper.updateEntity(playbook, request);
        // Store the editor of this save.
        playbook.setUpdatedById(user.getId());
        playbook = playbookRepository.saveAndFlush(playbook);
        // Record how many steps the playbook keeps.
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, PLAYBOOK_UPDATED, playbookId, organizationId,
                playbook.getSteps().size());
        // Answer with the new version for the next update.
        return playbookQueryService.toDetailResponse(playbook);
    }

    @Override
    @Transactional
    public void deletePlaybook(User user, UUID organizationId, UUID playbookId) {
        // Record who starts to delete which playbook.
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, PLAYBOOK_DELETING, playbookId, user.getId(), organizationId);
        // Load the playbook of this organization, so another organization's playbook reads as missing.
        CompliancePlaybook playbook = playbookValidator.ensurePlaybookExists(organizationId, playbookId);
        // Find the drills that rehearse the playbook.
        List<String> drillKeys = findDrillKeysUsing(playbook);
        // Find the live vulnerabilities that name the playbook as their answer.
        List<String> vulnerabilityKeys = vulnerabilityQueryService.getKeysByPlaybookId(organizationId, playbookId);
        // Refuse while anything still uses the playbook, naming what does.
        playbookValidator.ensureDeletable(playbook, drillKeys, vulnerabilityKeys);
        // Mark the playbook as deleted; the row, number and key stay, so a key is never handed out twice.
        playbookRepository.deleteByIdWithoutRelations(playbook.getId());
        // Record that the playbook is gone.
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, PLAYBOOK_DELETED, playbookId, organizationId);
    }

    private String buildKey(UUID organizationId, int number) {
        String prefix = settingQueryService.getPlaybookKeyPrefix(organizationId);
        // Locale.ROOT keeps the digits ASCII whatever the server's default locale.
        return String.format(Locale.ROOT, CompliancePlaybookConstant.KEY_FORMAT, prefix, number);
    }

    private static void assignNewPlaybook(CompliancePlaybook playbook, User user, UUID organizationId, int number,
                                          String key) {
        playbook.setOrganizationId(organizationId);
        playbook.setNumber(number);
        playbook.setKey(key);
        playbook.setCreatedById(user.getId());
        playbook.setUpdatedById(user.getId());
    }

    private List<String> findDrillKeysUsing(CompliancePlaybook playbook) {
        // No drill can name a playbook until drills are stored, so the list is empty; the drill feature reads the
        // keys of its live drills of this playbook here, by drill number.
        return new ArrayList<>();
    }
}
