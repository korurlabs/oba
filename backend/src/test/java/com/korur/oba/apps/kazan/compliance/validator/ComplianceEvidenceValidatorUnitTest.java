package com.korur.oba.apps.kazan.compliance.validator;

// 1. Framework-level
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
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
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

// 3. Java SDK
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.backup.entity.BackupRun;
import com.korur.oba.apps.kazan.backup.enums.BackupRunStatus;
import com.korur.oba.apps.kazan.backup.service.BackupRunQueryService;
import com.korur.oba.apps.kazan.compliance.constant.ComplianceEvidenceConstant;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceControl;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceEvidence;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceEvidenceType;
import com.korur.oba.apps.kazan.compliance.repository.ComplianceControlRepository;
import com.korur.oba.apps.kazan.compliance.repository.ComplianceEvidenceRepository;
import com.korur.oba.apps.kazan.exception.ExceptionDomainKazanError;
import com.korur.oba.apps.kazan.pullrequest.entity.PullRequestShare;
import com.korur.oba.apps.kazan.pullrequest.service.PullRequestShareQueryService;
import com.korur.oba.apps.kazan.ticket.entity.Ticket;
import com.korur.oba.apps.kazan.ticket.enums.TicketType;
import com.korur.oba.apps.kazan.ticket.service.TicketQueryService;
import com.korur.oba.dojo.exception.internal.business.ConflictException;
import com.korur.oba.dojo.exception.internal.business.NotFoundException;
import com.korur.oba.dojo.exception.internal.business.ValidationException;
import com.korur.oba.dojo.exception.internal.infrastructure.ApplicationException;
import com.korur.oba.dojo.logging.service.LoggingService;

