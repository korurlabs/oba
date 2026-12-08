package com.korur.oba.apps.kazan.compliance.service.impl;

// 1. Framework-level
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.Locale;
import java.util.UUID;

// 4. Internal
import static com.korur.oba.apps.kazan.compliance.constant.service.ComplianceDrillServiceLogConstant.*;

import com.korur.oba.apps.kazan.compliance.constant.ComplianceDrillConstant;
import com.korur.oba.apps.kazan.compliance.dto.request.ComplianceDrillCreateRequest;
import com.korur.oba.apps.kazan.compliance.dto.request.ComplianceDrillUpdateRequest;
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceDrillDetailResponse;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceDrill;
import com.korur.oba.apps.kazan.compliance.mapper.ComplianceDrillMapper;
import com.korur.oba.apps.kazan.compliance.repository.ComplianceDrillRepository;
import com.korur.oba.apps.kazan.compliance.service.ComplianceDrillQueryService;
import com.korur.oba.apps.kazan.compliance.service.ComplianceDrillService;
import com.korur.oba.apps.kazan.compliance.validator.ComplianceDrillValidator;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.keysequence.enums.KeySequenceKind;
import com.korur.oba.shrine.keysequence.service.KeySequenceQueryService;
import com.korur.oba.shrine.keysequence.service.KeySequenceService;

/**
 * Purpose:
 * Creates, updates and soft deletes the drills of an organization.
 *
 * Bigger picture:
 * Every write checks the fields that will be stored: the risk, playbook and objective controls are live items of the
 * organization, the assignee is an agent its routine can fire and the reviewer an active person member. The number of
 * a new drill comes from the organization's drill key sequence under its row lock, after those checks, so a refused
 * create takes no number. An update is checked against the version the client read.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-08
 * @updated 2026-12-08
 */
@Service
@RequiredArgsConstructor
public class ComplianceDrillServiceImpl implements ComplianceDrillService {

    // Tags every log line of this service with its class.
    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(ComplianceDrillServiceImpl.class);

    // Saves and deletes the organization's drills.
    private final ComplianceDrillRepository drillRepository;

    // Copies the request fields onto a new or existing drill.
    private final ComplianceDrillMapper drillMapper;

    // Checks the drill, its version and every item and person it names.
    private final ComplianceDrillValidator drillValidator;

    // Builds the answer of a write in the same shape as a read.
    private final ComplianceDrillQueryService drillQueryService;

    // Hands out the next drill number under the key sequence row lock.
    private final KeySequenceService keySequenceService;

    // Reads the drill key prefix in force for the organization.
    private final KeySequenceQueryService keySequenceQueryService;

    // Records each write for the audit trail of the logs.
    private final LoggingService loggingService;

    @Override
    @Transactional
    public ComplianceDrillDetailResponse createDrill(User user, UUID organizationId,
                                                     ComplianceDrillCreateRequest request) {
        // Record who starts to create a drill in which organization.
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, DRILL_CREATING, user.getId(), organizationId);
        // Copy the request onto a new drill with stripped texts.
        ComplianceDrill drill = drillMapper.toEntity(request);
        // Refuse a risk, playbook, control, assignee or reviewer the organization cannot use, before a number is taken.
        validateReferences(organizationId, drill);
        // The counter's upsert holds the key sequence row lock, so two creates at once never get the same number.
        int number = keySequenceService.nextNumber(organizationId, KeySequenceKind.DRILL);
        // Read the prefix after that lock and join it with the number into the key.
        String key = buildKey(organizationId, number);
        // Set every column the row needs before the first flush, so it is never written without them.
        assignNewDrill(drill, user, organizationId, number, key);
        drill = drillRepository.saveAndFlush(drill);
        // Record the key and the number of objectives the drill was stored with.
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, DRILL_CREATED, drill.getId(), organizationId, key,
                drill.getObjectives().size());
        // Answer in the same shape as a read, so the screen needs no second read.
        return drillQueryService.toDetailResponse(drill);
    }

    @Override
    @Transactional
    public ComplianceDrillDetailResponse updateDrill(User user, UUID organizationId, UUID drillId,
                                                     ComplianceDrillUpdateRequest request) {
        // Record who starts to edit which drill.
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, DRILL_UPDATING, drillId, user.getId(), organizationId);
        // Load the drill of this organization, so another organization's drill reads as missing.
        ComplianceDrill drill = drillValidator.ensureDrillExists(organizationId, drillId);
        // Refuse the edit when someone saved the drill after this client read it.
        drillValidator.ensureVersion(organizationId, drill, request.version());
        // Copy the new state; a null interval or due date clears it.
        drillMapper.updateEntity(drill, request);
        // Refuse a risk, playbook, control, assignee or reviewer the organization cannot use.
        validateReferences(organizationId, drill);
        // Store the editor of this save.
        drill.setUpdatedById(user.getId());
        drill = drillRepository.saveAndFlush(drill);
        // Record how many objectives the drill keeps.
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, DRILL_UPDATED, drillId, organizationId,
                drill.getObjectives().size());
        // Answer with the new version for the next update.
        return drillQueryService.toDetailResponse(drill);
    }

    @Override
    @Transactional
    public void deleteDrill(User user, UUID organizationId, UUID drillId) {
        // Record who starts to delete which drill.
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, DRILL_DELETING, drillId, user.getId(), organizationId);
        // Load the drill of this organization, so another organization's drill reads as missing.
        ComplianceDrill drill = drillValidator.ensureDrillExists(organizationId, drillId);
        // Mark the drill as deleted; the row, number and key stay, so a key is never handed out twice.
        drillRepository.deleteByIdWithoutRelations(drill.getId());
        // Record that the drill is gone.
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, DRILL_DELETED, drillId, organizationId);
    }

    private void validateReferences(UUID organizationId, ComplianceDrill drill) {
        drillValidator.ensureRiskUsable(organizationId, drill.getRiskId());
        drillValidator.ensurePlaybookUsable(organizationId, drill.getPlaybookId());
        drillValidator.ensureObjectiveControlsExist(organizationId, drill.getObjectives());
        drillValidator.ensureAssigneeFireable(organizationId, drill.getAssigneeId());
        drillValidator.ensureReviewerActivePerson(organizationId, drill.getReviewerId());
    }

    private String buildKey(UUID organizationId, int number) {
        String prefix = keySequenceQueryService.getPrefix(organizationId, KeySequenceKind.DRILL);
        // Locale.ROOT keeps the digits ASCII whatever the server's default locale.
        return String.format(Locale.ROOT, ComplianceDrillConstant.KEY_FORMAT, prefix, number);
    }

    private static void assignNewDrill(ComplianceDrill drill, User user, UUID organizationId, int number,
                                       String key) {
        drill.setOrganizationId(organizationId);
        drill.setNumber(number);
        drill.setKey(key);
        drill.setCreatedById(user.getId());
        drill.setUpdatedById(user.getId());
    }
}
