package com.korur.oba.apps.kazan.playbook.service.impl;

// 1. Framework-level
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

// 4. Internal
import static com.korur.oba.apps.kazan.playbook.constant.service.PlaybookServiceLogConstant.*;

import com.korur.oba.apps.kazan.alertroute.service.AlertRouteQueryService;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceControl;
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
import com.korur.oba.apps.kazan.runbook.entity.Runbook;
import com.korur.oba.apps.kazan.ticket.service.TicketQueryService;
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
 * joins it with the prefix in force. Every write checks that its runbook IDs name each live runbook of the
 * organization once; the mapper helper puts those runbooks on the playbook's set, and the save writes the join rows
 * with it. The set keeps no order: the agent decides which runbooks apply and their order. An update is checked
 * against the version the client read and makes the set exactly the request's runbooks. The controls the playbook
 * implements are checked against the organization and replace the stored set as a whole in the same way.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-09
 * @updated 2026-12-17
 */
@Service
@RequiredArgsConstructor
public class PlaybookServiceImpl implements PlaybookService {

    // Tags every log line of this service with its class.
    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(PlaybookServiceImpl.class);

    // Saves and deletes the organization's playbooks.
    private final PlaybookRepository playbookRepository;

    // Copies the request fields onto a new or existing playbook.
    private final PlaybookMapper playbookMapper;

    // Puts the checked runbooks on the playbook's managed runbook set.
    private final PlaybookMapperHelper playbookMapperHelper;

    // Checks that the playbook exists, that an update is based on the stored version and that the runbooks are usable.
    private final PlaybookValidator playbookValidator;

    // Builds the answer of a write in the same shape as a read.
    private final PlaybookQueryService playbookQueryService;

    // Hands out the next playbook number under the key sequence row lock.
    private final KeySequenceService keySequenceService;

    // Reads the playbook key prefix in force for the organization.
    private final KeySequenceQueryService keySequenceQueryService;

    // Names the open incident and drill tickets that still use a playbook about to be deleted.
    private final TicketQueryService ticketQueryService;

    // Names the alert routes that still attach a playbook about to be deleted to their incidents.
    private final AlertRouteQueryService alertRouteQueryService;

    // Records each write for the audit trail of the logs.
    private final LoggingService loggingService;

    // UTC clock that stamps the last change of every edit, so the row is always written and its version raised once.
    private final Clock clock;

    @Override
    @Transactional
    public PlaybookDetailResponse createPlaybook(User user, UUID organizationId, PlaybookCreateRequest request) {
        // Record who starts to create a playbook in which organization.
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, PLAYBOOK_CREATING, user.getId(), organizationId);
        // Refuse a runbook named twice or one the organization does not have, and load the named runbooks.
        List<Runbook> runbooks = playbookValidator.ensureRunbooksUsable(organizationId, request.runbookIds());
        // Copy the request onto a new playbook with stripped texts.
        Playbook playbook = playbookMapper.toEntity(request);
        // Add the runbooks to the set; the save writes their join rows.
        playbookMapperHelper.setCreateRelations(playbook, runbooks);
        // Refuse a control the organization does not have, and link the named ones; the save writes their join rows.
        List<ComplianceControl> controls = playbookValidator.ensureControlsCanBeLinked(organizationId,
                request.controlIds());
        playbookMapperHelper.setControls(playbook, controls);
        // The counter's upsert holds the key sequence row lock, so two creates at once never get the same number.
        int number = keySequenceService.nextNumber(organizationId, KeySequenceKind.PLAYBOOK);
        // Read the prefix after that lock and join it with the number into the key.
        String key = buildKey(organizationId, number);
        // Set every column the row needs before the first flush, so it is never written without them.
        assignNewPlaybook(playbook, user, organizationId, number, key);
        playbook = playbookRepository.saveAndFlush(playbook);
        // Record the key and the number of runbooks the playbook was stored with.
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, PLAYBOOK_CREATED, playbook.getId(), organizationId, key,
                playbook.getRunbooks().size());
        // Answer in the same shape as a read, so the screen needs no second read.
        return playbookQueryService.toDetailResponse(playbook);
    }

    @Override
    @Transactional
    public PlaybookDetailResponse updatePlaybook(User user, UUID organizationId, UUID playbookId,
                                                 PlaybookUpdateRequest request) {
        // Record who starts to edit which playbook.
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, PLAYBOOK_UPDATING, playbookId, user.getId(),
                organizationId);
        // Lock the playbook of this organization, so another organization's playbook reads as missing and a second
        // edit based on the same version waits for this one.
        Playbook playbook = playbookValidator.ensurePlaybookExistsForUpdate(organizationId, playbookId);
        // Refuse the edit when someone saved the playbook after this client read it.
        playbookValidator.ensureVersion(organizationId, playbook, request.version());
        // Refuse a runbook named twice or one the organization does not have, and load the named runbooks.
        List<Runbook> runbooks = playbookValidator.ensureRunbooksUsable(organizationId, request.runbookIds());
        // Copy the new title and description.
        playbookMapper.updateEntity(playbook, request);
        // Make the set exactly the request's runbooks; a runbook that stays keeps its join row.
        playbookMapperHelper.setUpdateRelations(playbook, runbooks);
        // Refuse a control the organization does not have, and make the links exactly the request's controls.
        List<ComplianceControl> controls = playbookValidator.ensureControlsCanBeLinked(organizationId,
                request.controlIds());
        playbookMapperHelper.setControls(playbook, controls);
        // Store the editor and the time of this save; the new time always writes the playbook row, so the version is
        // raised exactly once, also when only the runbooks or the controls changed.
        playbook.setUpdatedById(user.getId());
        playbook.setUpdatedAt(Instant.now(clock));
        playbook = playbookRepository.saveAndFlush(playbook);
        // Record how many runbooks the playbook keeps.
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, PLAYBOOK_UPDATED, playbookId, organizationId,
                playbook.getRunbooks().size());
        // Answer with the new version for the next update.
        return playbookQueryService.toDetailResponse(playbook);
    }

    @Override
    @Transactional
    public void deletePlaybook(User user, UUID organizationId, UUID playbookId) {
        // Record who starts to delete which playbook.
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, PLAYBOOK_DELETING, playbookId, user.getId(),
                organizationId);
        // Load the playbook of this organization, so another organization's playbook reads as missing.
        Playbook playbook = playbookValidator.ensurePlaybookExists(organizationId, playbookId);
        // Find the open incident and drill tickets worked by the playbook; a DONE ticket is history.
        List<String> ticketKeys = ticketQueryService.getOpenKeysByPlaybookId(organizationId, playbookId);
        // Find the alert routes that attach the playbook to the incidents they open.
        List<String> alertRouteSystemKeys = alertRouteQueryService.listSystemKeysByPlaybookId(organizationId,
                playbookId);
        // Refuse while an open ticket or an alert route still uses the playbook, naming them.
        playbookValidator.ensureDeletable(playbook, ticketKeys, alertRouteSystemKeys);
        // Mark the playbook as deleted; the row, number, key and join rows stay, so a key is never handed out twice.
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