/**
 * Purpose:
 * Pins the evidence rules: lookups never leak another organization's evidence, the request names exactly the source of
 * its type, every source and control belongs to the organization, a backup run source is locked and read again, and the
 * end of validity is never before the collection day.
 *
 * Bigger picture:
 * Evidence is what an organization shows an ISO/IEC 27001 auditor to prove a control works; the validator keeps these
 * rules in one place, so the evidence services only orchestrate.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-06
 * @updated 2026-12-07
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("Evidence rules of the compliance register")
class ComplianceEvidenceValidatorUnitTest {

    // The collection day the validity checks compare against.
    private static final LocalDate COLLECTED = LocalDate.of(2026, 12, 1);

    // The organization the request acts in.
    private final UUID organizationId = UUID.randomUUID();

    // The evidence item every lookup asks for.
    private final UUID evidenceId = UUID.randomUUID();

    // The ID of the pull request share, ticket or backup run named as the source.
    private final UUID sourceId = UUID.randomUUID();

    // Answers the evidence lookups.
    @Mock
    private ComplianceEvidenceRepository evidenceRepository;

    // Answers which controls of the organization exist.
    @Mock
    private ComplianceControlRepository controlRepository;

    // Answers the pull request share lookup within the organization.
    @Mock
    private PullRequestShareQueryService pullRequestShareQueryService;

    // Answers the ticket lookup; its board tells the organization.
    @Mock
    private TicketQueryService ticketQueryService;

    // Answers the backup run lookup and takes the lock on its source row.
    @Mock
    private BackupRunQueryService backupRunQueryService;

    // Takes the refusal logs, which the tests do not check.
    @Mock
    private LoggingService loggingService;

    // The validator under test, built with the mocks above.
    @InjectMocks
    private ComplianceEvidenceValidator validator;

    /**
     * Purpose:
     * Checks that the exception carries the expected Kazan error code.
     *
     * Bigger picture:
     * Clients map the error code to their message, so each refusal must answer the code the API documents.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param exception the exception the validator threw
     * @param error the error whose code is expected
     */
    private static void assertCode(Throwable exception, ExceptionDomainKazanError error) {
        assertThat(((ApplicationException) exception).getErrorCode()).isEqualTo(error.getCode());
    }

    /**
     * Purpose:
     * Builds the evidence item every lookup asks for.
     *
     * Bigger picture:
     * The lookups compare the item they get with this one.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-07
     * @updated 2026-12-07
     * @return the evidence item with the shared ID
     */
    private ComplianceEvidence anEvidenceItem() {
        return ComplianceEvidence.builder().id(evidenceId).build();
    }

    /**
     * Purpose:
     * Builds the backup run the citation names, taken from the given backup source.
     *
     * Bigger picture:
     * The citation locks the run's backup source, so each case needs to know which source that is.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-07
     * @updated 2026-12-07
     * @param backupSourceId the backup source the run belongs to
     * @return the backup run with the shared source ID
     */
    private BackupRun aBackupRunOf(UUID backupSourceId) {
        return BackupRun.builder().id(sourceId).sourceId(backupSourceId).status(BackupRunStatus.COMPLETED).build();
    }

    /**
     * Purpose:
     * Groups the evidence lookup by ID within the organization.
     *
     * Bigger picture:
     * The organization lookup guards the evidence endpoints, so it decides whether another organization's evidence
     * can leak.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-07
     */
    @Nested
    @DisplayName("Looking up one evidence item of the organization")
    class EnsureEvidenceExists {

        /**
         * Purpose:
         * Checks that evidence of the organization is returned as stored.
         *
         * Bigger picture:
         * Callers work on the entity the lookup returns, so it must be the stored one.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-06
         * @updated 2026-12-07
         */
        @Test
        @DisplayName("An evidence item of the organization is returned as stored")
        void evidenceOfTheOrganization_isReturnedAsStored() {
            // Arrange: the organization owns the evidence item.
            ComplianceEvidence storedEvidence = anEvidenceItem();
            when(evidenceRepository.findByIdAndOrganizationId(evidenceId, organizationId))
                    .thenReturn(Optional.of(storedEvidence));

            // Act: an evidence endpoint looks the item up.
            ComplianceEvidence foundEvidence = validator.ensureEvidenceExists(organizationId, evidenceId);

            // Assert: the stored evidence item comes back.
            assertThat(foundEvidence).isSameAs(storedEvidence);
        }

        /**
         * Purpose:
         * Checks that evidence the organization does not own answers not found (KAZ_NOT_028).
         *
         * Bigger picture:
         * Answering not found instead of forbidden keeps another organization's evidence invisible.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-06
         * @updated 2026-12-07
         */
        @Test
        @DisplayName("An evidence item the organization does not own reads as missing")
        void evidenceOfAnotherOrganization_readsAsMissing() {
            // Arrange: the organization has no evidence item with the ID.
            when(evidenceRepository.findByIdAndOrganizationId(evidenceId, organizationId))
                    .thenReturn(Optional.empty());

            // Act and Assert: the lookup answers not found with the evidence code.
            assertThatThrownBy(() -> validator.ensureEvidenceExists(organizationId, evidenceId))
                    .isInstanceOf(NotFoundException.class)
                    .satisfies(exception -> assertCode(exception,
                            ExceptionDomainKazanError.NOT_COMPLIANCE_EVIDENCE_FOUND));
        }

    }

    /**
     * Purpose:
     * Groups the evidence lookup by ID alone.
     *
     * Bigger picture:
     * The lookup by ID alone serves the attachment access check, which resolves the organization itself.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-07
     */
    @Nested
    @DisplayName("Looking up an evidence item by ID alone for the attachment access check")
    class EnsureEvidenceExistsById {

        /**
         * Purpose:
         * Checks that the lookup by ID alone answers not found when no live evidence has the ID.
         *
         * Bigger picture:
         * A deleted evidence item must not expose its files through the attachment endpoints.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-06
         * @updated 2026-12-07
         */
        @Test
        @DisplayName("An ID no live evidence item has reads as missing")
        void noLiveEvidence_readsAsMissing() {
            // Arrange: no live evidence item has the ID.
            when(evidenceRepository.findById(evidenceId)).thenReturn(Optional.empty());

            // Act and Assert: the lookup answers not found with the evidence code.
            assertThatThrownBy(() -> validator.ensureEvidenceExistsById(evidenceId))
                    .isInstanceOf(NotFoundException.class)
                    .satisfies(exception -> assertCode(exception,
                            ExceptionDomainKazanError.NOT_COMPLIANCE_EVIDENCE_FOUND));
        }

        /**
         * Purpose:
         * Checks that the lookup by ID alone returns the evidence item.
         *
         * Bigger picture:
         * The attachment access check then compares the item's organization with the caller's.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-06
         * @updated 2026-12-07
         */
        @Test
        @DisplayName("A live evidence item of any organization is returned as stored")
        void liveEvidenceOfAnyOrganization_isReturnedAsStored() {
            // Arrange: a live evidence item has the ID.
            ComplianceEvidence storedEvidence = anEvidenceItem();
            when(evidenceRepository.findById(evidenceId)).thenReturn(Optional.of(storedEvidence));

            // Act: the attachment access check looks the item up.
            ComplianceEvidence foundEvidence = validator.ensureEvidenceExistsById(evidenceId);

            // Assert: the stored evidence item comes back.
            assertThat(foundEvidence).isSameAs(storedEvidence);
        }
    }

    /**
     * Purpose:
     * Groups the rule that the end of validity is never before the collection day.
     *
     * Bigger picture:
     * Evidence that expires before it was collected would never have proved anything to an auditor.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-07
     */
    @Nested
    @DisplayName("Keeping the end of validity on or after the collection day")
    class ValidateValidity {

        /**
         * Purpose:
         * Checks that no end and an end on the collection day both pass.
         *
         * Bigger picture:
         * Evidence may be valid without limit, or for the day it was collected only.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-06
         * @updated 2026-12-07
         */
        @Test
        @DisplayName("No end of validity, or an end on the collection day, is accepted")
        void noEndOrAnEndFromTheCollectionDay_isAccepted() {
            // Act and Assert: evidence without an end of validity passes.
            assertThatCode(() -> validator.validateValidity(COLLECTED, null)).doesNotThrowAnyException();

            // Act and Assert: evidence valid until the day it was collected passes.
            assertThatCode(() -> validator.validateValidity(COLLECTED, COLLECTED)).doesNotThrowAnyException();
        }

        /**
         * Purpose:
         * Checks that an end one day before the collection fails with KAZ_VAL_075.
         *
         * Bigger picture:
         * The day before the collection is the closest invalid value, so it pins the boundary.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-06
         * @updated 2026-12-07
         */
        @Test
        @DisplayName("An end of validity before the collection day is refused")
        void endBeforeTheCollectionDay_isRefused() {
            // Act and Assert: the check refuses with the validity code.
            assertThatThrownBy(() -> validator.validateValidity(COLLECTED, COLLECTED.minusDays(1)))
                    .isInstanceOf(ValidationException.class)
                    .satisfies(exception -> assertCode(exception,
                            ExceptionDomainKazanError.VAL_COMPLIANCE_EVIDENCE_VALIDITY_INVALID));
        }
    }

    /**
     * Purpose:
     * Groups the rule that a request names exactly the source its type needs and no other.
     *
     * Bigger picture:
     * Each evidence type proves a control through one kind of record, so a second or missing source would make the
     * proof ambiguous.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-07
     */
    @Nested
    @DisplayName("Requiring exactly the source the evidence type names")
    class ValidateSourceMatchesType {

        // The source ID the cases put in the field their type needs.
        private final UUID givenSourceId = UUID.randomUUID();

        /**
         * Purpose:
         * Checks that each type with exactly its own source passes, and FILE with none.
         *
         * Bigger picture:
         * FILE evidence is proved by its attachments, which are uploaded after the create.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-06
         * @updated 2026-12-07
         */
        @Test
        @DisplayName("Each type with exactly its own source, and a file with none, is accepted")
        void exactlyTheSourceOfTheType_isAccepted() {
            // Act and Assert: a pull request item with only its share passes.
            assertThatCode(() -> validator.validateSourceMatchesType(
                    ComplianceEvidenceType.PULL_REQUEST, givenSourceId, null, null)).doesNotThrowAnyException();

            // Act and Assert: a ticket item with only its ticket passes.
            assertThatCode(() -> validator.validateSourceMatchesType(
                    ComplianceEvidenceType.TICKET, null, givenSourceId, null)).doesNotThrowAnyException();

            // Act and Assert: a drill item with only its ticket passes.
            assertThatCode(() -> validator.validateSourceMatchesType(
                    ComplianceEvidenceType.DRILL, null, givenSourceId, null)).doesNotThrowAnyException();

            // Act and Assert: a backup run item with only its run passes.
            assertThatCode(() -> validator.validateSourceMatchesType(
                    ComplianceEvidenceType.BACKUP_RUN, null, null, givenSourceId)).doesNotThrowAnyException();

            // Act and Assert: a file item without a source passes.
            assertThatCode(() -> validator.validateSourceMatchesType(
                    ComplianceEvidenceType.FILE, null, null, null)).doesNotThrowAnyException();
        }

        /**
         * Purpose:
         * Checks that a missing, a wrong or an extra source fails with KAZ_VAL_074 and names the type in the error
         * values, and that DEVICE_POSTURE is refused even without a source.
         *
         * Bigger picture:
         * The client can tell the user which source the chosen type expects. Device posture evidence is recorded by
         * Kazan only, so no request may create it.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-06
         * @updated 2026-12-22
         * @param type the evidence type of the request
         * @param pullRequest whether the request names a pull request share
         * @param ticket whether the request names a ticket
         * @param backupRun whether the request names a backup run
         */
        @ParameterizedTest
        @CsvSource({"PULL_REQUEST, false, false, false", "PULL_REQUEST, true, true, false",
                "TICKET, true, false, false", "DRILL, false, false, false", "DRILL, false, true, true",
                "BACKUP_RUN, false, false, false", "FILE, false, false, true",
                "DEVICE_POSTURE, false, false, false"})
        @DisplayName("A missing, extra or foreign source for the type is refused naming the type")
        void anotherSourceOrNone_isRefusedNamingTheType(ComplianceEvidenceType type, boolean pullRequest,
                                                        boolean ticket, boolean backupRun) {
            // Arrange: the request fills the source fields the case names.
            UUID pullRequestId = aSourceIdIf(pullRequest);
            UUID ticketId = aSourceIdIf(ticket);
            UUID backupRunId = aSourceIdIf(backupRun);

            // Act and Assert: the check refuses with the source code and names the type.
            assertThatThrownBy(() -> validator.validateSourceMatchesType(type, pullRequestId, ticketId, backupRunId))
                    .isInstanceOfSatisfying(ValidationException.class, exception -> {
                        assertCode(exception, ExceptionDomainKazanError.VAL_COMPLIANCE_EVIDENCE_SOURCE_INVALID);
                        assertThat(exception.getErrorValues())
                                .isEqualTo(Map.of(ComplianceEvidenceConstant.FIELD_TYPE, type));
                    });
        }

        /**
         * Purpose:
         * Gives the source ID when the case sets that source, and none otherwise.
         *
         * Bigger picture:
         * Keeps the parameter rows of the source test readable as plain flags.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-06
         * @updated 2026-12-07
         * @param given whether the case sets this source
         * @return the source ID, or null
         */
        private UUID aSourceIdIf(boolean given) {
            if (given) {
                return givenSourceId;
            }
            return null;
        }
    }

    /**
     * Purpose:
     * Groups the check that a named pull request share exists and belongs to the organization.
     *
     * Bigger picture:
     * Evidence links to records of other domains that carry their own organization, so the validator must refuse a
     * foreign record.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-07
     */
    @Nested
    @DisplayName("Checking the pull request share a PULL_REQUEST evidence item cites")
    class EnsurePullRequestShare {

        /**
         * Purpose:
         * Checks that a pull request share of the organization is returned.
         *
         * Bigger picture:
         * The evidence stores a link to the share it proves the control with.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-06
         * @updated 2026-12-07
         */
        @Test
        @DisplayName("A share of the organization is accepted and returned")
        void shareOfTheOrganization_isAcceptedAndReturned() {
            // Arrange: the organization owns the pull request share.
            PullRequestShare storedShare = PullRequestShare.builder().id(sourceId).build();
            when(pullRequestShareQueryService.findShare(organizationId, sourceId))
                    .thenReturn(Optional.of(storedShare));

            // Act: the admin cites the share.
            PullRequestShare citedShare = validator.ensurePullRequestShare(organizationId, sourceId);

            // Assert: the share is the one that was read.
            assertThat(citedShare).isSameAs(storedShare);
        }

        /**
         * Purpose:
         * Checks that a share outside the organization fails with KAZ_VAL_074 naming the type and the source ID.
         *
         * Bigger picture:
         * A foreign share must neither be linked nor confirmed to exist.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-06
         * @updated 2026-12-07
         */
        @Test
        @DisplayName("A share of another organization is refused naming the type and the share")
        void shareOfAnotherOrganization_isRefusedNamingIt() {
            // Arrange: the organization has no share with the ID.
            when(pullRequestShareQueryService.findShare(organizationId, sourceId)).thenReturn(Optional.empty());

            // Act and Assert: the citation is refused with the source code, naming the type and the share.
            assertThatThrownBy(() -> validator.ensurePullRequestShare(organizationId, sourceId))
                    .isInstanceOfSatisfying(ValidationException.class, exception -> {
                        assertCode(exception, ExceptionDomainKazanError.VAL_COMPLIANCE_EVIDENCE_SOURCE_INVALID);
                        assertThat(exception.getErrorValues()).isEqualTo(Map.of(
                                ComplianceEvidenceConstant.FIELD_TYPE, ComplianceEvidenceType.PULL_REQUEST,
                                ComplianceEvidenceConstant.FIELD_SOURCE_ID, sourceId));
                    });
        }

    }

    /**
     * Purpose:
     * Groups the check that a named backup run exists, belongs to the organization and outlives a concurrent delete.
     *
     * Bigger picture:
     * A backup run is cited while its source may be deleted, so the validator locks the source row and reads the run again.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-07
     */
    @Nested
    @DisplayName("Checking the backup run a BACKUP_RUN evidence item cites")
    class EnsureBackupRun {

        /**
         * Purpose:
         * Checks the order find run, lock its backup source, find the run again, and that the run is returned.
         *
         * Bigger picture:
         * The lock on the source row serializes the evidence write with a source delete, and the second read sees a
         * delete that committed while the write waited.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-06
         * @updated 2026-12-07
         */
        @Test
        @DisplayName("A run of the organization is read, its source locked, read again and returned")
        void runOfTheOrganization_isLockedReadAgainAndReturned() {
            // Arrange: the organization owns the run, and its backup source is still live.
            UUID backupSourceId = UUID.randomUUID();
            BackupRun storedRun = aBackupRunOf(backupSourceId);
            when(backupRunQueryService.findRun(organizationId, sourceId)).thenReturn(Optional.of(storedRun));
            when(backupRunQueryService.lockLiveSource(organizationId, backupSourceId)).thenReturn(true);

            // Act: the admin cites the run.
            BackupRun citedRun = validator.ensureBackupRun(organizationId, sourceId);

            // Assert: the run comes back, after a read, the lock on its source and a second read.
            assertThat(citedRun).isSameAs(storedRun);
            InOrder order = inOrder(backupRunQueryService);
            order.verify(backupRunQueryService).findRun(organizationId, sourceId);
            order.verify(backupRunQueryService).lockLiveSource(organizationId, backupSourceId);
            order.verify(backupRunQueryService).findRun(organizationId, sourceId);
        }

        /**
         * Purpose:
         * Checks that a run gone on the read after the lock fails with KAZ_VAL_074.
         *
         * Bigger picture:
         * A source delete that commits during the wait hides its runs, and evidence must not point at a hidden run.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-06
         * @updated 2026-12-07
         */
        @Test
        @DisplayName("A run deleted while the citation waited for the lock is refused")
        void runDeletedDuringTheLockWait_isRefused() {
            // Arrange: the run is found first, then a delete that committed during the lock wait hides it.
            UUID backupSourceId = UUID.randomUUID();
            BackupRun storedRun = aBackupRunOf(backupSourceId);
            when(backupRunQueryService.findRun(organizationId, sourceId))
                    .thenReturn(Optional.of(storedRun))
                    .thenReturn(Optional.empty());
            when(backupRunQueryService.lockLiveSource(organizationId, backupSourceId)).thenReturn(true);

            // Act and Assert: the citation is refused with the source code.
            assertThatThrownBy(() -> validator.ensureBackupRun(organizationId, sourceId))
                    .isInstanceOf(ValidationException.class)
                    .satisfies(exception -> assertCode(exception,
                            ExceptionDomainKazanError.VAL_COMPLIANCE_EVIDENCE_SOURCE_INVALID));
        }

        /**
         * Purpose:
         * Checks that a source that is no longer live when locked fails with KAZ_VAL_074.
         *
         * Bigger picture:
         * Evidence on a run of a deleted source would cite a backup the organization no longer follows.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-06
         * @updated 2026-12-07
         */
        @Test
        @DisplayName("A run whose backup source was deleted before the lock is refused")
        void sourceDeletedBeforeTheLock_isRefused() {
            // Arrange: the run is found, but its backup source is no longer live to lock.
            UUID backupSourceId = UUID.randomUUID();
            BackupRun storedRun = aBackupRunOf(backupSourceId);
            when(backupRunQueryService.findRun(organizationId, sourceId)).thenReturn(Optional.of(storedRun));
            when(backupRunQueryService.lockLiveSource(organizationId, backupSourceId)).thenReturn(false);

            // Act and Assert: the citation is refused with the source code.
            assertThatThrownBy(() -> validator.ensureBackupRun(organizationId, sourceId))
                    .isInstanceOf(ValidationException.class)
                    .satisfies(exception -> assertCode(exception,
                            ExceptionDomainKazanError.VAL_COMPLIANCE_EVIDENCE_SOURCE_INVALID));
        }

        /**
         * Purpose:
         * Checks that a run outside the organization fails with KAZ_VAL_074 and takes no lock.
         *
         * Bigger picture:
         * A request must not be able to lock a row of another organization.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-06
         * @updated 2026-12-07
         */
        @Test
        @DisplayName("A run of another organization is refused without locking anything")
        void runOfAnotherOrganization_isRefusedWithoutLocking() {
            // Arrange: the organization has no run with the ID.
            when(backupRunQueryService.findRun(organizationId, sourceId)).thenReturn(Optional.empty());

            // Act and Assert: the citation is refused with the source code, and no source is locked.
            assertThatThrownBy(() -> validator.ensureBackupRun(organizationId, sourceId))
                    .isInstanceOf(ValidationException.class)
                    .satisfies(exception -> assertCode(exception,
                            ExceptionDomainKazanError.VAL_COMPLIANCE_EVIDENCE_SOURCE_INVALID));
            verify(backupRunQueryService, never()).lockLiveSource(any(), any());
        }

        /**
         * Purpose:
         * Checks that a run that did not complete is refused with KAZ_STA_036.
         *
         * Bigger picture:
         * A failed or running backup proves no backup control, so evidence may cite only a completed run.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-08
         * @updated 2026-12-08
         */
        @ParameterizedTest
        @EnumSource(value = BackupRunStatus.class, names = {"FAILED", "IN_PROGRESS"})
        @DisplayName("A run that is failed or still in progress is refused with the not completed conflict")
        void runNotCompleted_isRefusedWithConflict(BackupRunStatus status) {
            // Arrange: the run is live but did not complete.
            UUID backupSourceId = UUID.randomUUID();
            BackupRun storedRun = aBackupRunOf(backupSourceId);
            storedRun.setStatus(status);
            when(backupRunQueryService.findRun(organizationId, sourceId)).thenReturn(Optional.of(storedRun));
            when(backupRunQueryService.lockLiveSource(organizationId, backupSourceId)).thenReturn(true);

            // Act and Assert: the citation is refused with the conflict code and the status in its values.
            assertThatThrownBy(() -> validator.ensureBackupRun(organizationId, sourceId))
                    .isInstanceOf(ConflictException.class)
                    .satisfies(exception -> assertCode(exception,
                            ExceptionDomainKazanError.STA_BACKUP_RUN_NOT_COMPLETED));
        }
    }

    /**
     * Purpose:
     * Pins the rules of {@link ComplianceEvidenceValidator#ensureTicket}.
     *
     * Bigger picture:
     * Evidence shows a cited ticket's key and title to every member, so an admin may cite only a ticket they could
     * open in Kazan, and a hidden ticket must be refused exactly like a missing one.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-07
     * @updated 2026-12-07
     */
    @Nested
    @DisplayName("Checking the ticket a TICKET evidence item cites")
    class EnsureTicket {

        // The admin who cites the ticket.
        private final UUID userId = UUID.randomUUID();

        /**
         * Purpose:
         * Pins that a ticket the admin can see is returned.
         *
         * Bigger picture:
         * The ticket API's rule decides which tickets the admin can see.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-07
         * @updated 2026-12-07
         */
        @Test
        @DisplayName("A ticket on a board the admin can see is accepted")
        void ticketTheAdminCanSee_isAccepted() {
            // Arrange
            // The ticket is live, of the organization and on a board the admin is a member of.
            Ticket ticket = Ticket.builder().id(sourceId).build();
            when(ticketQueryService.getAccessibleTickets(userId, organizationId, List.of(sourceId)))
                    .thenReturn(List.of(ticket));

            // Act: the admin cites the ticket.
            Ticket citedTicket = validator.ensureTicket(userId, organizationId, sourceId);

            // Assert: the ticket is the one that was read.
            assertThat(citedTicket).isSameAs(ticket);
        }

        /**
         * Purpose:
         * Pins that a ticket the admin cannot see is refused with KAZ_VAL_074 naming the type and the ticket, the
         * same answer an unknown, deleted or foreign ticket gets.
         *
         * Bigger picture:
         * The ticket lookup answers nothing for all four cases, so the refusal cannot tell them apart and the
         * existence of a ticket on a hidden board does not leak.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-07
         * @updated 2026-12-07
         */
        @Test
        @DisplayName("A ticket the admin cannot see is refused like an unknown ticket, with KAZ_VAL_074")
        void ticketTheAdminCannotSee_isRefusedLikeAnUnknownTicket() {
            // Arrange
            // The ticket lookup finds nothing the admin may see: unknown, deleted, foreign or on a hidden board.
            when(ticketQueryService.getAccessibleTickets(userId, organizationId, List.of(sourceId)))
                    .thenReturn(List.of());

            // Act and Assert: the citation is refused with the source code, naming the type and the ticket.
            assertThatThrownBy(() -> validator.ensureTicket(userId, organizationId, sourceId))
                    .isInstanceOfSatisfying(ValidationException.class, exception -> {
                        assertCode(exception, ExceptionDomainKazanError.VAL_COMPLIANCE_EVIDENCE_SOURCE_INVALID);
                        assertThat(exception.getErrorValues()).isEqualTo(Map.of(
                                ComplianceEvidenceConstant.FIELD_TYPE, ComplianceEvidenceType.TICKET,
                                ComplianceEvidenceConstant.FIELD_SOURCE_ID, sourceId));
                    });
        }

        /**
         * Purpose:
         * Pins that a DRILL ticket the admin can see is refused for TICKET evidence with KAZ_VAL_091.
         *
         * Bigger picture:
         * A drill is proven by DRILL evidence, which also holds the drill ticket's control, so a drill ticket cited
         * as plain TICKET evidence would prove the drill without that link.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-09
         * @updated 2026-12-09
         */
        @Test
        @DisplayName("A DRILL ticket is refused as TICKET evidence with KAZ_VAL_091")
        void drillTicket_isRefusedAsTicketEvidence() {
            // Arrange: the admin can see the ticket, and it is a DRILL ticket.
            Ticket ticket = Ticket.builder().id(sourceId).type(TicketType.DRILL).build();
            when(ticketQueryService.getAccessibleTickets(userId, organizationId, List.of(sourceId)))
                    .thenReturn(List.of(ticket));

            // Act and Assert: the citation is refused, naming TICKET and the ticket.
            assertThatThrownBy(() -> validator.ensureTicket(userId, organizationId, sourceId))
                    .isInstanceOfSatisfying(ValidationException.class, exception -> {
                        assertCode(exception, ExceptionDomainKazanError.VAL_COMPLIANCE_EVIDENCE_TICKET_IS_DRILL);
                        assertThat(exception.getErrorValues()).isEqualTo(Map.of(
                                ComplianceEvidenceConstant.FIELD_TYPE, ComplianceEvidenceType.TICKET,
                                ComplianceEvidenceConstant.FIELD_SOURCE_ID, sourceId));
                    });
        }
    }

    /**
     * Purpose:
     * Pins the rules of {@link ComplianceEvidenceValidator#ensureDrillControlListed}.
     *
     * Bigger picture:
     * A drill tests one control, so evidence of that drill must support that control.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-09
     * @updated 2026-12-09
     */
    @Nested
    @DisplayName("Checking that DRILL evidence supports the drill's control")
    class EnsureDrillControlListed {

        /**
         * Purpose:
         * Pins that a control list holding the drill's control is accepted.
         *
         * Bigger picture:
         * Evidence may support more controls than the drill's own.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-09
         * @updated 2026-12-09
         */
        @Test
        @DisplayName("A list that holds the drill's control is accepted")
        void listWithDrillControl_isAccepted() {
            // Arrange
            UUID controlId = UUID.randomUUID();
            Ticket drillTicket = Ticket.builder().id(sourceId).type(TicketType.DRILL).controlId(controlId).build();

            // Act and Assert
            assertThatCode(() -> validator.ensureDrillControlListed(drillTicket,
                    List.of(UUID.randomUUID(), controlId))).doesNotThrowAnyException();
        }

        /**
         * Purpose:
         * Pins that a drill ticket without a control accepts any list, the empty one included.
         *
         * Bigger picture:
         * A drill without a control asks the evidence to support none.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-09
         * @updated 2026-12-09
         */
        @Test
        @DisplayName("A drill ticket without a control accepts an empty list")
        void drillWithoutControl_isAccepted() {
            // Arrange
            Ticket drillTicket = Ticket.builder().id(sourceId).type(TicketType.DRILL).build();

            // Act and Assert
            assertThatCode(() -> validator.ensureDrillControlListed(drillTicket, List.of()))
                    .doesNotThrowAnyException();
        }

        /**
         * Purpose:
         * Pins that a list without the drill's control is refused with KAZ_VAL_092 naming that control.
         *
         * Bigger picture:
         * Otherwise the evidence would prove a drill without proving the control the drill tests.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-09
         * @updated 2026-12-09
         */
        @Test
        @DisplayName("A list without the drill's control is refused with KAZ_VAL_092")
        void listWithoutDrillControl_isRefusedNamingTheControl() {
            // Arrange
            UUID controlId = UUID.randomUUID();
            Ticket drillTicket = Ticket.builder().id(sourceId).type(TicketType.DRILL).controlId(controlId).build();

            // Act and Assert
            assertThatThrownBy(() -> validator.ensureDrillControlListed(drillTicket, List.of(UUID.randomUUID())))
                    .isInstanceOfSatisfying(ValidationException.class, exception -> {
                        assertCode(exception,
                                ExceptionDomainKazanError.VAL_COMPLIANCE_EVIDENCE_DRILL_CONTROL_MISSING);
                        assertThat(exception.getErrorValues())
                                .isEqualTo(Map.of(ComplianceEvidenceConstant.FIELD_CONTROL_ID, controlId));
                    });
        }
    }

    /**
     * Purpose:
     * Pins the rules of {@link ComplianceEvidenceValidator#ensureDrillTicket}.
     *
     * Bigger picture:
     * Drill evidence proves that a drill was run, so it may cite only a DRILL ticket the admin can see; every other
     * ticket gets one answer, so a hidden ticket does not leak.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     */
    @Nested
    @DisplayName("Checking the ticket a DRILL evidence item cites")
    class EnsureDrillTicket {

        // The admin who cites the ticket.
        private final UUID userId = UUID.randomUUID();

        /**
         * Purpose:
         * Pins that a DRILL ticket the admin can see is returned.
         *
         * Bigger picture:
         * The ticket API's rule decides which tickets the admin can see, as for TICKET evidence.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-08
         * @updated 2026-12-08
         */
        @Test
        @DisplayName("A DRILL ticket on a board the admin can see is accepted")
        void drillTicketTheAdminCanSee_isAccepted() {
            // Arrange: the drill ticket is live, of the organization and on a board the admin is a member of.
            Ticket ticket = Ticket.builder().id(sourceId).type(TicketType.DRILL).build();
            when(ticketQueryService.getAccessibleTickets(userId, organizationId, List.of(sourceId)))
                    .thenReturn(List.of(ticket));

            // Act: the admin cites the drill ticket.
            Ticket citedTicket = validator.ensureDrillTicket(userId, organizationId, sourceId);

            // Assert: the ticket is the one that was read.
            assertThat(citedTicket).isSameAs(ticket);
        }

        /**
         * Purpose:
         * Pins that a visible ticket of another type is refused with KAZ_VAL_087 naming DRILL and the ticket.
         *
         * Bigger picture:
         * A bug or a task proves no drill, even when the admin can see it.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-08
         * @updated 2026-12-08
         */
        @Test
        @DisplayName("A visible ticket that is no DRILL ticket is refused with KAZ_VAL_087")
        void visibleTicketOfAnotherType_isRefused() {
            // Arrange: the admin can see the ticket, but it is a task.
            Ticket ticket = Ticket.builder().id(sourceId).type(TicketType.TASK).build();
            when(ticketQueryService.getAccessibleTickets(userId, organizationId, List.of(sourceId)))
                    .thenReturn(List.of(ticket));

            // Act and Assert
            assertRefusedAsNoDrillTicket();
        }

        /**
         * Purpose:
         * Pins that a ticket the admin cannot see gets the same KAZ_VAL_087 as a visible ticket of another type.
         *
         * Bigger picture:
         * The lookup answers nothing for an unknown, deleted, foreign or hidden ticket, and the one answer keeps a
         * hidden drill ticket from leaking.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-08
         * @updated 2026-12-08
         */
        @Test
        @DisplayName("A ticket the admin cannot see is refused with the same KAZ_VAL_087")
        void ticketTheAdminCannotSee_isRefusedTheSameWay() {
            // Arrange: the lookup finds nothing the admin may see.
            when(ticketQueryService.getAccessibleTickets(userId, organizationId, List.of(sourceId)))
                    .thenReturn(List.of());

            // Act and Assert
            assertRefusedAsNoDrillTicket();
        }

        /**
         * Asserts that citing the source ticket is refused with KAZ_VAL_087, naming DRILL and the ticket.
         */
        private void assertRefusedAsNoDrillTicket() {
            assertThatThrownBy(() -> validator.ensureDrillTicket(userId, organizationId, sourceId))
                    .isInstanceOfSatisfying(ValidationException.class, exception -> {
                        assertCode(exception,
                                ExceptionDomainKazanError.VAL_COMPLIANCE_EVIDENCE_DRILL_TICKET_INVALID);
                        assertThat(exception.getErrorValues()).isEqualTo(Map.of(
                                ComplianceEvidenceConstant.FIELD_TYPE, ComplianceEvidenceType.DRILL,
                                ComplianceEvidenceConstant.FIELD_SOURCE_ID, sourceId));
                    });
        }
    }

    /**
     * Purpose:
     * Groups the check of the control IDs an evidence item is linked to.
     *
     * Bigger picture:
     * The link table has no organization column, so this check keeps evidence from proving another organization's
     * controls.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-07
     */
    @Nested
    @DisplayName("Checking the controls an evidence item should support")
    class EnsureControlsExist {

        /**
         * Purpose:
         * Checks that an empty list returns no controls.
         *
         * Bigger picture:
         * An empty list clears the links, so it is valid.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-06
         * @updated 2026-12-07
         */
        @Test
        @DisplayName("An empty list is accepted")
        void noControls_areAccepted() {
            // Act: an evidence save checks an empty control list.
            List<ComplianceControl> supportedControls = validator.ensureControlsExist(organizationId, List.of());

            // Assert: nothing comes back.
            assertThat(supportedControls).isEmpty();
        }

        /**
         * Purpose:
         * Checks that controls of the organization are returned.
         *
         * Bigger picture:
         * The service links exactly the controls the validator returns.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-06
         * @updated 2026-12-07
         */
        @Test
        @DisplayName("Controls of the organization are accepted and returned")
        void controlsOfTheOrganization_areAcceptedAndReturned() {
            // Arrange: the organization owns the requested control.
            UUID controlId = UUID.randomUUID();
            ComplianceControl storedControl = ComplianceControl.builder().id(controlId).build();
            when(controlRepository.findByOrganizationIdAndIdInOrderByNumberAsc(eq(organizationId), anyCollection()))
                    .thenReturn(List.of(storedControl));

            // Act: an evidence save checks the requested controls.
            List<ComplianceControl> supportedControls = validator.ensureControlsExist(organizationId,
                    List.of(controlId));

            // Assert: the control comes back.
            assertThat(supportedControls).containsExactly(storedControl);
        }

        /**
         * Purpose:
         * Checks that a control outside the organization fails with KAZ_VAL_076 and names it in the error values.
         *
         * Bigger picture:
         * The client can point the user at the one wrong control.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-06
         * @updated 2026-12-07
         */
        @Test
        @DisplayName("A control of another organization is refused naming it")
        void controlOfAnotherOrganization_isRefusedNamingIt() {
            // Arrange: the organization does not own the requested control.
            UUID foreignControlId = UUID.randomUUID();
            when(controlRepository.findByOrganizationIdAndIdInOrderByNumberAsc(eq(organizationId), anyCollection()))
                    .thenReturn(List.of());

            // Act and Assert: the check refuses with the control code and names the foreign control.
            assertThatThrownBy(() -> validator.ensureControlsExist(organizationId, List.of(foreignControlId)))
                    .isInstanceOfSatisfying(ValidationException.class, exception -> {
                        assertCode(exception, ExceptionDomainKazanError.VAL_COMPLIANCE_CONTROL_NOT_FOUND);
                        assertThat(exception.getErrorValues()).isEqualTo(
                                Map.of(ComplianceEvidenceConstant.FIELD_CONTROL_IDS, List.of(foreignControlId)));
                    });
        }
    }

    /**
     * Purpose:
     * Groups the checks of the version a client write of an evidence item is based on.
     *
     * Bigger picture:
     * The version check keeps two admins from overwriting each other's edit of the same evidence item unseen.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-07
     */
    @Nested
    @DisplayName("Refusing an evidence edit based on an outdated version")
    class EnsureVersion {

        // The ID of the evidence item the cases check.
        private final UUID evidenceId = UUID.randomUUID();

        /**
         * Purpose:
         * Builds the evidence item the version cases edit, stored at version 3.
         *
         * Bigger picture:
         * Every version case compares the client's version with this stored one.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-07
         * @updated 2026-12-07
         * @return the stored evidence item
         */
        private ComplianceEvidence anEvidenceItemAtVersion3() {
            return ComplianceEvidence.builder().id(evidenceId).version(3L).build();
        }

        /**
         * Purpose:
         * Checks that the stored version passes and nothing is logged.
         *
         * Bigger picture:
         * A client that read the evidence item as it is now may write it.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-06
         * @updated 2026-12-07
         */
        @Test
        @DisplayName("An edit based on the stored version is accepted without a refusal log")
        void storedVersion_isAccepted() {
            // Arrange: the evidence item is stored at version 3.
            ComplianceEvidence storedEvidence = anEvidenceItemAtVersion3();

            // Act and Assert: an edit based on version 3 passes, and nothing is refused.
            assertThatCode(() -> validator.ensureVersion(organizationId, storedEvidence, 3L))
                    .doesNotThrowAnyException();
            verifyNoInteractions(loggingService);
        }

        /**
         * Purpose:
         * Checks that an older version is refused with KAZ_STA_034, the evidence item ID and the stored version.
         *
         * Bigger picture:
         * Someone saved the evidence item after the client read it, so the client must reload first.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-06
         * @updated 2026-12-07
         */
        @Test
        @DisplayName("An edit based on an older version is refused naming the evidence item and the stored version")
        void olderVersion_isRefusedWithTheStoredVersion() {
            // Arrange: the evidence item is stored at version 3.
            ComplianceEvidence storedEvidence = anEvidenceItemAtVersion3();

            // Act and Assert: an edit based on version 2 is refused with the stored version.
            assertThatThrownBy(() -> validator.ensureVersion(organizationId, storedEvidence, 2L))
                    .isInstanceOfSatisfying(ConflictException.class, exception -> {
                        assertThat(exception.getErrorCode())
                                .isEqualTo(ExceptionDomainKazanError.STA_COMPLIANCE_EVIDENCE_VERSION_OUTDATED.getCode());
                        assertThat(exception.getErrorValues())
                                .containsEntry("version", 3L)
                                .containsEntry("evidenceId", evidenceId.toString());
                    });
        }

        /**
         * Purpose:
         * Checks that a version newer than the stored one is refused too.
         *
         * Bigger picture:
         * No client can have read a version that was never stored, so it is not trusted either.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-06
         * @updated 2026-12-07
         */
        @Test
        @DisplayName("An edit based on a version that was never stored is refused")
        void newerVersion_isRefused() {
            // Arrange: the evidence item is stored at version 3.
            ComplianceEvidence storedEvidence = anEvidenceItemAtVersion3();

            // Act and Assert: an edit based on version 4 is refused.
            assertThatThrownBy(() -> validator.ensureVersion(organizationId, storedEvidence, 4L))
                    .isInstanceOf(ConflictException.class);
        }
    }

    @Nested
    @DisplayName("Ensuring a member may edit an evidence item")
    class EnsureEditableByMember {

        /**
         * Purpose:
         * Checks that evidence a member recorded passes and nothing is logged.
         *
         * Bigger picture:
         * Every type but device posture is recorded by members and stays editable.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-22
         * @updated 2026-12-22
         */
        @Test
        @DisplayName("Evidence a member recorded may be edited")
        void memberEvidence_isAccepted() {
            // Arrange: a file item a member recorded.
            ComplianceEvidence evidence = ComplianceEvidence.builder().id(UUID.randomUUID())
                    .type(ComplianceEvidenceType.FILE).build();

            // Act and Assert: the edit may go on.
            assertThatCode(() -> validator.ensureEditableByMember(organizationId, evidence))
                    .doesNotThrowAnyException();
        }

        /**
         * Purpose:
         * Checks that device posture evidence is refused with KAZ_STA_044 naming the evidence item.
         *
         * Bigger picture:
         * Device posture evidence says what Kazan saw when it checked a Mac; an edit could make it lie.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-22
         * @updated 2026-12-22
         */
        @Test
        @DisplayName("Evidence Kazan recorded from a device check cannot be edited")
        void devicePostureEvidence_isRefused() {
            // Arrange: a device posture item Kazan recorded.
            UUID evidenceId = UUID.randomUUID();
            ComplianceEvidence evidence = ComplianceEvidence.builder().id(evidenceId)
                    .type(ComplianceEvidenceType.DEVICE_POSTURE).devicePostureSnapshotId(UUID.randomUUID()).build();

            // Act and Assert: the edit is refused naming the item.
            assertThatThrownBy(() -> validator.ensureEditableByMember(organizationId, evidence))
                    .isInstanceOfSatisfying(ConflictException.class, exception -> {
                        assertThat(exception.getErrorCode()).isEqualTo(
                                ExceptionDomainKazanError.STA_COMPLIANCE_EVIDENCE_RECORDED_BY_KAZAN.getCode());
                        assertThat(exception.getErrorValues()).containsEntry("evidenceId", evidenceId.toString());
                    });
        }
    }
}
