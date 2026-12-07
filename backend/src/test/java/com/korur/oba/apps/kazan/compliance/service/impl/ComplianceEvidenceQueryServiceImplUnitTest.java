package com.korur.oba.apps.kazan.compliance.service.impl;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mapstruct.factory.Mappers;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

// 3. Java SDK
import java.util.List;
import java.util.Map;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.backup.entity.BackupRun;
import com.korur.oba.apps.kazan.backup.service.BackupRunQueryService;
import com.korur.oba.apps.kazan.compliance.dto.projection.ComplianceControlLinkProjection;
import com.korur.oba.apps.kazan.compliance.dto.request.ComplianceEvidenceQueryRequest;
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceEvidenceDetailResponse;
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceEvidenceListResponse;
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceRequirementControlResponse;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceControl;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceEvidence;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceControlOutcome;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceEvidenceType;
import com.korur.oba.apps.kazan.compliance.helper.ComplianceLinkGrouper;
import com.korur.oba.apps.kazan.compliance.helper.ComplianceUserLookup;
import com.korur.oba.apps.kazan.compliance.mapper.ComplianceEvidenceMapper;
import com.korur.oba.apps.kazan.compliance.repository.ComplianceEvidenceRepository;
import com.korur.oba.apps.kazan.compliance.validator.ComplianceEvidenceValidator;
import com.korur.oba.apps.kazan.exception.ExceptionDomainKazanError;
import com.korur.oba.apps.kazan.pullrequest.entity.PullRequestShare;
import com.korur.oba.apps.kazan.pullrequest.service.PullRequestShareQueryService;
import com.korur.oba.apps.kazan.ticket.entity.Ticket;
import com.korur.oba.apps.kazan.ticket.service.TicketQueryService;
import com.korur.oba.dojo.dto.SortResolver;
import com.korur.oba.dojo.exception.internal.business.NotFoundException;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.identity.service.UserQueryService;

/**
 * Purpose:
 * Pins the evidence reads: a list reads the controls of all its items in one query and gives each item only its own,
 * and the attachment access rule and the backup domain read single facts from here.
 *
 * Bigger picture:
 * Evidence is what proves a control in an audit, so each item must show exactly the controls it proves, and other
 * domains ask this service instead of reading the evidence tables themselves.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-06
 * @updated 2026-12-06
 */
@ExtendWith(MockitoExtension.class)
class ComplianceEvidenceQueryServiceImplUnitTest {

    // The organization whose evidence every test reads.
    private final UUID organizationId = UUID.randomUUID();

    // The member who reads the register; their board memberships decide which cited tickets show.
    private final User reader = User.builder().id(UUID.randomUUID()).build();

    // Answers the evidence items, their control links and the backup source check.
    @Mock
    private ComplianceEvidenceRepository evidenceRepository;

    // Finds a live evidence item by ID.
    @Mock
    private ComplianceEvidenceValidator evidenceValidator;

    // Answers the collectors and last editors of the listed items.
    @Mock
    private UserQueryService userQueryService;

    // Answers the pull request shares the listed items cite.
    @Mock
    private PullRequestShareQueryService pullRequestShareQueryService;

    // Answers the tickets the listed items cite.
    @Mock
    private TicketQueryService ticketQueryService;

    // Answers the backup runs the listed items cite.
    @Mock
    private BackupRunQueryService backupRunQueryService;

    // The service under test, with the real mapper, link grouper and sort resolver.
    private ComplianceEvidenceQueryServiceImpl service;

    /**
     * Purpose:
     * Builds the service with mocked repository and validator and the real mapper, link grouper and sort resolver.
     *
     * Bigger picture:
     * Only the database and the lookup are mocked, so the test pins the grouping the client actually gets.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     */
    @BeforeEach
    void setUp() {
        service = new ComplianceEvidenceQueryServiceImpl(evidenceRepository,
                Mappers.getMapper(ComplianceEvidenceMapper.class), evidenceValidator, new ComplianceLinkGrouper(),
                new ComplianceUserLookup(userQueryService), pullRequestShareQueryService, ticketQueryService,
                backupRunQueryService, new SortResolver(new LoggingService()));
    }

