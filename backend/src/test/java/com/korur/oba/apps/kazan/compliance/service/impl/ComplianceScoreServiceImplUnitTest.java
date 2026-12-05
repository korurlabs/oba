package com.korur.oba.apps.kazan.compliance.service.impl;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

// 3. Java SDK
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.entity.ComplianceScore;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceControl;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceScoreSnapshot;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceControlCategory;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceControlOutcome;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceScoreLevel;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceScoreSnapshotEventType;
import com.korur.oba.apps.kazan.compliance.repository.ComplianceControlRepository;
import com.korur.oba.apps.kazan.compliance.repository.ComplianceScoreRepository;
import com.korur.oba.apps.kazan.compliance.repository.ComplianceScoreSnapshotRepository;
import com.korur.oba.dojo.exception.internal.infrastructure.InternalServerErrorException;
import com.korur.oba.dojo.logging.service.LoggingService;

@ExtendWith(MockitoExtension.class)
class ComplianceScoreServiceImplUnitTest {

    private static final Instant NOW = Instant.parse("2026-11-25T10:00:00Z");

    private final UUID organizationId = UUID.randomUUID();
    private final UUID performedById = UUID.randomUUID();

    @Mock
    private ComplianceScoreRepository complianceScoreRepository;

    @Mock
    private ComplianceScoreSnapshotRepository snapshotRepository;

    @Mock
    private ComplianceControlRepository controlRepository;

    @Mock
    private LoggingService loggingService;

    private ComplianceScoreServiceImpl service;

    @BeforeEach
    void setUp() {
        service = new ComplianceScoreServiceImpl(complianceScoreRepository, snapshotRepository, controlRepository,
                new ComplianceScoreCalculateServiceImpl(), Clock.fixed(NOW, ZoneOffset.UTC), loggingService);
    }

    private static ComplianceControl control(int weight, ComplianceControlOutcome outcome, ComplianceControlCategory category) {
        return ComplianceControl.builder().weight(weight).outcome(outcome).category(category).build();
    }

    @Nested
    class LockScore {

        @Test
        void insertsTheRowBeforeLockingIt() {
            when(complianceScoreRepository.insertIfAbsent(organizationId)).thenReturn(1);
            when(complianceScoreRepository.findByOrganizationIdForUpdate(organizationId))
                    .thenReturn(Optional.of(ComplianceScore.builder().build()));

            service.lockScore(organizationId);

            InOrder order = inOrder(complianceScoreRepository);
            order.verify(complianceScoreRepository).insertIfAbsent(organizationId);
            order.verify(complianceScoreRepository).findByOrganizationIdForUpdate(organizationId);
        }

        @Test
        void rowStillMissingAfterInsert_throwsInternalServerError() {
            when(complianceScoreRepository.insertIfAbsent(organizationId)).thenReturn(0);
            when(complianceScoreRepository.findByOrganizationIdForUpdate(organizationId)).thenReturn(Optional.empty());

            assertThatThrownBy(() -> service.lockScore(organizationId))
                    .isInstanceOf(InternalServerErrorException.class);
        }
    }

    @Nested
    class Recalculate {

        @Test
        void rowNotLocked_throwsInternalServerErrorAndWritesNothing() {
            when(complianceScoreRepository.findByOrganizationIdForUpdate(organizationId)).thenReturn(Optional.empty());

            assertThatThrownBy(() -> service.recalculate(organizationId,
                    ComplianceScoreSnapshotEventType.CONTROL_CREATED, performedById))
                    .isInstanceOf(InternalServerErrorException.class);

            verify(complianceScoreRepository, never()).save(any());
            verify(snapshotRepository, never()).save(any());
        }

