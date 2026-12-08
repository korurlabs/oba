package com.korur.oba.apps.kazan.playbook.service.impl;

// 1. Framework-level
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

// 2. Third-party
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.List;
import java.util.Locale;
import java.util.UUID;

// 4. Internal
import static com.korur.oba.apps.kazan.playbook.constant.service.PlaybookServiceLogConstant.*;

import com.korur.oba.apps.kazan.playbook.constant.PlaybookConstant;
import com.korur.oba.apps.kazan.playbook.dto.request.PlaybookCreateRequest;
import com.korur.oba.apps.kazan.playbook.dto.request.PlaybookUpdateRequest;
import com.korur.oba.apps.kazan.playbook.dto.response.PlaybookDetailResponse;
import com.korur.oba.apps.kazan.playbook.entity.Playbook;
import com.korur.oba.apps.kazan.playbook.mapper.PlaybookMapper;
import com.korur.oba.apps.kazan.playbook.mapper.PlaybookMapperHelper;
import com.korur.oba.apps.kazan.playbook.repository.PlaybookRepository;
import com.korur.oba.apps.kazan.playbook.service.PlaybookQueryService;
import com.korur.oba.apps.kazan.playbook.service.PlaybookService;
import com.korur.oba.apps.kazan.playbook.validator.PlaybookValidator;
import com.korur.oba.apps.kazan.ticket.service.TicketQueryService;
import com.korur.oba.apps.kazan.vulnerability.service.VulnerabilityQueryService;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.keysequence.enums.KeySequenceKind;
import com.korur.oba.shrine.keysequence.service.KeySequenceQueryService;
import com.korur.oba.shrine.keysequence.service.KeySequenceService;

/**
 * Purpose:
 * Creates, updates and soft deletes the playbooks of an organization.
 *
 * Bigger picture:
 * The number of a new playbook comes from the organization's playbook key sequence under its row lock, and the key
 * joins it with the prefix in force. The steps are child rows the mapper helper puts on the playbook, and the save
 * writes them with it. An update is checked against the version the client read and replaces the steps as a
 * whole. A delete asks the
 * ticket and vulnerability features, through their query services, which open drill tickets and vulnerabilities
 * still name the playbook, and the validator refuses the delete while any do.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-08
 * @updated 2026-12-08
 */
@Service
@RequiredArgsConstructor
public class PlaybookServiceImpl implements PlaybookService {

    // Tags every log line of this service with its class.
    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(PlaybookServiceImpl.class);

    // Saves and deletes the organization's playbooks.
    private final PlaybookRepository playbookRepository;

    // Raises the version of a playbook on every update, also when only its steps change.
    private final EntityManager entityManager;

    // Copies the request fields onto a new or existing playbook.
    private final PlaybookMapper playbookMapper;

    // Puts the request's steps on the playbook's managed step list.
    private final PlaybookMapperHelper playbookMapperHelper;

    // Checks that the playbook exists, that an update is based on the stored version and that a delete is allowed.
    private final PlaybookValidator playbookValidator;

    // Builds the answer of a write in the same shape as a read.
    private final PlaybookQueryService playbookQueryService;

    // Hands out the next playbook number under the key sequence row lock.
    private final KeySequenceService keySequenceService;

    // Reads the playbook key prefix in force for the organization.
    private final KeySequenceQueryService keySequenceQueryService;

    // Names the open drill tickets that still use a playbook an admin tries to delete.
    private final TicketQueryService ticketQueryService;

    // Names the vulnerabilities that still use a playbook an admin tries to delete.
    private final VulnerabilityQueryService vulnerabilityQueryService;

    // Records each write for the audit trail of the logs.
    private final LoggingService loggingService;

    @Override
    @Transactional
    public PlaybookDetailResponse createPlaybook(User user, UUID organizationId,
                                                 PlaybookCreateRequest request) {
        // Record who starts to create a playbook in which organization.
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, PLAYBOOK_CREATING, user.getId(), organizationId);
        // Copy the request onto a new playbook with stripped texts.
        Playbook playbook = playbookMapper.toEntity(request);
        // Add the steps in request order; the save cascades them.
        playbookMapperHelper.setCreateRelations(request, playbook);
        // The counter's upsert holds the key sequence row lock, so two creates at once never get the same number.
        int number = keySequenceService.nextNumber(organizationId, KeySequenceKind.PLAYBOOK);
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
    public PlaybookDetailResponse updatePlaybook(User user, UUID organizationId, UUID playbookId,
                                                 PlaybookUpdateRequest request) {
        // Record who starts to edit which playbook.
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, PLAYBOOK_UPDATING, playbookId, user.getId(), organizationId);
        // Load the playbook of this organization, so another organization's playbook reads as missing.
        Playbook playbook = playbookValidator.ensurePlaybookExists(organizationId, playbookId);
        // Refuse the edit when someone saved the playbook after this client read it.
        playbookValidator.ensureVersion(organizationId, playbook, request.version());
        // The steps are child rows, so a change to them alone leaves the playbook row clean and its version as it
        // was. Raise the version now, guarded by the version just checked, so every update hands out a new one and a
        // client holding the old version is refused.
        entityManager.lock(playbook, LockModeType.PESSIMISTIC_FORCE_INCREMENT);
        // Copy the new title and description.
        playbookMapper.updateEntity(playbook, request);
        // Replace the steps as a whole; the steps that leave the list are deleted.
        playbookMapperHelper.setUpdateRelations(request, playbook);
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
        Playbook playbook = playbookValidator.ensurePlaybookExists(organizationId, playbookId);
        // Find the open drill tickets that use the playbook; a DONE drill ticket is history and does not count.
        List<String> ticketKeys = ticketQueryService.getOpenDrillKeysByPlaybookId(organizationId, playbookId);
        // Find the live vulnerabilities that name the playbook as their answer.
        List<String> vulnerabilityKeys = vulnerabilityQueryService.getKeysByPlaybookId(organizationId, playbookId);
        // Refuse while anything still uses the playbook, naming what does.
        playbookValidator.ensureDeletable(playbook, ticketKeys, vulnerabilityKeys);
        // Mark the playbook as deleted; the row, number and key stay, so a key is never handed out twice.
        playbookRepository.deleteByIdWithoutRelations(playbook.getId());
        // Record that the playbook is gone.
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, PLAYBOOK_DELETED, playbookId, organizationId);
    }

    private String buildKey(UUID organizationId, int number) {
        String prefix = keySequenceQueryService.getPrefix(organizationId, KeySequenceKind.PLAYBOOK);
        // Locale.ROOT keeps the digits ASCII whatever the server's default locale.
        return String.format(Locale.ROOT, PlaybookConstant.KEY_FORMAT, prefix, number);
    }

    private static void assignNewPlaybook(Playbook playbook, User user, UUID organizationId, int number,
                                          String key) {
        playbook.setOrganizationId(organizationId);
        playbook.setNumber(number);
        playbook.setKey(key);
        playbook.setCreatedById(user.getId());
        playbook.setUpdatedById(user.getId());
    }
}
