package com.korur.oba.apps.kazan.compliance.service.impl;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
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
import com.korur.oba.apps.kazan.compliance.dto.request.ComplianceEvidenceCreateRequest;
import com.korur.oba.apps.kazan.compliance.dto.request.ComplianceEvidenceUpdateRequest;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceControl;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceEvidence;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceEvidenceType;
import com.korur.oba.apps.kazan.compliance.helper.ComplianceLinkSetReplacer;
import com.korur.oba.apps.kazan.compliance.mapper.ComplianceEvidenceMapper;
import com.korur.oba.apps.kazan.compliance.mapper.ComplianceEvidenceMapperHelper;
import com.korur.oba.apps.kazan.compliance.repository.ComplianceEvidenceRepository;
import com.korur.oba.apps.kazan.compliance.service.ComplianceEvidenceQueryService;
import com.korur.oba.apps.kazan.compliance.validator.ComplianceEvidenceValidator;
import com.korur.oba.apps.kazan.exception.ExceptionDomainKazanError;
import com.korur.oba.apps.kazan.pullrequest.entity.PullRequestShare;
import com.korur.oba.apps.kazan.ticket.entity.Ticket;
import com.korur.oba.apps.kazan.ticket.enums.TicketType;
import com.korur.oba.dojo.exception.internal.business.ConflictException;
import com.korur.oba.dojo.exception.internal.business.ValidationException;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.keysequence.enums.KeySequenceKind;
import com.korur.oba.shrine.keysequence.service.KeySequenceQueryService;
import com.korur.oba.shrine.keysequence.service.KeySequenceService;