    /**
     * Purpose:
     * Pins that a listed item carries only the controls linked to it and an item without links carries none.
     *
     * Bigger picture:
     * A control shown under the wrong item would claim proof that does not exist.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     */
    @SuppressWarnings("unchecked")
    @Test
    void listEvidence_eachItemGetsItsOwnControls() {
        ComplianceEvidence linked = ComplianceEvidence.builder().id(UUID.randomUUID()).key("EVD-01")
                .type(ComplianceEvidenceType.FILE).build();
        ComplianceEvidence bare = ComplianceEvidence.builder().id(UUID.randomUUID()).key("EVD-02")
                .type(ComplianceEvidenceType.FILE).build();
        ComplianceControlLinkProjection link = mock(ComplianceControlLinkProjection.class);
        when(link.getOwnerId()).thenReturn(linked.getId());
        when(link.getControlKey()).thenReturn("KCTL-03");
        when(link.getOutcome()).thenReturn(ComplianceControlOutcome.PASS);
        when(evidenceRepository.findAll(any(Specification.class), any(Sort.class))).thenReturn(List.of(linked, bare));
        when(evidenceRepository.findControlLinksByEvidenceIds(organizationId, List.of(linked.getId(), bare.getId())))
                .thenReturn(List.of(link));

        List<ComplianceEvidenceListResponse> responses = service.listEvidence(reader, organizationId,
                new ComplianceEvidenceQueryRequest());

        assertThat(responses.get(0).controls()).extracting(ComplianceRequirementControlResponse::key)
                .containsExactly("KCTL-03");
        assertThat(responses.get(1).controls()).isEmpty();
    }

    /**
     * Purpose:
     * Pins that an empty list answers empty without reading any control links.
     *
     * Bigger picture:
     * An IN query with no IDs is wasted work, and on some databases invalid SQL.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     */
    @SuppressWarnings("unchecked")
    @Test
    void listEvidence_noItems_readsNoControls() {
        when(evidenceRepository.findAll(any(Specification.class), any(Sort.class))).thenReturn(List.of());

        assertThat(service.listEvidence(reader, organizationId, new ComplianceEvidenceQueryRequest())).isEmpty();

        verify(evidenceRepository, never()).findControlLinksByEvidenceIds(any(), anyCollection());
    }

    /**
     * Purpose:
     * Pins that reading one evidence item answers its detail with the IDs of its linked controls and its version.
     *
     * Bigger picture:
     * An update replaces the control links with the IDs it sends, so the edit screen must read the real link set
     * and the version the save sends back.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     */
    @Test
    void getEvidence_evidenceExists_returnsItsDetailWithControlIdsAndVersion() {
        ComplianceControl control = ComplianceControl.builder().id(UUID.randomUUID()).build();
        ComplianceEvidence evidence = ComplianceEvidence.builder().id(UUID.randomUUID()).key("KEVD-04")
                .type(ComplianceEvidenceType.FILE).version(3).build();
        evidence.getControls().add(control);
        when(evidenceValidator.ensureEvidenceExists(organizationId, evidence.getId())).thenReturn(evidence);

        ComplianceEvidenceDetailResponse response = service.getEvidence(reader, organizationId, evidence.getId());

        assertThat(response.id()).isEqualTo(evidence.getId());
        assertThat(response.key()).isEqualTo("KEVD-04");
        assertThat(response.controlIds()).containsExactly(control.getId());
        assertThat(response.version()).isEqualTo(3);
    }

    /**
     * Purpose:
     * Pins that the detail lists the IDs of the stored control links sorted by their text form, so an ID starting with
     * "ff" comes after one starting with "00".
     *
     * Bigger picture:
     * The edit screen sends the list back unchanged as the full set of the update and compares it with what it read,
     * so it needs the order PostgreSQL gives UUIDs; Java's UUID order compares signed numbers and would put the "ff"
     * ID first.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-07
     * @updated 2026-12-07
     */
    @Test
    void toDetailResponse_storedControls_answersTheControlIdsSortedByText() {
        UUID low = UUID.fromString("00000000-0000-4000-8000-000000000001");
        UUID high = UUID.fromString("ffffffff-0000-4000-8000-000000000001");
        ComplianceEvidence evidence = ComplianceEvidence.builder().id(UUID.randomUUID())
                .type(ComplianceEvidenceType.FILE).build();
        evidence.getControls().add(ComplianceControl.builder().id(high).build());
        evidence.getControls().add(ComplianceControl.builder().id(low).build());

        ComplianceEvidenceDetailResponse response = service.toDetailResponse(reader, organizationId, evidence);

        assertThat(response.controlIds()).containsExactly(low, high);
    }

