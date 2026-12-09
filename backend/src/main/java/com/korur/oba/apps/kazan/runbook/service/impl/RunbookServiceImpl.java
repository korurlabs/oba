package com.korur.oba.apps.kazan.runbook.service.impl;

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
import static com.korur.oba.apps.kazan.runbook.constant.service.RunbookServiceLogConstant.*;

import com.korur.oba.apps.kazan.playbook.service.PlaybookQueryService;
import com.korur.oba.apps.kazan.runbook.constant.RunbookConstant;
import com.korur.oba.apps.kazan.runbook.dto.request.RunbookCreateRequest;
import com.korur.oba.apps.kazan.runbook.dto.request.RunbookUpdateRequest;
import com.korur.oba.apps.kazan.runbook.dto.response.RunbookDetailResponse;
import com.korur.oba.apps.kazan.runbook.entity.Runbook;
import com.korur.oba.apps.kazan.runbook.mapper.RunbookMapper;
import com.korur.oba.apps.kazan.runbook.mapper.RunbookMapperHelper;
import com.korur.oba.apps.kazan.runbook.repository.RunbookRepository;
import com.korur.oba.apps.kazan.runbook.service.RunbookQueryService;
import com.korur.oba.apps.kazan.runbook.service.RunbookService;
import com.korur.oba.apps.kazan.runbook.validator.RunbookValidator;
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
 * Creates, updates and soft deletes the runbooks of an organization.
 *
 * Bigger picture:
 * The number of a new runbook comes from the organization's runbook key sequence under its row lock, and the key
 * joins it with the prefix in force. The steps are child rows the mapper helper puts on the runbook, and the save
 * writes them with it. An update is checked against the version the client read and replaces the steps as a
 * whole. A delete asks the
 * ticket, vulnerability and playbook features, through their query services, which open drill tickets,
 * vulnerabilities and playbooks still name the runbook, and the validator refuses the delete while any do.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-08
 * @updated 2026-12-08
 */
@Service
@RequiredArgsConstructor
public class RunbookServiceImpl implements RunbookService {

    // Tags every log line of this service with its class.
    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(RunbookServiceImpl.class);

    // Saves and deletes the organization's runbooks.
    private final RunbookRepository runbookRepository;

    // Raises the version of a runbook on every update, also when only its steps change.
    private final EntityManager entityManager;

    // Copies the request fields onto a new or existing runbook.
    private final RunbookMapper runbookMapper;

    // Puts the request's steps on the runbook's managed step list.
    private final RunbookMapperHelper runbookMapperHelper;

    // Checks that the runbook exists, that an update is based on the stored version and that a delete is allowed.
    private final RunbookValidator runbookValidator;

    // Builds the answer of a write in the same shape as a read.
    private final RunbookQueryService runbookQueryService;

    // Hands out the next runbook number under the key sequence row lock.
    private final KeySequenceService keySequenceService;

    // Reads the runbook key prefix in force for the organization.
    private final KeySequenceQueryService keySequenceQueryService;

    // Names the open drill tickets that still use a runbook an admin tries to delete.
    private final TicketQueryService ticketQueryService;

    // Names the vulnerabilities that still use a runbook an admin tries to delete.
    private final VulnerabilityQueryService vulnerabilityQueryService;

    // Names the playbooks that still list a runbook an admin tries to delete.
    private final PlaybookQueryService playbookQueryService;

    // Records each write for the audit trail of the logs.
    private final LoggingService loggingService;

