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
import com.korur.oba.apps.kazan.compliance.dto.request.ComplianceEvidenceCreateRequest;
import com.korur.oba.apps.kazan.compliance.dto.request.ComplianceEvidenceUpdateRequest;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceControl;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceEvidence;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceEvidenceType;
import com.korur.oba.apps.kazan.compliance.mapper.ComplianceEvidenceMapper;
import com.korur.oba.apps.kazan.compliance.mapper.ComplianceEvidenceMapperHelper;
import com.korur.oba.apps.kazan.compliance.repository.ComplianceEvidenceRepository;
import com.korur.oba.apps.kazan.compliance.service.ComplianceEvidenceQueryService;
import com.korur.oba.apps.kazan.compliance.service.ComplianceSettingQueryService;
import com.korur.oba.apps.kazan.compliance.service.ComplianceSettingService;
import com.korur.oba.apps.kazan.compliance.validator.ComplianceEvidenceValidator;
import com.korur.oba.apps.kazan.exception.ExceptionDomainKazanError;
import com.korur.oba.apps.kazan.pullrequest.entity.PullRequestShare;
import com.korur.oba.apps.kazan.ticket.entity.Ticket;
import com.korur.oba.dojo.exception.internal.business.ConflictException;
import com.korur.oba.dojo.exception.internal.business.ValidationException;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.identity.entity.User;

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
 * @updated 2026-12-06
 */