    /**
     * Purpose:
     * Pins that evidence without control links, and evidence whose link set was never loaded, both answer an empty
     * control ID list.
     *
     * Bigger picture:
     * A client sends the list back as it came, so a null list would clear or break the next update.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-07
     * @updated 2026-12-07
     */
    @Test
    void toDetailResponse_noOrMissingControlSet_answersAnEmptyList() {
        ComplianceEvidence unlinked = ComplianceEvidence.builder().id(UUID.randomUUID())
                .type(ComplianceEvidenceType.FILE).build();
        ComplianceEvidence unloaded = ComplianceEvidence.builder().id(UUID.randomUUID())
                .type(ComplianceEvidenceType.FILE).build();
        unloaded.setControls(null);

        assertThat(service.toDetailResponse(reader, organizationId, unlinked).controlIds()).isNotNull().isEmpty();
        assertThat(service.toDetailResponse(reader, organizationId, unloaded).controlIds()).isNotNull().isEmpty();
    }

    /**
     * Purpose:
     * Pins that an evidence item the organization does not have answers not found and reads no links.
     *
     * Bigger picture:
     * An item of another organization, a deleted one and a missing one answer the same, so a caller cannot probe
     * IDs.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     */
    @Test
    void getEvidence_evidenceNotFound_throwsNotFoundException() {
        UUID evidenceId = UUID.randomUUID();
        when(evidenceValidator.ensureEvidenceExists(organizationId, evidenceId)).thenThrow(new NotFoundException(
                ExceptionDomainKazanError.NOT_COMPLIANCE_EVIDENCE_FOUND, Map.of("evidenceId", evidenceId)));

        assertThatThrownBy(() -> service.getEvidence(reader, organizationId, evidenceId))
                .isInstanceOf(NotFoundException.class);

        verify(evidenceRepository, never()).findControlLinksByEvidenceIds(any(), anyCollection());
    }

    /**
     * Purpose:
     * Pins that the entity lookup by ID goes through the validator and answers its result.
     *
     * Bigger picture:
     * The attachment access rule uses this lookup, so a deleted item reads as missing there too.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     */
    @Test
    void getEntityById_asksTheValidator() {
        UUID evidenceId = UUID.randomUUID();
        ComplianceEvidence evidence = ComplianceEvidence.builder().id(evidenceId).build();
        when(evidenceValidator.ensureEvidenceExistsById(evidenceId)).thenReturn(evidence);

        assertThat(service.getEntityById(evidenceId)).isSameAs(evidence);
    }

    /**
     * Purpose:
     * Pins that the backup source check answers what the repository finds for the organization and source.
     *
     * Bigger picture:
     * The backup domain refuses to delete a source whose runs still prove a control, and asks here instead of reading
     * compliance tables.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     */
    @Test
    void isBackupSourceInUse_readsTheRepository() {
        UUID sourceId = UUID.randomUUID();
        when(evidenceRepository.existsByOrganizationIdAndBackupRunSourceId(organizationId, sourceId))
                .thenReturn(true);

        assertThat(service.isBackupSourceInUse(organizationId, sourceId)).isTrue();
    }

