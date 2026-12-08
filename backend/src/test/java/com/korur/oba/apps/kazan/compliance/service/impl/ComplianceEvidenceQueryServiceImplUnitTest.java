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
 * @updated 2026-12-07
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("Reading compliance evidence")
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
                backupRunQueryService, new SortResolver(new LoggingService()), new LoggingService());
    }

    /**
     * Purpose:
     * Builds a control link row that ties one evidence item to one control.
     *
     * Bigger picture:
     * The detail reads its control IDs from these rows, so a test sets the links the database would answer.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-07
     * @updated 2026-12-07
     * @param evidenceId the evidence item that proves the control
     * @param controlId  the control the item proves
     * @return the link row
     */
    private static ComplianceControlLinkProjection aControlLink(UUID evidenceId, UUID controlId) {
        ComplianceControlLinkProjection link = mock(ComplianceControlLinkProjection.class);
        when(link.getOwnerId()).thenReturn(evidenceId);
        when(link.getControlId()).thenReturn(controlId);
        return link;
    }

    /**
     * Purpose:
     * Pins how {@link ComplianceEvidenceQueryServiceImpl#listEvidence} fills the rows of the evidence register.
     *
     * Bigger picture:
     * Each row must show exactly the controls it proves and its source, read once per kind for the whole list, and
     * a ticket's key and title are Kazan data only its board's members may read.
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
         * Pins that a listed item carries only the controls linked to it and an item without links carries none.
         *
         * Bigger picture:
         * A control shown under the wrong item would claim proof that does not exist.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-06
         * @updated 2026-12-07
         */
        @SuppressWarnings("unchecked")
        @Test
        @DisplayName("Each listed item shows only the controls linked to it")
        void twoItems_eachShowsItsOwnControls() {
            // Arrange
            // The register holds a linked item and a bare one; the one link row proves KCTL-03 for the linked item.
            ComplianceEvidence linkedItem = ComplianceEvidence.builder().id(UUID.randomUUID()).key("EVD-01")
                    .type(ComplianceEvidenceType.FILE).build();
            ComplianceEvidence bareItem = ComplianceEvidence.builder().id(UUID.randomUUID()).key("EVD-02")
                    .type(ComplianceEvidenceType.FILE).build();
            ComplianceControlLinkProjection controlLink = mock(ComplianceControlLinkProjection.class);
            when(controlLink.getOwnerId()).thenReturn(linkedItem.getId());
            when(controlLink.getControlKey()).thenReturn("KCTL-03");
            when(controlLink.getOutcome()).thenReturn(ComplianceControlOutcome.PASS);
            when(evidenceRepository.findAll(any(Specification.class), any(Sort.class)))
                    .thenReturn(List.of(linkedItem, bareItem));
            when(evidenceRepository.findControlLinksByEvidenceIds(organizationId,
                    List.of(linkedItem.getId(), bareItem.getId()))).thenReturn(List.of(controlLink));

            // Act: the reader opens the evidence register.
            List<ComplianceEvidenceListResponse> evidenceRows = service.listEvidence(reader, organizationId,
                    new ComplianceEvidenceQueryRequest());

            // Assert: the linked item shows KCTL-03 and the bare item shows no control.
            assertThat(evidenceRows.get(0).controls()).extracting(ComplianceRequirementControlResponse::key)
                    .containsExactly("KCTL-03");
            assertThat(evidenceRows.get(1).controls()).isEmpty();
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
         * @updated 2026-12-07
         */
        @SuppressWarnings("unchecked")
        @Test
        @DisplayName("An empty register answers empty without reading any control links")
        void noItems_answersEmptyAndReadsNoControls() {
            // Arrange: the organization has no evidence.
            when(evidenceRepository.findAll(any(Specification.class), any(Sort.class))).thenReturn(List.of());

            // Act: the reader opens the evidence register.
            List<ComplianceEvidenceListResponse> evidenceRows = service.listEvidence(reader, organizationId,
                    new ComplianceEvidenceQueryRequest());

            // Assert
            // The register is empty.
            assertThat(evidenceRows).isEmpty();
            // No control links were read.
            verify(evidenceRepository, never()).findControlLinksByEvidenceIds(any(), anyCollection());
        }

        /**
         * Purpose:
         * Checks that a list of a ticket item and a backup run item reads each source kind and the members once and
         * fills the display fields of each row from its own source.
         *
         * Bigger picture:
         * Evidence keeps its source and members as plain IDs, so the register gets ticket keys, run names and member
         * names from one query per kind for the whole list, through each domain's own query service.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-06
         * @updated 2026-12-07
         */
        @SuppressWarnings("unchecked")
        @Test
        @DisplayName("A ticket item and a backup run item read each source kind and the members once")
        void ticketAndRunItems_readEachSourceKindAndTheMembersOnce() {
            // Arrange
            // One member collected a TICKET item citing OPS-42 and a BACKUP_RUN item citing vm-prod-01.
            User collector = User.builder().id(UUID.randomUUID()).build();
            Ticket ticket = Ticket.builder().id(UUID.randomUUID()).key("OPS-42").title("Restore test").build();
            BackupRun run = BackupRun.builder().id(UUID.randomUUID()).externalName("vm-prod-01").build();
            ComplianceEvidence ticketItem = ComplianceEvidence.builder().id(UUID.randomUUID())
                    .type(ComplianceEvidenceType.TICKET).ticketId(ticket.getId()).collectedById(collector.getId())
                    .build();
            ComplianceEvidence runItem = ComplianceEvidence.builder().id(UUID.randomUUID())
                    .type(ComplianceEvidenceType.BACKUP_RUN).backupRunId(run.getId())
                    .collectedById(collector.getId()).build();
            when(evidenceRepository.findAll(any(Specification.class), any(Sort.class)))
                    .thenReturn(List.of(ticketItem, runItem));
            // The member, the ticket and the run are found; no pull request share is cited.
            when(userQueryService.getUserEntitiesByIds(List.of(collector.getId()))).thenReturn(List.of(collector));
            when(ticketQueryService.getAccessibleTickets(reader.getId(), organizationId, List.of(ticket.getId())))
                    .thenReturn(List.of(ticket));
            when(backupRunQueryService.findRunsByIds(eq(organizationId), anyCollection())).thenReturn(List.of(run));
            when(pullRequestShareQueryService.findSharesByIds(eq(organizationId), anyCollection()))
                    .thenReturn(List.<PullRequestShare>of());

            // Act: the reader opens the evidence register.
            List<ComplianceEvidenceListResponse> evidenceRows = service.listEvidence(reader, organizationId,
                    new ComplianceEvidenceQueryRequest());

            // Assert
            // The ticket row shows the ticket key and no run; the run row shows the run name and no ticket.
            assertThat(evidenceRows.get(0).ticketKey()).isEqualTo("OPS-42");
            assertThat(evidenceRows.get(0).backupRunName()).isNull();
            assertThat(evidenceRows.get(1).backupRunName()).isEqualTo("vm-prod-01");
            assertThat(evidenceRows.get(1).ticketKey()).isNull();
            // Both rows show their collector.
            assertThat(evidenceRows).extracting(ComplianceEvidenceListResponse::collectedById)
                    .containsExactly(collector.getId(), collector.getId());
            // The members, the tickets and the runs were each read once for the whole list.
            verify(userQueryService).getUserEntitiesByIds(List.of(collector.getId()));
            verify(ticketQueryService).getAccessibleTickets(reader.getId(), organizationId, List.of(ticket.getId()));
            verify(backupRunQueryService).findRunsByIds(eq(organizationId), anyCollection());
        }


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

    /**
     * Purpose:
     * Pins how {@link ComplianceEvidenceQueryServiceImpl#toDetailResponse} lists the controls of one evidence item.
     *
     * Bigger picture:
     * An update replaces the control links with the IDs it sends, so the edit screen must get the real link set in
     * the order it compares with.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-07
     * @updated 2026-12-07
     */
    @Nested
    @DisplayName("Building the detail of an evidence item")
    class ToDetailResponse {

        /**
         * Purpose:
         * Pins that the detail lists the IDs of the stored control links sorted by their text form, so an ID
         * starting with "ff" comes after one starting with "00".
         *
         * Bigger picture:
         * The edit screen sends the list back unchanged as the full set of the update and compares it with what it
         * read, so it needs the order PostgreSQL gives UUIDs; Java's UUID order compares signed numbers and would put
         * the "ff" ID first.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-07
         * @updated 2026-12-07
         */
        @Test
        @DisplayName("The control IDs are sorted by their text form, as PostgreSQL sorts UUIDs")
        void storedControls_answersTheControlIdsSortedByText() {
            // Arrange
            // The item proves two controls, and the link rows come back with the "ff" control first.
            UUID lowControlId = UUID.fromString("00000000-0000-4000-8000-000000000001");
            UUID highControlId = UUID.fromString("ffffffff-0000-4000-8000-000000000001");
            ComplianceEvidence evidence = ComplianceEvidence.builder().id(UUID.randomUUID())
                    .type(ComplianceEvidenceType.FILE).build();
            List<ComplianceControlLinkProjection> controlLinks = List.of(aControlLink(evidence.getId(), highControlId),
                    aControlLink(evidence.getId(), lowControlId));
            when(evidenceRepository.findControlLinksByEvidenceIds(organizationId, List.of(evidence.getId())))
                    .thenReturn(controlLinks);

            // Act: the detail of the item is built.
            ComplianceEvidenceDetailResponse evidenceDetail = service.toDetailResponse(reader, organizationId,
                    evidence);

            // Assert: the "00" control comes before the "ff" control.
            assertThat(evidenceDetail.controlIds()).containsExactly(lowControlId, highControlId);
        }

        /**
         * Purpose:
         * Pins that evidence without control links, and evidence whose link set was never loaded, both answer an
         * empty control ID list.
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
        @DisplayName("An item without control links answers an empty control ID list, never null")
        void noOrMissingControlSet_answersAnEmptyList() {
            // Arrange
            // One item has no control links; the other's control set was never loaded.
            ComplianceEvidence unlinkedItem = ComplianceEvidence.builder().id(UUID.randomUUID())
                    .type(ComplianceEvidenceType.FILE).build();
            ComplianceEvidence unloadedItem = ComplianceEvidence.builder().id(UUID.randomUUID())
                    .type(ComplianceEvidenceType.FILE).build();
            unloadedItem.setControls(null);

            // Act: the detail of each item is built.
            ComplianceEvidenceDetailResponse unlinkedDetail = service.toDetailResponse(reader, organizationId,
                    unlinkedItem);
            ComplianceEvidenceDetailResponse unloadedDetail = service.toDetailResponse(reader, organizationId,
                    unloadedItem);

            // Assert: both details carry an empty control ID list.
            assertThat(unlinkedDetail.controlIds()).isNotNull().isEmpty();
            assertThat(unloadedDetail.controlIds()).isNotNull().isEmpty();
        }
    }

    /**
     * Purpose:
     * Pins how {@link ComplianceEvidenceQueryServiceImpl#getEvidence} reads one evidence item for its edit screen.
     *
     * Bigger picture:
     * The edit screen shows the item's real control set and sends back the version it read, and an item the
     * organization does not have must read as missing.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-07
     * @updated 2026-12-07
     */
    @Nested
    @DisplayName("Reading one evidence item")
    class GetEvidence {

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
         * @updated 2026-12-07
         */
        @Test
        @DisplayName("An existing item answers its detail with its control IDs and version")
        void evidenceExists_answersItsDetailWithControlIdsAndVersion() {
            // Arrange
            // The organization has KEVD-04 at version 3, linked to one control.
            UUID controlId = UUID.randomUUID();
            ComplianceEvidence evidence = ComplianceEvidence.builder().id(UUID.randomUUID()).key("KEVD-04")
                    .type(ComplianceEvidenceType.FILE).version(3).build();
            evidence.getControls().add(ComplianceControl.builder().id(controlId).build());
            when(evidenceValidator.ensureEvidenceExists(organizationId, evidence.getId())).thenReturn(evidence);
            List<ComplianceControlLinkProjection> controlLinks = List.of(aControlLink(evidence.getId(), controlId));
            when(evidenceRepository.findControlLinksByEvidenceIds(organizationId, List.of(evidence.getId())))
                    .thenReturn(controlLinks);

            // Act: the reader opens the item.
            ComplianceEvidenceDetailResponse evidenceDetail = service.getEvidence(reader, organizationId,
                    evidence.getId());

            // Assert: the detail names the item, its one control and version 3.
            assertThat(evidenceDetail.id()).isEqualTo(evidence.getId());
            assertThat(evidenceDetail.key()).isEqualTo("KEVD-04");
            assertThat(evidenceDetail.controlIds()).containsExactly(controlId);
            assertThat(evidenceDetail.version()).isEqualTo(3);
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
         * @updated 2026-12-07
         */
        @Test
        @DisplayName("An item the organization does not have reads as not found, without reading links")
        void evidenceNotFound_throwsNotFoundAndReadsNoLinks() {
            // Arrange: the organization has no live item with this ID.
            UUID evidenceId = UUID.randomUUID();
            when(evidenceValidator.ensureEvidenceExists(organizationId, evidenceId)).thenThrow(new NotFoundException(
                    ExceptionDomainKazanError.NOT_COMPLIANCE_EVIDENCE_FOUND, Map.of("evidenceId", evidenceId)));

            // Act and Assert: opening the item fails as not found.
            assertThatThrownBy(() -> service.getEvidence(reader, organizationId, evidenceId))
                    .isInstanceOf(NotFoundException.class);

            // Assert: no control links were read.
            verify(evidenceRepository, never()).findControlLinksByEvidenceIds(any(), anyCollection());
        }
    }

    /**
     * Purpose:
     * Pins how {@link ComplianceEvidenceQueryServiceImpl#getEntityById} finds an item for the attachment access rule.
     *
     * Bigger picture:
     * The attachment access rule uses this lookup, so a deleted item reads as missing there too.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-07
     * @updated 2026-12-07
     */
    @Nested
    @DisplayName("Finding an evidence item for the attachment access rule")
    class GetEntityById {

        /**
         * Purpose:
         * Pins that the entity lookup by ID goes through the validator and answers its result.
         *
         * Bigger picture:
         * The validator leaves deleted items out, so the attachment rule never opens files of a deleted item.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-06
         * @updated 2026-12-07
         */
        @Test
        @DisplayName("A live item is found through the validator, so a deleted item reads as missing")
        void liveItem_answersTheItemTheValidatorFinds() {
            // Arrange: the validator finds a live item with this ID.
            UUID evidenceId = UUID.randomUUID();
            ComplianceEvidence evidence = ComplianceEvidence.builder().id(evidenceId).build();
            when(evidenceValidator.ensureEvidenceExistsById(evidenceId)).thenReturn(evidence);

            // Act: the attachment rule looks the item up.
            ComplianceEvidence foundEvidence = service.getEntityById(evidenceId);

            // Assert: the lookup answers the very item the validator found.
            assertThat(foundEvidence).isSameAs(evidence);
        }
    }

    /**
     * Purpose:
     * Pins how {@link ComplianceEvidenceQueryServiceImpl#isBackupSourceInUse} answers the backup domain.
     *
     * Bigger picture:
     * The backup domain refuses to delete a source whose runs still prove a control, and asks here instead of
     * reading compliance tables.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-07
     * @updated 2026-12-07
     */
    @Nested
    @DisplayName("Checking whether evidence cites a backup source")
    class IsBackupSourceInUse {

        /**
         * Purpose:
         * Pins that the backup source check answers what the repository finds for the organization and source.
         *
         * Bigger picture:
         * A source still cited by evidence must not be deleted, or the evidence would point at nothing.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-06
         * @updated 2026-12-07
         */
        @Test
        @DisplayName("A source whose runs evidence cites is in use")
        void sourceCitedByEvidence_answersInUse() {
            // Arrange: the organization has evidence citing a run of this source.
            UUID sourceId = UUID.randomUUID();
            when(evidenceRepository.existsByOrganizationIdAndBackupRunSourceId(organizationId, sourceId))
                    .thenReturn(true);

            // Act: the backup domain asks whether the source is in use.
            boolean sourceInUse = service.isBackupSourceInUse(organizationId, sourceId);

            // Assert: the source is in use.
            assertThat(sourceInUse).isTrue();
        }
    }

    @Nested
    @DisplayName("Checking whether TICKET evidence cites a ticket")
    class ExistsTicketEvidence {

        @Test
        @DisplayName("A ticket that live TICKET evidence of the organization cites has evidence")
        void ticketCitedByEvidence_answersTrue() {
            // Arrange: the organization has TICKET evidence that cites the ticket.
            UUID ticketId = UUID.randomUUID();
            when(evidenceRepository.existsByOrganizationIdAndTicketIdAndType(organizationId, ticketId,
                    ComplianceEvidenceType.TICKET)).thenReturn(true);

            // Act: the drill completion asks whether the ticket already proves its controls.
            boolean ticketHasEvidence = service.existsTicketEvidence(organizationId, ticketId);

            // Assert: the ticket has evidence.
            assertThat(ticketHasEvidence).isTrue();
        }

        @Test
        @DisplayName("A ticket that no live TICKET evidence cites has none")
        void ticketWithoutEvidence_answersFalse() {
            // Arrange: no evidence cites the ticket.
            UUID ticketId = UUID.randomUUID();
            when(evidenceRepository.existsByOrganizationIdAndTicketIdAndType(organizationId, ticketId,
                    ComplianceEvidenceType.TICKET)).thenReturn(false);

            // Act
            boolean ticketHasEvidence = service.existsTicketEvidence(organizationId, ticketId);

            // Assert
            assertThat(ticketHasEvidence).isFalse();
        }
    }
}
