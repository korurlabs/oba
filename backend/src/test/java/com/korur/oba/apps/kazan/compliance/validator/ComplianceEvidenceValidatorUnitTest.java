package com.korur.oba.apps.kazan.compliance.validator;

// 1. Framework-level
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.InOrder;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

// 3. Java SDK
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.backup.entity.BackupRun;
import com.korur.oba.apps.kazan.backup.service.BackupRunQueryService;
import com.korur.oba.apps.kazan.board.entity.Board;
import com.korur.oba.apps.kazan.compliance.constant.ComplianceEvidenceConstant;
import com.korur.oba.apps.kazan.compliance.dto.request.ComplianceEvidenceRequest;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceControl;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceEvidence;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceEvidenceType;
import com.korur.oba.apps.kazan.compliance.repository.ComplianceControlRepository;
import com.korur.oba.apps.kazan.compliance.repository.ComplianceEvidenceRepository;
import com.korur.oba.apps.kazan.exception.ExceptionDomainKazanError;
import com.korur.oba.apps.kazan.pullrequest.entity.PullRequestShare;
import com.korur.oba.apps.kazan.pullrequest.service.PullRequestShareQueryService;
import com.korur.oba.apps.kazan.ticket.entity.Ticket;
import com.korur.oba.apps.kazan.ticket.service.TicketQueryService;
import com.korur.oba.dojo.exception.internal.business.NotFoundException;
import com.korur.oba.dojo.exception.internal.business.ValidationException;
import com.korur.oba.dojo.exception.internal.infrastructure.ApplicationException;
import com.korur.oba.dojo.logging.service.LoggingService;

/**
 * The evidence rules: lookups never leak another organization's evidence, the
 * request names exactly the source of its type, every source and control belongs to
 * the organization, and valid_until is never before collected_at.
 */
@ExtendWith(MockitoExtension.class)
class ComplianceEvidenceValidatorUnitTest {

    private static final LocalDate COLLECTED = LocalDate.of(2026, 12, 1);

    private final UUID organizationId = UUID.randomUUID();
    private final UUID evidenceId = UUID.randomUUID();
    private final UUID sourceId = UUID.randomUUID();

    @Mock
    private ComplianceEvidenceRepository evidenceRepository;

    @Mock
    private ComplianceControlRepository controlRepository;

    @Mock
    private PullRequestShareQueryService pullRequestShareQueryService;

    @Mock
    private TicketQueryService ticketQueryService;

    @Mock
    private BackupRunQueryService backupRunQueryService;

    @Mock
    private LoggingService loggingService;

    @InjectMocks
    private ComplianceEvidenceValidator validator;

    private static void assertCode(Throwable exception, ExceptionDomainKazanError error) {
        assertThat(((ApplicationException) exception).getErrorCode()).isEqualTo(error.getCode());
    }

    private static ComplianceEvidenceRequest request(ComplianceEvidenceType type, UUID pullRequestId, UUID ticketId,
                                                     UUID backupRunId) {
        return new ComplianceEvidenceRequest("Title", null, type, pullRequestId, ticketId, backupRunId, COLLECTED,
                null);
    }

    @Nested
    class EnsureEvidenceExists {

        @Test
        void evidenceOfTheOrganization_returnsIt() {
            ComplianceEvidence evidence = ComplianceEvidence.builder().id(evidenceId).build();
            when(evidenceRepository.findByIdAndOrganizationId(evidenceId, organizationId))
                    .thenReturn(Optional.of(evidence));

            assertThat(validator.ensureEvidenceExists(organizationId, evidenceId)).isSameAs(evidence);
        }

        @Test
        void evidenceOfAnotherOrganization_throwsNotFound() {
            when(evidenceRepository.findByIdAndOrganizationId(evidenceId, organizationId))
                    .thenReturn(Optional.empty());

            assertThatThrownBy(() -> validator.ensureEvidenceExists(organizationId, evidenceId))
                    .isInstanceOf(NotFoundException.class)
                    .satisfies(exception -> assertCode(exception,
                            ExceptionDomainKazanError.NOT_COMPLIANCE_EVIDENCE_FOUND));
        }

        @Test
        void byIdWithoutEvidence_throwsNotFound() {
            when(evidenceRepository.findById(evidenceId)).thenReturn(Optional.empty());

            assertThatThrownBy(() -> validator.ensureEvidenceExistsById(evidenceId))
                    .isInstanceOf(NotFoundException.class)
                    .satisfies(exception -> assertCode(exception,
                            ExceptionDomainKazanError.NOT_COMPLIANCE_EVIDENCE_FOUND));
        }

        @Test
        void byIdOfAnyOrganization_returnsIt() {
            ComplianceEvidence evidence = ComplianceEvidence.builder().id(evidenceId).build();
            when(evidenceRepository.findById(evidenceId)).thenReturn(Optional.of(evidence));

            assertThat(validator.ensureEvidenceExistsById(evidenceId)).isSameAs(evidence);
        }
    }