    /**
     * Purpose:
     * Checks that a list of a ticket item and a backup run item reads each source kind and the members once and
     * fills the display fields of each row from its own source.
     *
     * Bigger picture:
     * Evidence keeps its source and members as plain IDs, so the register gets ticket keys, run names and member names
     * from one query per kind for the whole list, through each domain's own query service.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     */
    @Test
    void listEvidence_ticketAndRunItems_loadEachSourceKindAndTheMembersOnce() {
        User collector = User.builder().id(UUID.randomUUID()).build();
        Ticket ticket = Ticket.builder().id(UUID.randomUUID()).key("OPS-42").title("Restore test").build();
        BackupRun run = BackupRun.builder().id(UUID.randomUUID()).externalName("vm-prod-01").build();
        ComplianceEvidence ticketItem = ComplianceEvidence.builder().id(UUID.randomUUID())
                .type(ComplianceEvidenceType.TICKET).ticketId(ticket.getId()).collectedById(collector.getId()).build();
        ComplianceEvidence runItem = ComplianceEvidence.builder().id(UUID.randomUUID())
                .type(ComplianceEvidenceType.BACKUP_RUN).backupRunId(run.getId()).collectedById(collector.getId())
                .build();
        when(evidenceRepository.findAll(any(Specification.class), any(Sort.class)))
                .thenReturn(List.of(ticketItem, runItem));
        when(userQueryService.getUserEntitiesByIds(List.of(collector.getId()))).thenReturn(List.of(collector));
        when(ticketQueryService.getAccessibleTickets(reader.getId(), organizationId, List.of(ticket.getId())))
                .thenReturn(List.of(ticket));
        when(backupRunQueryService.findRunsByIds(eq(organizationId), anyCollection())).thenReturn(List.of(run));
        when(pullRequestShareQueryService.findSharesByIds(eq(organizationId), anyCollection()))
                .thenReturn(List.<PullRequestShare>of());

        List<ComplianceEvidenceListResponse> responses = service.listEvidence(reader, organizationId,
                new ComplianceEvidenceQueryRequest());

        assertThat(responses.get(0).ticketKey()).isEqualTo("OPS-42");
        assertThat(responses.get(0).backupRunName()).isNull();
        assertThat(responses.get(1).backupRunName()).isEqualTo("vm-prod-01");
        assertThat(responses.get(1).ticketKey()).isNull();
        assertThat(responses).extracting(ComplianceEvidenceListResponse::collectedById)
                .containsExactly(collector.getId(), collector.getId());
        verify(userQueryService).getUserEntitiesByIds(List.of(collector.getId()));
        verify(ticketQueryService).getAccessibleTickets(reader.getId(), organizationId, List.of(ticket.getId()));
        verify(backupRunQueryService).findRunsByIds(eq(organizationId), anyCollection());
    }

    /**
     * Purpose:
     * Pins how {@link ComplianceEvidenceQueryServiceImpl#listEvidence} shows a cited ticket to a reader who cannot see
     * its board.
     *
     * Bigger picture:
     * A ticket's key and title are Kazan data only its board's members may read, so the register must not reveal
     * them to anyone else.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-07
     * @updated 2026-12-07
     */
    @Nested
    @DisplayName("Listing the evidence register")
    class ListEvidence {

        /**
         * Purpose:
         * Pins that a TICKET item whose ticket the reader cannot see shows the stored ticket ID without key or title.
         *
         * Bigger picture:
         * The item stays in the register, since it is the organization's evidence, but the ticket's own data stays
         * on its board.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-07
         * @updated 2026-12-07
         */
        @SuppressWarnings("unchecked")
        @Test
        @DisplayName("A ticket the reader cannot see shows only its ID, without key or title")
        void ticketTheReaderCannotSee_showsOnlyItsId() {
            // Arrange
            // The register holds one TICKET item, citing a ticket on a board the reader is no member of.
            UUID hiddenTicket = UUID.randomUUID();
            ComplianceEvidence ticketItem = ComplianceEvidence.builder().id(UUID.randomUUID())
                    .type(ComplianceEvidenceType.TICKET).ticketId(hiddenTicket).build();
            when(evidenceRepository.findAll(any(Specification.class), any(Sort.class))).thenReturn(List.of(ticketItem));
            when(ticketQueryService.getAccessibleTickets(reader.getId(), organizationId, List.of(hiddenTicket)))
                    .thenReturn(List.of());

            // Act: the reader opens the evidence register.
            List<ComplianceEvidenceListResponse> evidenceRows = service.listEvidence(reader, organizationId,
                    new ComplianceEvidenceQueryRequest());

            // Assert: the item is listed with the ticket's ID, but neither its key nor its title.
            assertThat(evidenceRows).extracting(ComplianceEvidenceListResponse::ticketId).containsExactly(hiddenTicket);
            assertThat(evidenceRows.getFirst().ticketKey()).isNull();
            assertThat(evidenceRows.getFirst().ticketTitle()).isNull();
        }
    }
}
