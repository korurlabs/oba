package com.korur.oba.apps.kazan.compliance.service.impl;

// 2. Third-party
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

// 3. Java SDK
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.dto.internal.ComplianceDevicePostureInternal;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceControl;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceDevicePostureSnapshot;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceEvidence;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceControlCategory;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceEvidenceType;
import com.korur.oba.apps.kazan.compliance.mapper.ComplianceDevicePostureEvidenceMapper;
import com.korur.oba.apps.kazan.compliance.repository.ComplianceControlRepository;
import com.korur.oba.apps.kazan.compliance.repository.ComplianceDevicePostureSnapshotRepository;
import com.korur.oba.apps.kazan.compliance.repository.ComplianceEvidenceRepository;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.keysequence.enums.KeySequenceKind;
import com.korur.oba.shrine.keysequence.service.KeySequenceQueryService;
import com.korur.oba.shrine.keysequence.service.KeySequenceService;

/**
 * Pins the recording of device checks: each checked Mac gets one stored snapshot and one DEVICE_POSTURE evidence item
 * citing it, with the next key of the evidence counter, linked to every DEVICES control of the organization.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-22
 * @updated 2026-12-22
 */
@DisplayName("Recording device checks as evidence on the DEVICES controls")
class ComplianceDevicePostureEvidenceServiceImplUnitTest {

    private final UUID organizationId = UUID.randomUUID();

    private final ComplianceControlRepository controlRepository = mock(ComplianceControlRepository.class);

    private final ComplianceDevicePostureSnapshotRepository snapshotRepository =
            mock(ComplianceDevicePostureSnapshotRepository.class);

    private final ComplianceEvidenceRepository evidenceRepository = mock(ComplianceEvidenceRepository.class);

    private final ComplianceDevicePostureEvidenceMapper mapper = mock(ComplianceDevicePostureEvidenceMapper.class);

    private final KeySequenceService keySequenceService = mock(KeySequenceService.class);

    private final KeySequenceQueryService keySequenceQueryService = mock(KeySequenceQueryService.class);

    private final ComplianceDevicePostureEvidenceServiceImpl service = new ComplianceDevicePostureEvidenceServiceImpl(
            controlRepository, snapshotRepository, evidenceRepository, mapper, keySequenceService,
            keySequenceQueryService, mock(LoggingService.class));

    /**
     * A checked Mac, its snapshot as stored and its evidence as the mapper puts it together.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-22
     */
    private ComplianceDevicePostureInternal aCheckedMacWithItsSnapshotAndEvidence(String serialNumber) {
        ComplianceDevicePostureInternal posture = ComplianceDevicePostureInternal.builder()
                .deviceId(UUID.randomUUID())
                .serialNumber(serialNumber)
                .results(List.of())
                .checkedAt(Instant.parse("2026-12-21T09:00:00Z"))
                .build();
        ComplianceDevicePostureSnapshot snapshot = ComplianceDevicePostureSnapshot.builder()
                .organizationId(organizationId)
                .serialNumber(serialNumber)
                .build();
        ComplianceDevicePostureSnapshot storedSnapshot = ComplianceDevicePostureSnapshot.builder()
                .id(UUID.randomUUID())
                .organizationId(organizationId)
                .serialNumber(serialNumber)
                .build();
        when(mapper.toSnapshot(organizationId, posture)).thenReturn(snapshot);
        when(snapshotRepository.save(snapshot)).thenReturn(storedSnapshot);
        when(mapper.toEvidence(storedSnapshot)).thenReturn(ComplianceEvidence.builder()
                .organizationId(organizationId)
                .type(ComplianceEvidenceType.DEVICE_POSTURE)
                .devicePostureSnapshotId(storedSnapshot.getId())
                .title("Device posture of Mac " + serialNumber)
                .collectedAt(LocalDate.of(2026, 12, 21))
                .build());
        return posture;
    }

    @Nested
    @DisplayName("Recording the checks of an organization's Macs")
    class RecordPostures {