    @Nested
    class ValidateValidity {

        @Test
        void noEndOrAnEndFromTheCollectionDay_passes() {
            assertThatCode(() -> validator.validateValidity(COLLECTED, null)).doesNotThrowAnyException();
            assertThatCode(() -> validator.validateValidity(COLLECTED, COLLECTED)).doesNotThrowAnyException();
        }

        @Test
        void endBeforeTheCollectionDay_throwsValidation() {
            assertThatThrownBy(() -> validator.validateValidity(COLLECTED, COLLECTED.minusDays(1)))
                    .isInstanceOf(ValidationException.class)
                    .satisfies(exception -> assertCode(exception,
                            ExceptionDomainKazanError.VAL_COMPLIANCE_EVIDENCE_VALIDITY_INVALID));
        }
    }

    @Nested
    class ValidateSourceMatchesType {

        private final UUID id = UUID.randomUUID();

        @Test
        void exactlyTheSourceOfTheType_passes() {
            assertThatCode(() -> validator.validateSourceMatchesType(
                    request(ComplianceEvidenceType.PULL_REQUEST, id, null, null))).doesNotThrowAnyException();
            assertThatCode(() -> validator.validateSourceMatchesType(
                    request(ComplianceEvidenceType.TICKET, null, id, null))).doesNotThrowAnyException();
            assertThatCode(() -> validator.validateSourceMatchesType(
                    request(ComplianceEvidenceType.BACKUP_RUN, null, null, id))).doesNotThrowAnyException();
            assertThatCode(() -> validator.validateSourceMatchesType(
                    request(ComplianceEvidenceType.FILE, null, null, null))).doesNotThrowAnyException();
        }

        @ParameterizedTest
        @CsvSource({"PULL_REQUEST, false, false, false", "PULL_REQUEST, true, true, false",
                "TICKET, true, false, false", "BACKUP_RUN, false, false, false", "FILE, false, false, true"})
        void anotherSourceOrNone_throwsValidation(ComplianceEvidenceType type, boolean pullRequest, boolean ticket,
                                                  boolean backupRun) {
            ComplianceEvidenceRequest request = request(type, idIf(pullRequest), idIf(ticket), idIf(backupRun));

            assertThatThrownBy(() -> validator.validateSourceMatchesType(request))
                    .isInstanceOfSatisfying(ValidationException.class, exception -> {
                        assertCode(exception, ExceptionDomainKazanError.VAL_COMPLIANCE_EVIDENCE_SOURCE_INVALID);
                        assertThat(exception.getErrorValues())
                                .isEqualTo(Map.of(ComplianceEvidenceConstant.FIELD_TYPE, type));
                    });
        }

        private UUID idIf(boolean given) {
            if (given) {
                return id;
            }
            return null;
        }
    }

    @Nested
    class Sources {

        @Test
        void shareOfTheOrganization_returnsIt() {
            PullRequestShare share = PullRequestShare.builder().id(sourceId).build();
            when(pullRequestShareQueryService.findShare(organizationId, sourceId)).thenReturn(Optional.of(share));

            assertThat(validator.ensurePullRequestShare(organizationId, sourceId)).isSameAs(share);
        }

        @Test
        void shareOfAnotherOrganization_throwsValidation() {
            when(pullRequestShareQueryService.findShare(organizationId, sourceId)).thenReturn(Optional.empty());

            assertThatThrownBy(() -> validator.ensurePullRequestShare(organizationId, sourceId))
                    .isInstanceOfSatisfying(ValidationException.class, exception -> {
                        assertCode(exception, ExceptionDomainKazanError.VAL_COMPLIANCE_EVIDENCE_SOURCE_INVALID);
                        assertThat(exception.getErrorValues()).isEqualTo(Map.of(
                                ComplianceEvidenceConstant.FIELD_TYPE, ComplianceEvidenceType.PULL_REQUEST,
                                ComplianceEvidenceConstant.FIELD_SOURCE_ID, sourceId));
                    });
        }

        @Test
        void ticketOnABoardOfTheOrganization_returnsIt() {
            Ticket ticket = Ticket.builder().id(sourceId)
                    .board(Board.builder().organizationId(organizationId).build()).build();
            when(ticketQueryService.findEntityById(sourceId)).thenReturn(Optional.of(ticket));

            assertThat(validator.ensureTicket(organizationId, sourceId)).isSameAs(ticket);
        }

        @Test
        void ticketOnABoardOfAnotherOrganization_throwsValidation() {
            Ticket ticket = Ticket.builder().id(sourceId)
                    .board(Board.builder().organizationId(UUID.randomUUID()).build()).build();
            when(ticketQueryService.findEntityById(sourceId)).thenReturn(Optional.of(ticket));

            assertThatThrownBy(() -> validator.ensureTicket(organizationId, sourceId))
                    .isInstanceOf(ValidationException.class)
                    .satisfies(exception -> assertCode(exception,
                            ExceptionDomainKazanError.VAL_COMPLIANCE_EVIDENCE_SOURCE_INVALID));
        }