    @Override
    @Transactional
    public RunbookDetailResponse createRunbook(User user, UUID organizationId,
                                               RunbookCreateRequest request) {
        // Record who starts to create a runbook in which organization.
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, RUNBOOK_CREATING, user.getId(), organizationId);
        // Copy the request onto a new runbook with stripped texts.
        Runbook runbook = runbookMapper.toEntity(request);
        // Add the steps in request order; the save cascades them.
        runbookMapperHelper.setCreateRelations(request, runbook);
        // The counter's upsert holds the key sequence row lock, so two creates at once never get the same number.
        int number = keySequenceService.nextNumber(organizationId, KeySequenceKind.RUNBOOK);
        // Read the prefix after that lock and join it with the number into the key.
        String key = buildKey(organizationId, number);
        // Set every column the row needs before the first flush, so it is never written without them.
        assignNewRunbook(runbook, user, organizationId, number, key);
        runbook = runbookRepository.saveAndFlush(runbook);
        // Record the key and the number of steps the runbook was stored with.
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, RUNBOOK_CREATED, runbook.getId(), organizationId, key,
                runbook.getSteps().size());
        // Answer in the same shape as a read, so the screen needs no second read.
        return runbookQueryService.toDetailResponse(runbook);
    }

    @Override
    @Transactional
    public RunbookDetailResponse updateRunbook(User user, UUID organizationId, UUID runbookId,
                                               RunbookUpdateRequest request) {
        // Record who starts to edit which runbook.
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, RUNBOOK_UPDATING, runbookId, user.getId(), organizationId);
        // Load the runbook of this organization, so another organization's runbook reads as missing.
        Runbook runbook = runbookValidator.ensureRunbookExists(organizationId, runbookId);
        // Refuse the edit when someone saved the runbook after this client read it.
        runbookValidator.ensureVersion(organizationId, runbook, request.version());
        // The steps are child rows, so a change to them alone leaves the runbook row clean and its version as it
        // was. Raise the version now, guarded by the version just checked, so every update hands out a new one and a
        // client holding the old version is refused.
        entityManager.lock(runbook, LockModeType.PESSIMISTIC_FORCE_INCREMENT);
        // Copy the new title and description.
        runbookMapper.updateEntity(runbook, request);
        // Replace the steps as a whole; the steps that leave the list are deleted.
        runbookMapperHelper.setUpdateRelations(request, runbook);
        // Store the editor of this save.
        runbook.setUpdatedById(user.getId());
        runbook = runbookRepository.saveAndFlush(runbook);
        // Record how many steps the runbook keeps.
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, RUNBOOK_UPDATED, runbookId, organizationId,
                runbook.getSteps().size());
        // Answer with the new version for the next update.
        return runbookQueryService.toDetailResponse(runbook);
    }

    @Override
    @Transactional
    public void deleteRunbook(User user, UUID organizationId, UUID runbookId) {
        // Record who starts to delete which runbook.
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, RUNBOOK_DELETING, runbookId, user.getId(), organizationId);
        // Load the runbook of this organization, so another organization's runbook reads as missing.
        Runbook runbook = runbookValidator.ensureRunbookExists(organizationId, runbookId);
        // Find the open drill tickets that use the runbook; a DONE drill ticket is history and does not count.
        List<String> ticketKeys = ticketQueryService.getOpenDrillKeysByRunbookId(organizationId, runbookId);
        // Find the live vulnerabilities that name the runbook as their answer.
        List<String> vulnerabilityKeys = vulnerabilityQueryService.getKeysByRunbookId(organizationId, runbookId);
        // Find the live playbooks that list the runbook among the runbooks their agent may run.
        List<String> playbookKeys = playbookQueryService.listKeysByRunbookId(organizationId, runbookId);
        // Refuse while anything still uses the runbook, naming what does.
        runbookValidator.ensureDeletable(runbook, ticketKeys, vulnerabilityKeys, playbookKeys);
        // Mark the runbook as deleted; the row, number and key stay, so a key is never handed out twice.
        runbookRepository.deleteByIdWithoutRelations(runbook.getId());
        // Record that the runbook is gone.
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, RUNBOOK_DELETED, runbookId, organizationId);
    }

    private String buildKey(UUID organizationId, int number) {
        String prefix = keySequenceQueryService.getPrefix(organizationId, KeySequenceKind.RUNBOOK);
        // Locale.ROOT keeps the digits ASCII whatever the server's default locale.
        return String.format(Locale.ROOT, RunbookConstant.KEY_FORMAT, prefix, number);
    }

    private static void assignNewRunbook(Runbook runbook, User user, UUID organizationId, int number,
                                         String key) {
        runbook.setOrganizationId(organizationId);
        runbook.setNumber(number);
        runbook.setKey(key);
        runbook.setCreatedById(user.getId());
        runbook.setUpdatedById(user.getId());
    }
}