        @Test
        @DisplayName("Each Mac gets a stored snapshot and evidence with the next key, linked to every DEVICES control")
        void everyMac_getsSnapshotAndEvidenceOnEveryDevicesControl() {
            // Arrange: two DEVICES controls, two checked Macs and an evidence counter at 7.
            ComplianceControl laptops = ComplianceControl.builder().id(UUID.randomUUID()).build();
            ComplianceControl encryption = ComplianceControl.builder().id(UUID.randomUUID()).build();
            when(controlRepository.findByOrganizationIdAndCategoryOrderByNumberAsc(organizationId,
                    ComplianceControlCategory.DEVICES)).thenReturn(List.of(laptops, encryption));
            ComplianceDevicePostureInternal first = aCheckedMacWithItsSnapshotAndEvidence("C02TEST0001");
            ComplianceDevicePostureInternal second = aCheckedMacWithItsSnapshotAndEvidence("C02TEST0002");
            when(keySequenceService.nextNumber(organizationId, KeySequenceKind.EVIDENCE)).thenReturn(7, 8);
            when(keySequenceQueryService.getPrefix(organizationId, KeySequenceKind.EVIDENCE)).thenReturn("KEVD");

            // Act
            service.recordPostures(organizationId, List.of(first, second));

            // Assert: two snapshots and two evidence items, keyed in counter order and proving both controls.
            verify(snapshotRepository, times(2)).save(any());
            ArgumentCaptor<ComplianceEvidence> saved = ArgumentCaptor.forClass(ComplianceEvidence.class);
            verify(evidenceRepository, times(2)).save(saved.capture());
            ComplianceEvidence firstEvidence = saved.getAllValues().get(0);
            ComplianceEvidence secondEvidence = saved.getAllValues().get(1);
            assertThat(firstEvidence.getNumber()).isEqualTo(7);
            assertThat(firstEvidence.getKey()).isEqualTo("KEVD-07");
            assertThat(firstEvidence.getTitle()).isEqualTo("Device posture of Mac C02TEST0001");
            assertThat(firstEvidence.getControls()).containsExactlyInAnyOrder(laptops, encryption);
            assertThat(secondEvidence.getNumber()).isEqualTo(8);
            assertThat(secondEvidence.getKey()).isEqualTo("KEVD-08");
            assertThat(secondEvidence.getControls()).containsExactlyInAnyOrder(laptops, encryption);
        }

        @Test
        @DisplayName("Without a DEVICES control the check is still recorded, proving no control yet")
        void noDevicesControl_storesTheEvidenceWithoutControls() {
            // Arrange: no DEVICES control, one checked Mac.
            when(controlRepository.findByOrganizationIdAndCategoryOrderByNumberAsc(organizationId,
                    ComplianceControlCategory.DEVICES)).thenReturn(List.of());
            ComplianceDevicePostureInternal mac = aCheckedMacWithItsSnapshotAndEvidence("C02TEST0001");
            when(keySequenceService.nextNumber(organizationId, KeySequenceKind.EVIDENCE)).thenReturn(1);
            when(keySequenceQueryService.getPrefix(organizationId, KeySequenceKind.EVIDENCE)).thenReturn("KEVD");

            // Act
            service.recordPostures(organizationId, List.of(mac));

            // Assert
            ArgumentCaptor<ComplianceEvidence> saved = ArgumentCaptor.forClass(ComplianceEvidence.class);
            verify(evidenceRepository).save(saved.capture());
            assertThat(saved.getValue().getKey()).isEqualTo("KEVD-01");
            assertThat(saved.getValue().getControls()).isEmpty();
        }

        @Test
        @DisplayName("Without a checked Mac nothing is stored and no number is used")
        void noCheckedMac_storesNothing() {
            // Arrange
            when(controlRepository.findByOrganizationIdAndCategoryOrderByNumberAsc(organizationId,
                    ComplianceControlCategory.DEVICES)).thenReturn(List.of());

            // Act
            service.recordPostures(organizationId, List.of());

            // Assert
            verify(snapshotRepository, never()).save(any());
            verify(evidenceRepository, never()).save(any());
            verify(keySequenceService, never()).nextNumber(any(), any());
        }
    }
}