        @Test
        void missingTicket_throwsValidation() {
            when(ticketQueryService.findEntityById(sourceId)).thenReturn(Optional.empty());

            assertThatThrownBy(() -> validator.ensureTicket(organizationId, sourceId))
                    .isInstanceOf(ValidationException.class);
        }

        @Test
        void runOfTheOrganization_locksItsSourceThenReadsTheRunAgainAndReturnsIt() {
            UUID backupSourceId = UUID.randomUUID();
            BackupRun run = BackupRun.builder().id(sourceId).sourceId(backupSourceId).build();
            when(backupRunQueryService.findRun(organizationId, sourceId)).thenReturn(Optional.of(run));
            when(backupRunQueryService.lockLiveSource(organizationId, backupSourceId)).thenReturn(true);

            assertThat(validator.ensureBackupRun(organizationId, sourceId)).isSameAs(run);

            InOrder order = inOrder(backupRunQueryService);
            order.verify(backupRunQueryService).findRun(organizationId, sourceId);
            order.verify(backupRunQueryService).lockLiveSource(organizationId, backupSourceId);
            order.verify(backupRunQueryService).findRun(organizationId, sourceId);
        }

        @Test
        void runHiddenByADeleteThatFinishedDuringTheLockWait_throwsValidation() {
            UUID backupSourceId = UUID.randomUUID();
            BackupRun run = BackupRun.builder().id(sourceId).sourceId(backupSourceId).build();
            when(backupRunQueryService.findRun(organizationId, sourceId))
                    .thenReturn(Optional.of(run))
                    .thenReturn(Optional.empty());
            when(backupRunQueryService.lockLiveSource(organizationId, backupSourceId)).thenReturn(true);

            assertThatThrownBy(() -> validator.ensureBackupRun(organizationId, sourceId))
                    .isInstanceOf(ValidationException.class)
                    .satisfies(exception -> assertCode(exception,
                            ExceptionDomainKazanError.VAL_COMPLIANCE_EVIDENCE_SOURCE_INVALID));
        }

        @Test
        void sourceDeletedBeforeTheLock_throwsValidation() {
            UUID backupSourceId = UUID.randomUUID();
            BackupRun run = BackupRun.builder().id(sourceId).sourceId(backupSourceId).build();
            when(backupRunQueryService.findRun(organizationId, sourceId)).thenReturn(Optional.of(run));
            when(backupRunQueryService.lockLiveSource(organizationId, backupSourceId)).thenReturn(false);

            assertThatThrownBy(() -> validator.ensureBackupRun(organizationId, sourceId))
                    .isInstanceOf(ValidationException.class)
                    .satisfies(exception -> assertCode(exception,
                            ExceptionDomainKazanError.VAL_COMPLIANCE_EVIDENCE_SOURCE_INVALID));
        }

        @Test
        void runOfAnotherOrganization_throwsValidationWithoutLocking() {
            when(backupRunQueryService.findRun(organizationId, sourceId)).thenReturn(Optional.empty());

            assertThatThrownBy(() -> validator.ensureBackupRun(organizationId, sourceId))
                    .isInstanceOf(ValidationException.class)
                    .satisfies(exception -> assertCode(exception,
                            ExceptionDomainKazanError.VAL_COMPLIANCE_EVIDENCE_SOURCE_INVALID));
            verify(backupRunQueryService, never()).lockLiveSource(any(), any());
        }
    }

    @Nested
    class EnsureControlsExist {

        @Test
        void noIds_returnsNone() {
            assertThat(validator.ensureControlsExist(organizationId, List.of())).isEmpty();
        }

        @Test
        void controlsOfTheOrganization_returnsThem() {
            UUID id = UUID.randomUUID();
            ComplianceControl control = ComplianceControl.builder().id(id).build();
            when(controlRepository.findByOrganizationIdAndIdInOrderByNumberAsc(eq(organizationId), anyCollection()))
                    .thenReturn(List.of(control));

            assertThat(validator.ensureControlsExist(organizationId, List.of(id))).containsExactly(control);
        }

        @Test
        void aControlOfAnotherOrganization_throwsValidationNamingIt() {
            UUID foreign = UUID.randomUUID();
            when(controlRepository.findByOrganizationIdAndIdInOrderByNumberAsc(eq(organizationId), anyCollection()))
                    .thenReturn(List.of());

            assertThatThrownBy(() -> validator.ensureControlsExist(organizationId, List.of(foreign)))
                    .isInstanceOfSatisfying(ValidationException.class, exception -> {
                        assertCode(exception, ExceptionDomainKazanError.VAL_COMPLIANCE_CONTROL_NOT_FOUND);
                        assertThat(exception.getErrorValues()).isEqualTo(
                                Map.of(ComplianceEvidenceConstant.FIELD_CONTROL_IDS, List.of(foreign)));
                    });
        }
    }
}