/**
 * Purpose:
 * Pins the evidence writes: the request is checked before any lookup, exactly the source of the type is set, checked
 * against the organization, and the others cleared, a new item gets its number, key and collector before its first
 * flush, a delete is a soft delete, and a controls replace swaps the links.
 *
 * Bigger picture:
 * Evidence proves controls in an audit, so an item must point at exactly one source the organization owns, a refused
 * write must not use up a number, and a deleted item stays in the database with its links and files.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-06
 * @updated 2026-12-07
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("Writing compliance evidence")
class ComplianceEvidenceServiceImplUnitTest {

    // The collection date every request carries.
    private static final LocalDate COLLECTED = LocalDate.of(2026, 12, 5);

    // The organization that owns the evidence.
    private final UUID organizationId = UUID.randomUUID();

    // The item that the update, delete and controls tests change.
    private final UUID evidenceId = UUID.randomUUID();

    // The ID of the share, ticket or backup run a request names.
    private final UUID sourceId = UUID.randomUUID();

    // The admin who writes the evidence and becomes its collector.
    private final User user = User.builder().id(UUID.randomUUID()).build();

    // Saves and soft deletes the evidence.
    @Mock
    private ComplianceEvidenceRepository evidenceRepository;

    // Checks the request and finds the item, its source and its controls.
    @Mock
    private ComplianceEvidenceValidator evidenceValidator;

    // Builds the answer after the write.
    @Mock
    private ComplianceEvidenceQueryService evidenceQueryService;

    // Issues the next evidence number.
    @Mock
    private KeySequenceService settingService;

    // Reads the evidence key prefix.
    @Mock
    private KeySequenceQueryService settingQueryService;

    // Records each write.
    @Mock
    private LoggingService loggingService;

    // The service under test, built with the real generated mapper.
    private ComplianceEvidenceServiceImpl service;

    /**
     * Purpose:
     * Builds the service with the real evidence mapper and mapper helper and lets a save answer the item it was given.
     *
     * Bigger picture:
     * The real mapper keeps the test honest about which request field lands on the item, and the real helper about
     * which control links stay.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     */
    @BeforeEach
    void setUp() {
        service = new ComplianceEvidenceServiceImpl(evidenceRepository,
                Mappers.getMapper(ComplianceEvidenceMapper.class), evidenceValidator,
                new ComplianceEvidenceMapperHelper(evidenceValidator, new ComplianceLinkSetReplacer()),
                evidenceQueryService, settingService, settingQueryService, loggingService);
        lenient().when(evidenceRepository.saveAndFlush(any(ComplianceEvidence.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));
    }

    /**
     * Purpose:
     * Builds an evidence create request with a padded title, the given type and source IDs, collected on 2026-12-05
     * and valid without end.
     *
     * Bigger picture:
     * Tests vary only the type and the source IDs, the fields the source rule reads.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-07
     * @param type the evidence type
     * @param pullRequestId ID of a pull request share, or null
     * @param ticketId ID of a ticket, or null
     * @param backupRunId ID of a backup run, or null
     * @return the evidence create request
     */
    private static ComplianceEvidenceCreateRequest aCreateRequest(ComplianceEvidenceType type, UUID pullRequestId,
                                                                  UUID ticketId, UUID backupRunId) {
        return new ComplianceEvidenceCreateRequest(" Audit logs ", null, type, pullRequestId, ticketId, backupRunId,
                COLLECTED, null);
    }

    /**
     * Purpose:
     * Builds an evidence update request like {@link #aCreateRequest}, with the given controls and based on the given
     * version.
     *
     * Bigger picture:
     * An update names the full control set and the version it was edited against, so the tests can replace links and
     * send the stored version or a stale one.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-07
     * @param type the evidence type
     * @param pullRequestId ID of a pull request share, or null
     * @param ticketId ID of a ticket, or null
     * @param backupRunId ID of a backup run, or null
     * @param controlIds the full set of control IDs the evidence proves
     * @param version the evidence version the edit is based on
     * @return the evidence update request
     */
    private static ComplianceEvidenceUpdateRequest anUpdateRequest(ComplianceEvidenceType type, UUID pullRequestId,
                                                                   UUID ticketId, UUID backupRunId,
                                                                   List<UUID> controlIds, long version) {
        return new ComplianceEvidenceUpdateRequest(" Audit logs ", null, type, pullRequestId, ticketId, backupRunId,
                COLLECTED, null, controlIds, version);
    }

    /**
     * Purpose:
     * Captures the one item handed to the save.
     *
     * Bigger picture:
     * The service builds or changes the entity itself, so the test reads it back from the save.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-07
     * @return the saved item
     */
    private ComplianceEvidence theSavedEvidence() {
        ArgumentCaptor<ComplianceEvidence> savedEvidence = ArgumentCaptor.forClass(ComplianceEvidence.class);
        verify(evidenceRepository).saveAndFlush(savedEvidence.capture());
        return savedEvidence.getValue();
    }

    /**
     * Purpose:
     * Pins how {@link ComplianceEvidenceServiceImpl#createEvidence} records a new evidence item.
     *
     * Bigger picture:
     * A create is the only write that issues a number, so the order of the checks and the counter matters here, and
     * the texts are stored the way the register shows them.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-07
     */
    @Nested
    @DisplayName("Recording a new evidence item")
    class CreateEvidence {

        /**
         * Purpose:
         * Pins that a pull request item checks the request, the validity and the share in that order, then takes
         * number 9 and key EVD-09, sets only the share, strips the title and records the caller as collector, creator
         * and editor.
         *
         * Bigger picture:
         * The collector is who an auditor asks about the item, and the checks come first so a refused item takes no
         * number.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-06
         * @updated 2026-12-07
         */
        @Test
        @DisplayName("A pull request item is checked first, then numbered, keyed and collected by the caller")
        void pullRequestEvidence_setsTheShareKeyAndCollectorBeforeTheFlush() {
            // Arrange
            // The organization owns the share, the next evidence number is 9 and the key prefix is EVD.
            PullRequestShare share = PullRequestShare.builder().id(sourceId).build();
            ComplianceEvidenceCreateRequest pullRequestEvidenceRequest =
                    aCreateRequest(ComplianceEvidenceType.PULL_REQUEST, sourceId, null, null);
            when(evidenceValidator.ensurePullRequestShare(organizationId, sourceId)).thenReturn(share);
            when(settingService.nextNumber(organizationId, KeySequenceKind.EVIDENCE)).thenReturn(9);
            when(settingQueryService.getPrefix(organizationId, KeySequenceKind.EVIDENCE)).thenReturn("EVD");

            // Act: the admin records the pull request as evidence.
            service.createEvidence(user, organizationId, pullRequestEvidenceRequest);

            // Assert
            // The item is EVD-09 of the organization, cites only the share and has the stripped title.
            ComplianceEvidence evidence = theSavedEvidence();
            assertThat(evidence.getOrganizationId()).isEqualTo(organizationId);
            assertThat(evidence.getNumber()).isEqualTo(9);
            assertThat(evidence.getKey()).isEqualTo("EVD-09");
            assertThat(evidence.getTitle()).isEqualTo("Audit logs");
            assertThat(evidence.getPullRequestShareId()).isEqualTo(share.getId());
            assertThat(evidence.getTicketId()).isNull();
            assertThat(evidence.getBackupRunId()).isNull();
            // The admin is its collector, creator and editor.
            assertThat(evidence.getCollectedById()).isEqualTo(user.getId());
            assertThat(evidence.getCreatedById()).isEqualTo(user.getId());
            assertThat(evidence.getUpdatedById()).isEqualTo(user.getId());
            // The checks ran before the number was issued, the item was saved and then answered.
            InOrder writeOrder = inOrder(evidenceValidator, settingService, evidenceRepository, evidenceQueryService);
            writeOrder.verify(evidenceValidator).validateSourceMatchesType(ComplianceEvidenceType.PULL_REQUEST,
                    sourceId, null, null);
            writeOrder.verify(evidenceValidator).validateValidity(COLLECTED, null);
            writeOrder.verify(evidenceValidator).ensurePullRequestShare(organizationId, sourceId);
            writeOrder.verify(settingService).nextNumber(organizationId, KeySequenceKind.EVIDENCE);
            writeOrder.verify(evidenceRepository).saveAndFlush(evidence);
            writeOrder.verify(evidenceQueryService).toDetailResponse(user, organizationId, evidence);
        }

        /**
         * Purpose:
         * Pins that a ticket item sets the ticket the validator found.
         *
         * Bigger picture:
         * A closed ticket can prove that a control task was done.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-06
         * @updated 2026-12-07
         */
        @Test
        @DisplayName("A ticket item cites the ticket the caller may see")
        void ticketEvidence_setsTheTicket() {
            // Arrange: the caller may see the ticket, and the key prefix is EVD.
            Ticket ticket = Ticket.builder().id(sourceId).build();
            when(evidenceValidator.ensureTicket(user.getId(), organizationId, sourceId)).thenReturn(ticket);
            when(settingQueryService.getPrefix(organizationId, KeySequenceKind.EVIDENCE)).thenReturn("EVD");

            // Act: the admin records the ticket as evidence.
            service.createEvidence(user, organizationId,
                    aCreateRequest(ComplianceEvidenceType.TICKET, null, sourceId, null));

            // Assert: the saved item cites the ticket.
            assertThat(theSavedEvidence().getTicketId()).isEqualTo(ticket.getId());
        }

        /**
         * Purpose:
         * Pins that a drill item cites the drill ticket through the drill ticket check, not the plain ticket check.
         *
         * Bigger picture:
         * A person proves a drill by citing the drill ticket they ran; only a DRILL ticket may back such an item.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-08
         * @updated 2026-12-08
         */
        @Test
        @DisplayName("A drill item cites the drill ticket the caller may see")
        void drillEvidence_setsTheDrillTicket() {
            // Arrange: the caller may see the drill ticket, and the key prefix is EVD.
            Ticket ticket = Ticket.builder().id(sourceId).build();
            when(evidenceValidator.ensureDrillTicket(user.getId(), organizationId, sourceId)).thenReturn(ticket);
            when(settingQueryService.getPrefix(organizationId, KeySequenceKind.EVIDENCE)).thenReturn("EVD");

            // Act: the admin records the drill ticket as evidence.
            service.createEvidence(user, organizationId,
                    aCreateRequest(ComplianceEvidenceType.DRILL, null, sourceId, null));

            // Assert: the saved item is a DRILL item that cites the ticket, checked as a drill ticket only.
            ComplianceEvidence evidence = theSavedEvidence();
            assertThat(evidence.getType()).isEqualTo(ComplianceEvidenceType.DRILL);
            assertThat(evidence.getTicketId()).isEqualTo(ticket.getId());
            verify(evidenceValidator, never()).ensureTicket(any(), any(), any());
        }

        /**
         * Purpose:
         * Pins that a file item sets no source and looks none up.
         *
         * Bigger picture:
         * A file item is proven by its attachments, which are uploaded after the create.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-06
         * @updated 2026-12-07
         */
        @Test
        @DisplayName("A file item cites no source and looks none up")
        void fileEvidence_looksUpNoSource() {
            // Arrange: the key prefix is EVD.
            when(settingQueryService.getPrefix(organizationId, KeySequenceKind.EVIDENCE)).thenReturn("EVD");

            // Act: the admin records a file item.
            service.createEvidence(user, organizationId, aCreateRequest(ComplianceEvidenceType.FILE, null, null, null));

            // Assert
            // The saved item cites no share, ticket or run.
            ComplianceEvidence evidence = theSavedEvidence();
            assertThat(evidence.getPullRequestShareId()).isNull();
            assertThat(evidence.getTicketId()).isNull();
            assertThat(evidence.getBackupRunId()).isNull();
            // No source was looked up.
            verify(evidenceValidator, never()).ensurePullRequestShare(any(), any());
            verify(evidenceValidator, never()).ensureTicket(any(), any(), any());
            verify(evidenceValidator, never()).ensureBackupRun(any(), any());
        }

        /**
         * Purpose:
         * Pins that a source that does not match the type is refused before a number is issued or anything is saved.
         *
         * Bigger picture:
         * An item with a stray source would show proof it does not have, and a gap in the numbers would look like a
         * deleted item.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-06
         * @updated 2026-12-07
         */
        @Test
        @DisplayName("A source that does not match the type is refused before a number is issued")
        void sourceOfAnotherType_isRefusedBeforeANumberIsIssued() {
            // Arrange: a FILE item names a pull request share, which the source rule refuses.
            ComplianceEvidenceCreateRequest strayShareRequest =
                    aCreateRequest(ComplianceEvidenceType.FILE, sourceId, null, null);
            doThrow(new ValidationException(ExceptionDomainKazanError.VAL_COMPLIANCE_EVIDENCE_SOURCE_INVALID,
                    Map.of())).when(evidenceValidator).validateSourceMatchesType(ComplianceEvidenceType.FILE, sourceId,
                    null, null);

            // Act and Assert: the create is refused as invalid.
            assertThatThrownBy(() -> service.createEvidence(user, organizationId, strayShareRequest))
                    .isInstanceOf(ValidationException.class);

            // Assert: no number was issued and nothing was saved.
            verify(settingService, never()).nextNumber(organizationId, KeySequenceKind.EVIDENCE);
            verify(evidenceRepository, never()).saveAndFlush(any());
        }

        /**
         * Purpose:
         * Pins that a create strips the title and stores a blank description as null.
         *
         * Bigger picture:
         * A padded title would show in the register and an empty description would show as an empty value instead of
         * none.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-07
         * @updated 2026-12-07
         */
        @Test
        @DisplayName("A padded title is stripped and a blank description is stored as none")
        void paddedTitleAndBlankDescription_stripsAndClears() {
            // Arrange: the key prefix is EVD.
            when(settingQueryService.getPrefix(organizationId, KeySequenceKind.EVIDENCE)).thenReturn("EVD");

            // Act: the admin records a file item with a padded title and a blank description.
            service.createEvidence(user, organizationId, new ComplianceEvidenceCreateRequest("  Audit logs  ", "   ",
                    ComplianceEvidenceType.FILE, null, null, null, COLLECTED, null));

            // Assert: the title is stripped and the description is null.
            ComplianceEvidence evidence = theSavedEvidence();
            assertThat(evidence.getTitle()).isEqualTo("Audit logs");
            assertThat(evidence.getDescription()).isNull();
        }
    }

    /**
     * Purpose:
     * Pins how {@link ComplianceEvidenceServiceImpl#updateEvidence} edits an evidence item.
     *
     * Bigger picture:
     * An update may change the type, its source and the control links but never the key, and must not overwrite a
     * save it has not seen.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-07
     */
    @Nested
    @DisplayName("Editing an evidence item")
    class UpdateEvidence {

        /**
         * Purpose:
         * Pins that changing a pull request item to a backup run sets the run, clears the share, keeps key EVD-01 and
         * records the editor.
         *
         * Bigger picture:
         * An item has exactly one source, so the old one must not linger after a change of type.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-06
         * @updated 2026-12-07
         */
        @Test
        @DisplayName("A new type replaces the source and clears the old one, keeping the key")
        void newType_replacesTheSourceAndClearsTheOldOne() {
            // Arrange
            // EVD-01 cites a pull request share; the organization owns the backup run the edit names.
            ComplianceEvidence evidence = ComplianceEvidence.builder().id(evidenceId).organizationId(organizationId)
                    .key("EVD-01").type(ComplianceEvidenceType.PULL_REQUEST)
                    .pullRequestShareId(UUID.randomUUID()).build();
            BackupRun run = BackupRun.builder().id(sourceId).build();
            when(evidenceValidator.ensureEvidenceExists(organizationId, evidenceId)).thenReturn(evidence);
            when(evidenceValidator.ensureBackupRun(organizationId, sourceId)).thenReturn(run);

            // Act: the admin changes the item to a backup run item.
            service.updateEvidence(user, organizationId, evidenceId,
                    anUpdateRequest(ComplianceEvidenceType.BACKUP_RUN, null, null, sourceId, List.of(), 0L));

            // Assert
            // The item is a backup run item citing only the run, still EVD-01, edited by the admin.
            ComplianceEvidence updatedEvidence = theSavedEvidence();
            assertThat(updatedEvidence.getType()).isEqualTo(ComplianceEvidenceType.BACKUP_RUN);
            assertThat(updatedEvidence.getBackupRunId()).isEqualTo(run.getId());
            assertThat(updatedEvidence.getPullRequestShareId()).isNull();
            assertThat(updatedEvidence.getKey()).isEqualTo("EVD-01");
            assertThat(updatedEvidence.getUpdatedById()).isEqualTo(user.getId());
            // The edit was checked against the version it was based on.
            verify(evidenceValidator).ensureVersion(organizationId, evidence, 0L);
        }

        /**
         * Purpose:
         * Pins that a stale version is refused before any field, source, control link or save is touched.
         *
         * Bigger picture:
         * Someone saved the item after this client read it, so the edit must not overwrite that change.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-06
         * @updated 2026-12-07
         */
        @Test
        @DisplayName("An edit based on a stale version is refused and changes nothing")
        void staleVersion_throwsConflictAndChangesNothing() {
            // Arrange
            // The item "Old" is at version 4 and proves one control; the edit is based on version 3.
            ComplianceEvidence evidence = ComplianceEvidence.builder().id(evidenceId).organizationId(organizationId)
                    .title("Old").type(ComplianceEvidenceType.FILE).version(4L).build();
            ComplianceControl keptControl = ComplianceControl.builder().id(UUID.randomUUID()).build();
            evidence.getControls().add(keptControl);
            when(evidenceValidator.ensureEvidenceExists(organizationId, evidenceId)).thenReturn(evidence);
            doThrow(new ConflictException(ExceptionDomainKazanError.STA_COMPLIANCE_EVIDENCE_VERSION_OUTDATED,
                    Map.of())).when(evidenceValidator).ensureVersion(organizationId, evidence, 3L);

            // Act and Assert: the edit is refused as a conflict.
            assertThatThrownBy(() -> service.updateEvidence(user, organizationId, evidenceId,
                    anUpdateRequest(ComplianceEvidenceType.FILE, null, null, null, List.of(), 3L)))
                    .isInstanceOf(ConflictException.class);

            // Assert
            // The title and the control link are unchanged.
            assertThat(evidence.getTitle()).isEqualTo("Old");
            assertThat(evidence.getControls()).containsExactly(keptControl);
            // No control was looked up and nothing was saved.
            verify(evidenceValidator, never()).ensureControlsExist(any(), any());
            verify(evidenceRepository, never()).saveAndFlush(any());
        }

        /**
         * Purpose:
         * Pins that evidence Kazan recorded from a device check is refused before anything is touched.
         *
         * Bigger picture:
         * Device posture evidence says what a check saw; an edit could make it certify a check that never happened.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-22
         * @updated 2026-12-22
         */
        @Test
        @DisplayName("An edit of device posture evidence is refused and changes nothing")
        void devicePostureEvidence_throwsConflictAndChangesNothing() {
            // Arrange: Kazan recorded the item from a device check; the edit would turn it into a file item.
            ComplianceEvidence evidence = ComplianceEvidence.builder().id(evidenceId).organizationId(organizationId)
                    .title("Device posture of Mac C02TEST0001").type(ComplianceEvidenceType.DEVICE_POSTURE)
                    .devicePostureSnapshotId(UUID.randomUUID()).build();
            when(evidenceValidator.ensureEvidenceExists(organizationId, evidenceId)).thenReturn(evidence);
            doThrow(new ConflictException(ExceptionDomainKazanError.STA_COMPLIANCE_EVIDENCE_RECORDED_BY_KAZAN,
                    Map.of())).when(evidenceValidator).ensureEditableByMember(organizationId, evidence);

            // Act and Assert: the edit is refused as a conflict.
            assertThatThrownBy(() -> service.updateEvidence(user, organizationId, evidenceId,
                    anUpdateRequest(ComplianceEvidenceType.FILE, null, null, null, List.of(), 0L)))
                    .isInstanceOf(ConflictException.class);

            // Assert: the item keeps its type and title, and nothing was saved.
            assertThat(evidence.getType()).isEqualTo(ComplianceEvidenceType.DEVICE_POSTURE);
            assertThat(evidence.getTitle()).isEqualTo("Device posture of Mac C02TEST0001");
            verify(evidenceRepository, never()).saveAndFlush(any());
        }

        /**
         * Purpose:
         * Pins that the control list of an edit replaces the old links with controls of the organization and that
         * the caller becomes the editor.
         *
         * Bigger picture:
         * The join table has no organization column, so the validator check inside the replace is the only guard,
         * and the list is a full set, so a control left out is unlinked.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-06
         * @updated 2026-12-07
         */
        @Test
        @DisplayName("The control list replaces the links with controls of the organization")
        void controlList_replacesTheLinksWithControlsOfTheOrganization() {
            // Arrange
            // The item proves one old control; the edit names one other control of the organization.
            ComplianceEvidence evidence = ComplianceEvidence.builder().id(evidenceId).organizationId(organizationId)
                    .type(ComplianceEvidenceType.FILE).build();
            evidence.getControls().add(ComplianceControl.builder().id(UUID.randomUUID()).build());
            ComplianceControl newControl = ComplianceControl.builder().id(UUID.randomUUID()).build();
            when(evidenceValidator.ensureEvidenceExists(organizationId, evidenceId)).thenReturn(evidence);
            when(evidenceValidator.ensureControlsExist(organizationId, List.of(newControl.getId())))
                    .thenReturn(List.of(newControl));

            // Act: the admin saves the item with the new control list.
            service.updateEvidence(user, organizationId, evidenceId,
                    anUpdateRequest(ComplianceEvidenceType.FILE, null, null, null, List.of(newControl.getId()), 0L));

            // Assert
            // The item proves only the new control and the admin is its editor.
            assertThat(theSavedEvidence().getControls()).containsExactly(newControl);
            assertThat(evidence.getUpdatedById()).isEqualTo(user.getId());
            // The edit was checked against its version and answered with the item's detail.
            verify(evidenceValidator).ensureVersion(organizationId, evidence, 0L);
            verify(evidenceQueryService).toDetailResponse(user, organizationId, evidence);
        }

        /**
         * Purpose:
         * Pins that an update strips the title and a padded description.
         *
         * Bigger picture:
         * An edit is a full replace, so the same rules as a create apply.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-07
         * @updated 2026-12-07
         */
        @Test
        @DisplayName("A padded title and description are stripped, as on a create")
        void paddedTexts_stripsThem() {
            // Arrange: the organization has EVD-01.
            ComplianceEvidence evidence = ComplianceEvidence.builder().id(evidenceId).organizationId(organizationId)
                    .key("EVD-01").type(ComplianceEvidenceType.FILE).build();
            when(evidenceValidator.ensureEvidenceExists(organizationId, evidenceId)).thenReturn(evidence);

            // Act: the admin saves the item with a padded title and description.
            service.updateEvidence(user, organizationId, evidenceId, new ComplianceEvidenceUpdateRequest(" Audit logs ",
                    "  Shipped to the SIEM  ", ComplianceEvidenceType.FILE, null, null, null, COLLECTED, null,
                    List.of(), 0L));

            // Assert: both texts are stored stripped.
            ComplianceEvidence updatedEvidence = theSavedEvidence();
            assertThat(updatedEvidence.getTitle()).isEqualTo("Audit logs");
            assertThat(updatedEvidence.getDescription()).isEqualTo("Shipped to the SIEM");
        }

        /**
         * Purpose:
         * Pins that a DRILL edit checks its control list against the drill ticket's control before the links change.
         *
         * Bigger picture:
         * Drill evidence proves the control its drill tests, so an edit must not drop that control.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-09
         * @updated 2026-12-09
         */
        @Test
        @DisplayName("A DRILL edit checks that the drill's control stays listed before replacing the links")
        void drillEvidence_checksTheDrillControlBeforeTheLinks() {
            // Arrange: EVD-01 is a DRILL item; the drill ticket tests one control, which the edit lists.
            ComplianceEvidence evidence = ComplianceEvidence.builder().id(evidenceId).organizationId(organizationId)
                    .key("EVD-01").type(ComplianceEvidenceType.DRILL).build();
            UUID controlId = UUID.randomUUID();
            Ticket ticket = Ticket.builder().id(sourceId).type(TicketType.DRILL).controlId(controlId).build();
            ComplianceControl control = ComplianceControl.builder().id(controlId).build();
            List<UUID> controlIds = List.of(controlId);
            when(evidenceValidator.ensureEvidenceExists(organizationId, evidenceId)).thenReturn(evidence);
            when(evidenceValidator.ensureDrillTicket(user.getId(), organizationId, sourceId)).thenReturn(ticket);
            when(evidenceValidator.ensureControlsExist(organizationId, controlIds)).thenReturn(List.of(control));

            // Act
            service.updateEvidence(user, organizationId, evidenceId,
                    anUpdateRequest(ComplianceEvidenceType.DRILL, null, sourceId, null, controlIds, 0L));

            // Assert: the control list was checked against the drill before the links were replaced.
            InOrder order = inOrder(evidenceValidator);
            order.verify(evidenceValidator).ensureDrillControlListed(ticket, controlIds);
            order.verify(evidenceValidator).ensureControlsExist(organizationId, controlIds);
            ComplianceEvidence updatedEvidence = theSavedEvidence();
            assertThat(updatedEvidence.getTicketId()).isEqualTo(sourceId);
            assertThat(updatedEvidence.getControls()).containsExactly(control);
        }
    }

    /**
     * Purpose:
     * Pins how {@link ComplianceEvidenceServiceImpl#deleteEvidence} removes an evidence item from the register.
     *
     * Bigger picture:
     * A deleted item is hidden, not removed, so its history stays.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-07
     */
    @Nested
    @DisplayName("Deleting an evidence item")
    class DeleteEvidence {

        /**
         * Purpose:
         * Pins that a delete marks the item deleted through the repository and never removes the row.
         *
         * Bigger picture:
         * The row, its control links and its files stay so the record an audit cited is kept.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-06
         * @updated 2026-12-07
         */
        @Test
        @DisplayName("A deleted item is marked deleted and keeps its row, links and files")
        void evidenceOfTheOrganization_isMarkedDeletedWithoutRemovingItsLinks() {
            // Arrange: the organization has the item.
            ComplianceEvidence evidence = ComplianceEvidence.builder().id(evidenceId).build();
            when(evidenceValidator.ensureEvidenceExists(organizationId, evidenceId)).thenReturn(evidence);

            // Act: the admin deletes the item.
            service.deleteEvidence(user, organizationId, evidenceId);

            // Assert: the item is marked deleted and its row is never removed.
            verify(evidenceRepository).deleteByIdWithoutRelations(evidenceId);
            verify(evidenceRepository, never()).delete(any(ComplianceEvidence.class));
        }
    }
}
