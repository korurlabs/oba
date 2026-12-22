package com.korur.oba.apps.kazan.compliance.service.impl;

// 1. Framework-level
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.List;
import java.util.Locale;
import java.util.UUID;

// 4. Internal
import static com.korur.oba.apps.kazan.compliance.constant.service.ComplianceDevicePostureServiceLogConstant.*;

import com.korur.oba.apps.kazan.compliance.constant.ComplianceEvidenceConstant;
import com.korur.oba.apps.kazan.compliance.dto.internal.ComplianceDevicePostureInternal;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceControl;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceDevicePostureSnapshot;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceEvidence;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceControlCategory;
import com.korur.oba.apps.kazan.compliance.mapper.ComplianceDevicePostureEvidenceMapper;
import com.korur.oba.apps.kazan.compliance.repository.ComplianceControlRepository;
import com.korur.oba.apps.kazan.compliance.repository.ComplianceDevicePostureSnapshotRepository;
import com.korur.oba.apps.kazan.compliance.repository.ComplianceEvidenceRepository;
import com.korur.oba.apps.kazan.compliance.service.ComplianceDevicePostureEvidenceService;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.keysequence.enums.KeySequenceKind;
import com.korur.oba.shrine.keysequence.service.KeySequenceQueryService;
import com.korur.oba.shrine.keysequence.service.KeySequenceService;

/**
 * Purpose:
 * Implements {@link ComplianceDevicePostureEvidenceService}: stores the snapshot and the DEVICE_POSTURE evidence of
 * each checked Mac and links the evidence to every DEVICES control of the organization.
 *
 * Bigger picture:
 * The DEVICES controls are read once per check. Each evidence item takes its number from the organization's evidence
 * counter, whose upsert holds the key sequence row lock until the transaction ends, and reads the prefix after that
 * lock, as a create by a member does, so the keys of both kinds of evidence never collide.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-22
 * @updated 2026-12-22
 */
@Service
@RequiredArgsConstructor
public class ComplianceDevicePostureEvidenceServiceImpl implements ComplianceDevicePostureEvidenceService {

    // Tags every log line of this service with its class.
    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(ComplianceDevicePostureEvidenceServiceImpl.class);

    // Reads the DEVICES controls the evidence proves.
    private final ComplianceControlRepository controlRepository;

    // Stores the snapshot of each check.
    private final ComplianceDevicePostureSnapshotRepository snapshotRepository;

    // Stores the evidence that cites each snapshot.
    private final ComplianceEvidenceRepository evidenceRepository;

    // Puts together each snapshot and its evidence.
    private final ComplianceDevicePostureEvidenceMapper postureEvidenceMapper;

    // Hands out the next evidence number under the key sequence row lock.
    private final KeySequenceService keySequenceService;

    // Reads the evidence key prefix in force for the organization.
    private final KeySequenceQueryService keySequenceQueryService;

    // Records the start and outcome of each recording.
    private final LoggingService loggingService;

    /**
     * Records the check of every Mac as a snapshot and its evidence on the DEVICES controls.
     *
     * Step 1 - Read the DEVICES controls:
     * Every control of the category proves the device policy, so each evidence item is linked to all of them.
     *
     * Step 2 - Store each snapshot and its evidence:
     * Each snapshot is stored first, so its evidence can cite it; the evidence gets the next number and key.
     *
     * @docType GUIDE
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-22
     * @param organizationId the organization whose Macs were checked
     * @param postures       one posture per checked Mac
     */
    @Override
    @Transactional
    public void recordPostures(UUID organizationId, List<ComplianceDevicePostureInternal> postures) {
        // Record which organization's checks are recorded, and for how many Macs.
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, EVIDENCE_RECORDING, organizationId, postures.size());
        // The controls that state the device policy receive the evidence of every check.
        List<ComplianceControl> devicesControls = controlRepository.findByOrganizationIdAndCategoryOrderByNumberAsc(
                organizationId, ComplianceControlCategory.DEVICES);
        // Store every Mac's snapshot with the evidence that cites it.
        storeSnapshotAndEvidenceOfEachMac(organizationId, postures, devicesControls);
        // Record the stored checks once, as the business event of this write.
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, EVIDENCE_RECORDED, organizationId, postures.size(),
                devicesControls.size());
    }

    /**
     * Purpose:
     * Stores the snapshot of each Mac's check and the DEVICE_POSTURE evidence citing it, linked to the controls.
     *
     * Bigger picture:
     * The number comes from the organization's evidence counter and the prefix is read after its lock, so the key
     * uses the prefix in force at the moment of the number. Locale.ROOT keeps the digits ASCII.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-22
     * @param organizationId  the organization whose Macs were checked
     * @param postures        one posture per checked Mac
     * @param devicesControls the DEVICES controls of the organization
     */
    private void storeSnapshotAndEvidenceOfEachMac(UUID organizationId, List<ComplianceDevicePostureInternal> postures,
                                                   List<ComplianceControl> devicesControls) {
        // Every checked Mac gets one snapshot and one evidence item.
        for (ComplianceDevicePostureInternal posture : postures) {
            ComplianceDevicePostureSnapshot snapshot =
                    snapshotRepository.save(postureEvidenceMapper.toSnapshot(organizationId, posture));
            ComplianceEvidence evidence = postureEvidenceMapper.toEvidence(snapshot);
            int number = keySequenceService.nextNumber(organizationId, KeySequenceKind.EVIDENCE);
            String prefix = keySequenceQueryService.getPrefix(organizationId, KeySequenceKind.EVIDENCE);
            evidence.setNumber(number);
            evidence.setKey(String.format(Locale.ROOT, ComplianceEvidenceConstant.KEY_FORMAT, prefix, number));
            evidence.getControls().addAll(devicesControls);
            evidenceRepository.save(evidence);
        }
    }
}
