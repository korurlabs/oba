package com.korur.oba.apps.kazan.compliance.service.impl;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mapstruct.factory.Mappers;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

// 3. Java SDK
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.backup.entity.BackupRun;
import com.korur.oba.apps.kazan.compliance.dto.request.ComplianceEvidenceControlsRequest;
import com.korur.oba.apps.kazan.compliance.dto.request.ComplianceEvidenceRequest;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceControl;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceEvidence;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceEvidenceType;
import com.korur.oba.apps.kazan.compliance.mapper.ComplianceEvidenceMapper;
import com.korur.oba.apps.kazan.compliance.repository.ComplianceEvidenceRepository;
import com.korur.oba.apps.kazan.compliance.service.ComplianceEvidenceQueryService;
import com.korur.oba.apps.kazan.compliance.service.ComplianceSettingQueryService;
import com.korur.oba.apps.kazan.compliance.service.ComplianceSettingService;
import com.korur.oba.apps.kazan.compliance.validator.ComplianceEvidenceValidator;
import com.korur.oba.apps.kazan.exception.ExceptionDomainKazanError;
import com.korur.oba.apps.kazan.pullrequest.entity.PullRequestShare;
import com.korur.oba.apps.kazan.ticket.entity.Ticket;
import com.korur.oba.dojo.exception.internal.business.ValidationException;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.storage.enums.common.StorageEntityType;
import com.korur.oba.shrine.storage.service.attachment.AttachmentService;

/**
 * The evidence writes: the request is checked before any lookup, exactly the source of
 * the type is set (checked against the organization) and the others cleared, a new
 * item gets its number, key and collector before its first flush, and a delete removes
 * the attached files first.
 */
@ExtendWith(MockitoExtension.class)
class ComplianceEvidenceServiceImplUnitTest {

    private static final LocalDate COLLECTED = LocalDate.of(2026, 12, 5);

    private final UUID organizationId = UUID.randomUUID();
    private final UUID evidenceId = UUID.randomUUID();
    private final UUID sourceId = UUID.randomUUID();
    private final User user = User.builder().id(UUID.randomUUID()).build();

    @Mock
    private ComplianceEvidenceRepository evidenceRepository;

    @Mock
    private ComplianceEvidenceValidator evidenceValidator;

    @Mock
    private ComplianceEvidenceQueryService evidenceQueryService;

    @Mock
    private ComplianceSettingService settingService;

    @Mock
    private ComplianceSettingQueryService settingQueryService;

    @Mock
    private AttachmentService attachmentService;

    @Mock
    private LoggingService loggingService;

    private ComplianceEvidenceServiceImpl service;