@ExtendWith(MockitoExtension.class)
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
    private ComplianceSettingService settingService;

    // Reads the evidence key prefix.
    @Mock
    private ComplianceSettingQueryService settingQueryService;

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
                new ComplianceEvidenceMapperHelper(evidenceValidator), evidenceQueryService,
                settingService, settingQueryService, loggingService);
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
     * @updated 2026-12-06
     * @param type the evidence type
     * @param pullRequestId ID of a pull request share, or null
     * @param ticketId ID of a ticket, or null
     * @param backupRunId ID of a backup run, or null
     * @return the evidence create request
     */
    private static ComplianceEvidenceCreateRequest createRequest(ComplianceEvidenceType type, UUID pullRequestId,
                                                                 UUID ticketId, UUID backupRunId) {
        return new ComplianceEvidenceCreateRequest(" Audit logs ", null, type, pullRequestId, ticketId, backupRunId,
                COLLECTED, null);
    }

    /**
     * Purpose:
     * Builds an evidence update request like {@link #createRequest}, with the given controls and based on the given
     * version.
     *
     * Bigger picture:
     * An update names the full control set and the version it was edited against, so the tests can replace links and
     * send the stored version or a stale one.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param type the evidence type
     * @param pullRequestId ID of a pull request share, or null
     * @param ticketId ID of a ticket, or null
     * @param backupRunId ID of a backup run, or null
     * @param controlIds the full set of control IDs the evidence proves
     * @param version the evidence version the edit is based on
     * @return the evidence update request
     */
    private static ComplianceEvidenceUpdateRequest updateRequest(ComplianceEvidenceType type, UUID pullRequestId,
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
     * @updated 2026-12-06
     * @return the saved item
     */
    private ComplianceEvidence saved() {
        ArgumentCaptor<ComplianceEvidence> captor = ArgumentCaptor.forClass(ComplianceEvidence.class);
        verify(evidenceRepository).saveAndFlush(captor.capture());
        return captor.getValue();
    }

    /**
     * Purpose:
     * Groups the tests of an evidence create.
     *
     * Bigger picture:
     * A create is the only write that issues a number, so the order of the checks and the counter matters here.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     */
    @Nested
    class CreateEvidence {

        /**
         * Purpose:
         * Pins that a pull request item checks the request, the validity and the share in that order, then takes number
         * 9 and key EVD-09, sets only the share, strips the title and records the caller as collector, creator and
         * editor.
         *
         * Bigger picture:
         * The collector is who an auditor asks about the item, and the checks come first so a refused item takes no
         * number.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-06
         * @updated 2026-12-06
         */
        @Test
        void pullRequestEvidence_setsTheShareKeyAndCollectorBeforeTheFlush() {
            PullRequestShare share = PullRequestShare.builder().id(sourceId).build();
            ComplianceEvidenceCreateRequest request = createRequest(ComplianceEvidenceType.PULL_REQUEST, sourceId, null,
                    null);
            when(evidenceValidator.ensurePullRequestShare(organizationId, sourceId)).thenReturn(share);
            when(settingService.nextEvidenceNumber(organizationId)).thenReturn(9);
            when(settingQueryService.getEvidenceKeyPrefix(organizationId)).thenReturn("EVD");

            service.createEvidence(user, organizationId, request);

            ComplianceEvidence evidence = saved();
            assertThat(evidence.getOrganizationId()).isEqualTo(organizationId);
            assertThat(evidence.getNumber()).isEqualTo(9);
            assertThat(evidence.getKey()).isEqualTo("EVD-09");
            assertThat(evidence.getTitle()).isEqualTo("Audit logs");
            assertThat(evidence.getPullRequestShareId()).isEqualTo(share.getId());
            assertThat(evidence.getTicketId()).isNull();
            assertThat(evidence.getBackupRunId()).isNull();
            assertThat(evidence.getCollectedById()).isEqualTo(user.getId());
            assertThat(evidence.getCreatedById()).isEqualTo(user.getId());
            assertThat(evidence.getUpdatedById()).isEqualTo(user.getId());
            InOrder order = inOrder(evidenceValidator, settingService, evidenceRepository, evidenceQueryService);
            order.verify(evidenceValidator).validateSourceMatchesType(ComplianceEvidenceType.PULL_REQUEST, sourceId,
                    null, null);
            order.verify(evidenceValidator).validateValidity(COLLECTED, null);
            order.verify(evidenceValidator).ensurePullRequestShare(organizationId, sourceId);
            order.verify(settingService).nextEvidenceNumber(organizationId);
            order.verify(evidenceRepository).saveAndFlush(evidence);
            order.verify(evidenceQueryService).toDetailResponse(user, organizationId, evidence);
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
         * @updated 2026-12-06
         */
        @Test
        void ticketEvidence_setsTheTicket() {
            Ticket ticket = Ticket.builder().id(sourceId).build();
            when(evidenceValidator.ensureTicket(user.getId(), organizationId, sourceId)).thenReturn(ticket);
            when(settingQueryService.getEvidenceKeyPrefix(organizationId)).thenReturn("EVD");

            service.createEvidence(user, organizationId,
                    createRequest(ComplianceEvidenceType.TICKET, null, sourceId, null));

            assertThat(saved().getTicketId()).isEqualTo(ticket.getId());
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
         * @updated 2026-12-06
         */
        @Test
        void fileEvidence_looksUpNoSource() {
            when(settingQueryService.getEvidenceKeyPrefix(organizationId)).thenReturn("EVD");

            service.createEvidence(user, organizationId, createRequest(ComplianceEvidenceType.FILE, null, null, null));

            ComplianceEvidence evidence = saved();
            assertThat(evidence.getPullRequestShareId()).isNull();
            assertThat(evidence.getTicketId()).isNull();
            assertThat(evidence.getBackupRunId()).isNull();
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
         * @updated 2026-12-06
         */
        @Test
        void sourceOfAnotherType_isRefusedBeforeANumberIsIssued() {
            ComplianceEvidenceCreateRequest request = createRequest(ComplianceEvidenceType.FILE, sourceId, null, null);
            doThrow(new ValidationException(ExceptionDomainKazanError.VAL_COMPLIANCE_EVIDENCE_SOURCE_INVALID,
                    Map.of())).when(evidenceValidator).validateSourceMatchesType(ComplianceEvidenceType.FILE, sourceId,
                    null, null);

            assertThatThrownBy(() -> service.createEvidence(user, organizationId, request))
                    .isInstanceOf(ValidationException.class);

            verify(settingService, never()).nextEvidenceNumber(organizationId);
            verify(evidenceRepository, never()).saveAndFlush(any());
        }
    }

    /**
     * Purpose:
     * Groups the tests of an evidence update.
     *
     * Bigger picture:
     * An update may change the type and its source but never the key.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     */
    @Nested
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
         * @updated 2026-12-06
         */
        @Test
        void newType_replacesTheSourceAndClearsTheOldOne() {
            ComplianceEvidence evidence = ComplianceEvidence.builder().id(evidenceId).organizationId(organizationId)
                    .key("EVD-01").type(ComplianceEvidenceType.PULL_REQUEST)
                    .pullRequestShareId(UUID.randomUUID()).build();
            BackupRun run = BackupRun.builder().id(sourceId).build();
            when(evidenceValidator.ensureEvidenceExists(organizationId, evidenceId)).thenReturn(evidence);
            when(evidenceValidator.ensureBackupRun(organizationId, sourceId)).thenReturn(run);

            service.updateEvidence(user, organizationId, evidenceId,
                    updateRequest(ComplianceEvidenceType.BACKUP_RUN, null, null, sourceId, List.of(), 0L));

            ComplianceEvidence updated = saved();
            assertThat(updated.getType()).isEqualTo(ComplianceEvidenceType.BACKUP_RUN);
            assertThat(updated.getBackupRunId()).isEqualTo(run.getId());
            assertThat(updated.getPullRequestShareId()).isNull();
            assertThat(updated.getKey()).isEqualTo("EVD-01");
            assertThat(updated.getUpdatedById()).isEqualTo(user.getId());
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
         * @updated 2026-12-06
         */
        @Test
        void staleVersion_throwsConflictAndChangesNothing() {
            ComplianceEvidence evidence = ComplianceEvidence.builder().id(evidenceId).organizationId(organizationId)
                    .title("Old").type(ComplianceEvidenceType.FILE).version(4L).build();
            ComplianceControl kept = ComplianceControl.builder().id(UUID.randomUUID()).build();
            evidence.getControls().add(kept);
            when(evidenceValidator.ensureEvidenceExists(organizationId, evidenceId)).thenReturn(evidence);
            doThrow(new ConflictException(ExceptionDomainKazanError.STA_COMPLIANCE_EVIDENCE_VERSION_OUTDATED,
                    Map.of())).when(evidenceValidator).ensureVersion(organizationId, evidence, 3L);

            assertThatThrownBy(() -> service.updateEvidence(user, organizationId, evidenceId,
                    updateRequest(ComplianceEvidenceType.FILE, null, null, null, List.of(), 3L)))
                    .isInstanceOf(ConflictException.class);

            assertThat(evidence.getTitle()).isEqualTo("Old");
            assertThat(evidence.getControls()).containsExactly(kept);
            verify(evidenceValidator, never()).ensureControlsExist(any(), any());
            verify(evidenceRepository, never()).saveAndFlush(any());
        }

        /**
         * Purpose:
         * Pins that the control list of an edit replaces the old links with controls of the organization and that the
         * caller becomes the editor.
         *
         * Bigger picture:
         * The join table has no organization column, so the validator check inside the replace is the only guard, and
         * the list is a full set, so a control left out is unlinked.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-06
         * @updated 2026-12-06
         */
        @Test
        void controlList_replacesTheLinksWithControlsOfTheOrganization() {
            ComplianceEvidence evidence = ComplianceEvidence.builder().id(evidenceId).organizationId(organizationId)
                    .type(ComplianceEvidenceType.FILE).build();
            evidence.getControls().add(ComplianceControl.builder().id(UUID.randomUUID()).build());
            ComplianceControl control = ComplianceControl.builder().id(UUID.randomUUID()).build();
            when(evidenceValidator.ensureEvidenceExists(organizationId, evidenceId)).thenReturn(evidence);
            when(evidenceValidator.ensureControlsExist(organizationId, List.of(control.getId())))
                    .thenReturn(List.of(control));

            service.updateEvidence(user, organizationId, evidenceId,
                    updateRequest(ComplianceEvidenceType.FILE, null, null, null, List.of(control.getId()), 0L));

            assertThat(saved().getControls()).containsExactly(control);
            assertThat(evidence.getUpdatedById()).isEqualTo(user.getId());
            verify(evidenceValidator).ensureVersion(organizationId, evidence, 0L);
            verify(evidenceQueryService).toDetailResponse(user, organizationId, evidence);
        }
    }

    /**
     * Purpose:
     * Groups the tests of the text normalisation of evidence create and update.
     *
     * Bigger picture:
     * The mapper copies texts as sent, so the service strips the title and stores a blank description as null.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-07
     * @updated 2026-12-07
     */
    @Nested
    class NormalizeTexts {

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
        void create_paddedTitleAndBlankDescription_stripsAndClears() {
            when(settingQueryService.getEvidenceKeyPrefix(organizationId)).thenReturn("EVD");

            service.createEvidence(user, organizationId, new ComplianceEvidenceCreateRequest("  Audit logs  ", "   ",
                    ComplianceEvidenceType.FILE, null, null, null, COLLECTED, null));

            ComplianceEvidence evidence = saved();
            assertThat(evidence.getTitle()).isEqualTo("Audit logs");
            assertThat(evidence.getDescription()).isNull();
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
        void update_paddedTexts_stripsThem() {
            ComplianceEvidence evidence = ComplianceEvidence.builder().id(evidenceId).organizationId(organizationId)
                    .key("EVD-01").type(ComplianceEvidenceType.FILE).build();
            when(evidenceValidator.ensureEvidenceExists(organizationId, evidenceId)).thenReturn(evidence);

            service.updateEvidence(user, organizationId, evidenceId, new ComplianceEvidenceUpdateRequest(" Audit logs ",
                    "  Shipped to the SIEM  ", ComplianceEvidenceType.FILE, null, null, null, COLLECTED, null,
                    List.of(), 0L));

            ComplianceEvidence updated = saved();
            assertThat(updated.getTitle()).isEqualTo("Audit logs");
            assertThat(updated.getDescription()).isEqualTo("Shipped to the SIEM");
        }
    }

    /**
     * Purpose:
     * Groups the tests of an evidence delete.
     *
     * Bigger picture:
     * A deleted item is hidden, not removed, so its history stays.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     */
    @Nested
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
         * @updated 2026-12-06
         */
        @Test
        void evidenceOfTheOrganization_isMarkedDeletedWithoutRemovingItsLinks() {
            ComplianceEvidence evidence = ComplianceEvidence.builder().id(evidenceId).build();
            when(evidenceValidator.ensureEvidenceExists(organizationId, evidenceId)).thenReturn(evidence);

            service.deleteEvidence(user, organizationId, evidenceId);

            verify(evidenceRepository).deleteByIdWithoutRelations(evidenceId);
            verify(evidenceRepository, never()).delete(any(ComplianceEvidence.class));
        }
    }
}