        @Test
        void resultMoved_storesScoreAndWritesOneSnapshot() {
            ComplianceScore row = ComplianceScore.builder().organizationId(organizationId).build();
            when(complianceScoreRepository.findByOrganizationIdForUpdate(organizationId)).thenReturn(Optional.of(row));
            when(controlRepository.findByOrganizationIdOrderByCategoryAscSortOrderAscNameAsc(organizationId))
                    .thenReturn(List.of(control(1, ComplianceControlOutcome.PASS, ComplianceControlCategory.DEVICES),
                            control(1, ComplianceControlOutcome.FAIL, ComplianceControlCategory.DEVICES)));

            service.recalculate(organizationId, ComplianceScoreSnapshotEventType.CONTROL_OUTCOME_CHANGED, performedById);

            assertThat(row.getScorePercentage()).isEqualTo(50);
            assertThat(row.getScoreLevel()).isEqualTo(ComplianceScoreLevel.MEDIUM);
            assertThat(row.getLastCalculatedAt()).isEqualTo(NOW);
            verify(complianceScoreRepository).save(row);
            ArgumentCaptor<ComplianceScoreSnapshot> captor = ArgumentCaptor.forClass(ComplianceScoreSnapshot.class);
            verify(snapshotRepository).save(captor.capture());
            ComplianceScoreSnapshot snapshot = captor.getValue();
            assertThat(snapshot.getOrganizationId()).isEqualTo(organizationId);
            assertThat(snapshot.getScorePercentage()).isEqualTo(50);
            assertThat(snapshot.getScoreLevel()).isEqualTo(ComplianceScoreLevel.MEDIUM);
            assertThat(snapshot.getEventType()).isEqualTo(ComplianceScoreSnapshotEventType.CONTROL_OUTCOME_CHANGED);
            assertThat(snapshot.getPerformedById()).isEqualTo(performedById);
            assertThat(snapshot.getTakenAt()).isEqualTo(NOW);
        }

        @Test
        void resultUnchanged_refreshesTheTimestampButWritesNoSnapshot() {
            ComplianceScore row = ComplianceScore.builder().organizationId(organizationId).scorePercentage(100)
                    .scoreLevel(ComplianceScoreLevel.MINIMAL)
                    .lastCalculatedAt(NOW.minusSeconds(3600)).build();
            when(complianceScoreRepository.findByOrganizationIdForUpdate(organizationId)).thenReturn(Optional.of(row));
            when(controlRepository.findByOrganizationIdOrderByCategoryAscSortOrderAscNameAsc(organizationId))
                    .thenReturn(List.of(control(5, ComplianceControlOutcome.PASS, ComplianceControlCategory.DEVICES)));

            service.recalculate(organizationId, ComplianceScoreSnapshotEventType.CONTROL_UPDATED, performedById);

            assertThat(row.getLastCalculatedAt()).isEqualTo(NOW);
            verify(snapshotRepository, never()).save(any());
        }

        @Test
        void onlyTheCategorySplitMoved_writesNoSnapshot() {
            ComplianceScore row = ComplianceScore.builder().organizationId(organizationId).scorePercentage(50)
                    .scoreLevel(ComplianceScoreLevel.MEDIUM).lastCalculatedAt(NOW).build();
            when(complianceScoreRepository.findByOrganizationIdForUpdate(organizationId)).thenReturn(Optional.of(row));
            // Same overall 50, now split over two categories.
            when(controlRepository.findByOrganizationIdOrderByCategoryAscSortOrderAscNameAsc(organizationId))
                    .thenReturn(List.of(control(1, ComplianceControlOutcome.PASS, ComplianceControlCategory.COMPLIANCE),
                            control(1, ComplianceControlOutcome.FAIL, ComplianceControlCategory.DEVICES)));

            service.recalculate(organizationId, ComplianceScoreSnapshotEventType.CONTROL_UPDATED, performedById);

            verify(snapshotRepository, never()).save(any());
        }

        @Test
        void lastControlDeleted_goesToUnknownAndWritesASnapshot() {
            ComplianceScore row = ComplianceScore.builder().organizationId(organizationId).scorePercentage(80)
                    .scoreLevel(ComplianceScoreLevel.LOW).lastCalculatedAt(NOW).build();
            when(complianceScoreRepository.findByOrganizationIdForUpdate(organizationId)).thenReturn(Optional.of(row));
            when(controlRepository.findByOrganizationIdOrderByCategoryAscSortOrderAscNameAsc(organizationId))
                    .thenReturn(List.of());

            service.recalculate(organizationId, ComplianceScoreSnapshotEventType.CONTROL_DELETED, performedById);

            assertThat(row.getScoreLevel()).isEqualTo(ComplianceScoreLevel.UNKNOWN);
            assertThat(row.getScorePercentage()).isZero();
            ArgumentCaptor<ComplianceScoreSnapshot> captor = ArgumentCaptor.forClass(ComplianceScoreSnapshot.class);
            verify(snapshotRepository).save(captor.capture());
            assertThat(captor.getValue().getEventType()).isEqualTo(ComplianceScoreSnapshotEventType.CONTROL_DELETED);
        }
    }
}