    @BeforeEach
    void setUp() {
        service = new ComplianceEvidenceServiceImpl(evidenceRepository,
                Mappers.getMapper(ComplianceEvidenceMapper.class), evidenceValidator, evidenceQueryService,
                settingService, settingQueryService, attachmentService, loggingService);
        lenient().when(evidenceRepository.saveAndFlush(any(ComplianceEvidence.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));
    }

    private static ComplianceEvidenceRequest request(ComplianceEvidenceType type, UUID pullRequestId, UUID ticketId,
                                                     UUID backupRunId) {
        return new ComplianceEvidenceRequest(" Audit logs ", null, type, pullRequestId, ticketId, backupRunId,
                COLLECTED, null);
    }

    private ComplianceEvidence saved() {
        ArgumentCaptor<ComplianceEvidence> captor = ArgumentCaptor.forClass(ComplianceEvidence.class);
        verify(evidenceRepository).saveAndFlush(captor.capture());
        return captor.getValue();
    }

    @Nested
    class CreateEvidence {

        @Test
        void pullRequestEvidence_setsTheShareKeyAndCollectorBeforeTheFlush() {
            PullRequestShare share = PullRequestShare.builder().id(sourceId).build();
            ComplianceEvidenceRequest request = request(ComplianceEvidenceType.PULL_REQUEST, sourceId, null, null);
            when(evidenceValidator.ensurePullRequestShare(organizationId, sourceId)).thenReturn(share);
            when(settingService.nextEvidenceNumber(organizationId)).thenReturn(9);
            when(settingQueryService.getEvidenceKeyPrefix(organizationId)).thenReturn("EVD");

            service.createEvidence(user, organizationId, request);

            ComplianceEvidence evidence = saved();
            assertThat(evidence.getOrganizationId()).isEqualTo(organizationId);
            assertThat(evidence.getNumber()).isEqualTo(9);
            assertThat(evidence.getKey()).isEqualTo("EVD-09");
            assertThat(evidence.getTitle()).isEqualTo("Audit logs");
            assertThat(evidence.getPullRequest()).isSameAs(share);
            assertThat(evidence.getTicket()).isNull();
            assertThat(evidence.getBackupRun()).isNull();
            assertThat(evidence.getCollectedBy()).isSameAs(user);
            assertThat(evidence.getCreatedBy()).isSameAs(user);
            assertThat(evidence.getUpdatedBy()).isSameAs(user);
            InOrder order = inOrder(evidenceValidator, settingService, evidenceRepository, evidenceQueryService);
            order.verify(evidenceValidator).validateSourceMatchesType(request);
            order.verify(evidenceValidator).validateValidity(COLLECTED, null);
            order.verify(evidenceValidator).ensurePullRequestShare(organizationId, sourceId);
            order.verify(settingService).nextEvidenceNumber(organizationId);
            order.verify(evidenceRepository).saveAndFlush(evidence);
            order.verify(evidenceQueryService).toResponse(organizationId, evidence);
        }

        @Test
        void ticketEvidence_setsTheTicket() {
            Ticket ticket = Ticket.builder().id(sourceId).build();
            when(evidenceValidator.ensureTicket(organizationId, sourceId)).thenReturn(ticket);
            when(settingQueryService.getEvidenceKeyPrefix(organizationId)).thenReturn("EVD");

            service.createEvidence(user, organizationId, request(ComplianceEvidenceType.TICKET, null, sourceId, null));

            assertThat(saved().getTicket()).isSameAs(ticket);
        }

        @Test
        void fileEvidence_looksUpNoSource() {
            when(settingQueryService.getEvidenceKeyPrefix(organizationId)).thenReturn("EVD");

            service.createEvidence(user, organizationId, request(ComplianceEvidenceType.FILE, null, null, null));

            ComplianceEvidence evidence = saved();
            assertThat(evidence.getPullRequest()).isNull();
            assertThat(evidence.getTicket()).isNull();
            assertThat(evidence.getBackupRun()).isNull();
            verify(evidenceValidator, never()).ensurePullRequestShare(any(), any());
            verify(evidenceValidator, never()).ensureTicket(any(), any());
            verify(evidenceValidator, never()).ensureBackupRun(any(), any());
        }

        @Test
        void sourceOfAnotherType_isRefusedBeforeANumberIsIssued() {
            ComplianceEvidenceRequest request = request(ComplianceEvidenceType.FILE, sourceId, null, null);
            doThrow(new ValidationException(ExceptionDomainKazanError.VAL_COMPLIANCE_EVIDENCE_SOURCE_INVALID,
                    Map.of())).when(evidenceValidator).validateSourceMatchesType(request);

            assertThatThrownBy(() -> service.createEvidence(user, organizationId, request))
                    .isInstanceOf(ValidationException.class);

            verify(settingService, never()).nextEvidenceNumber(organizationId);
            verify(evidenceRepository, never()).saveAndFlush(any());
        }
    }

    @Nested
    class UpdateEvidence {

        @Test
        void newType_replacesTheSourceAndClearsTheOldOne() {
            ComplianceEvidence evidence = ComplianceEvidence.builder().id(evidenceId).organizationId(organizationId)
                    .key("EVD-01").type(ComplianceEvidenceType.PULL_REQUEST)
                    .pullRequest(PullRequestShare.builder().id(UUID.randomUUID()).build()).build();
            BackupRun run = BackupRun.builder().id(sourceId).build();
            when(evidenceValidator.ensureEvidenceExists(organizationId, evidenceId)).thenReturn(evidence);
            when(evidenceValidator.ensureBackupRun(organizationId, sourceId)).thenReturn(run);

            service.updateEvidence(user, organizationId, evidenceId,
                    request(ComplianceEvidenceType.BACKUP_RUN, null, null, sourceId));

            ComplianceEvidence updated = saved();
            assertThat(updated.getType()).isEqualTo(ComplianceEvidenceType.BACKUP_RUN);
            assertThat(updated.getBackupRun()).isSameAs(run);
            assertThat(updated.getPullRequest()).isNull();
            assertThat(updated.getKey()).isEqualTo("EVD-01");
            assertThat(updated.getUpdatedBy()).isSameAs(user);
        }
    }

    @Nested
    class DeleteEvidence {

        @Test
        void evidenceOfTheOrganization_dropsItsFilesThenTheRow() {
            ComplianceEvidence evidence = ComplianceEvidence.builder().id(evidenceId).build();
            when(evidenceValidator.ensureEvidenceExists(organizationId, evidenceId)).thenReturn(evidence);

            service.deleteEvidence(user, organizationId, evidenceId);

            InOrder order = inOrder(attachmentService, evidenceRepository);
            order.verify(attachmentService).deleteAttachmentsByEntity(StorageEntityType.EVIDENCE, evidenceId);
            order.verify(evidenceRepository).delete(evidence);
            order.verify(evidenceRepository).flush();
        }
    }

    @Nested
    class SetEvidenceControls {

        @Test
        void controlsOfTheOrganization_replaceTheLinks() {
            ComplianceEvidence evidence = ComplianceEvidence.builder().id(evidenceId).build();
            evidence.getControls().add(ComplianceControl.builder().id(UUID.randomUUID()).build());
            ComplianceControl control = ComplianceControl.builder().id(UUID.randomUUID()).build();
            when(evidenceValidator.ensureEvidenceExists(organizationId, evidenceId)).thenReturn(evidence);
            when(evidenceValidator.ensureControlsExist(organizationId, List.of(control.getId())))
                    .thenReturn(List.of(control));

            service.setEvidenceControls(user, organizationId, evidenceId,
                    new ComplianceEvidenceControlsRequest(List.of(control.getId())));

            assertThat(saved().getControls()).containsExactly(control);
            assertThat(evidence.getUpdatedBy()).isSameAs(user);
            verify(evidenceQueryService).toResponse(organizationId, evidence);
        }
    }
}
