package com.korur.oba.apps.kazan.ticket.mapper;

// 1. Framework-level
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

// 2. Third-party
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

// 3. Java SDK
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.backlog.entity.Backlog;
import com.korur.oba.apps.kazan.board.dto.response.BoardListResponse;
import com.korur.oba.apps.kazan.board.entity.Board;
import com.korur.oba.apps.kazan.board.mapper.BoardMapper;
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceRequirementControlResponse;
import com.korur.oba.apps.kazan.label.dto.response.LabelResponse;
import com.korur.oba.apps.kazan.label.mapper.LabelMapper;
import com.korur.oba.apps.kazan.milestone.entity.Milestone;
import com.korur.oba.apps.kazan.milestone.enums.MilestoneStatus;
import com.korur.oba.apps.kazan.playbook.entity.Playbook;
import com.korur.oba.apps.kazan.playbook.service.PlaybookQueryService;
import com.korur.oba.apps.kazan.project.dto.response.ProjectListResponse;
import com.korur.oba.apps.kazan.project.entity.Project;
import com.korur.oba.apps.kazan.project.mapper.ProjectMapper;
import com.korur.oba.apps.kazan.runbook.entity.Runbook;
import com.korur.oba.apps.kazan.runbook.service.RunbookQueryService;
import com.korur.oba.apps.kazan.sprint.entity.Sprint;
import com.korur.oba.apps.kazan.sprint.enums.SprintStatus;
import com.korur.oba.apps.kazan.systemactor.entity.SystemActor;
import com.korur.oba.apps.kazan.ticket.dto.internal.TicketComplianceLinksInternal;
import com.korur.oba.apps.kazan.ticket.dto.request.TicketCreateRequest;
import com.korur.oba.apps.kazan.ticket.dto.request.TicketDrillRequest;
import com.korur.oba.apps.kazan.ticket.dto.request.TicketUpdateRequest;
import com.korur.oba.apps.kazan.ticket.dto.response.AllTicketListResponse;
import com.korur.oba.apps.kazan.ticket.dto.response.HomeSummaryResponse;
import com.korur.oba.apps.kazan.ticket.dto.response.TicketAssigneeResponse;
import com.korur.oba.apps.kazan.ticket.dto.response.TicketBacklogResponse;
import com.korur.oba.apps.kazan.ticket.dto.response.TicketBoardResponse;
import com.korur.oba.apps.kazan.ticket.dto.response.TicketCreatedByResponse;
import com.korur.oba.apps.kazan.ticket.dto.response.TicketCreatedBySystemActorResponse;
import com.korur.oba.apps.kazan.ticket.dto.response.TicketDetailResponse;
import com.korur.oba.apps.kazan.ticket.dto.response.TicketDrillResponse;
import com.korur.oba.apps.kazan.ticket.dto.response.TicketListResponse;
import com.korur.oba.apps.kazan.ticket.dto.response.TicketMilestoneResponse;
import com.korur.oba.apps.kazan.ticket.dto.response.TicketParentResponse;
import com.korur.oba.apps.kazan.ticket.dto.response.TicketReviewerResponse;
import com.korur.oba.apps.kazan.ticket.dto.response.TicketSprintResponse;
import com.korur.oba.apps.kazan.ticket.entity.Ticket;
import com.korur.oba.apps.kazan.ticket.entity.TicketAssignee;
import com.korur.oba.apps.kazan.ticket.entity.TicketLabel;
import com.korur.oba.apps.kazan.ticket.entity.TicketReviewer;
import com.korur.oba.apps.kazan.ticket.entity.embedded.TicketDrill;
import com.korur.oba.apps.kazan.ticket.entity.embedded.TicketIncident;
import com.korur.oba.apps.kazan.ticket.enums.MissionRank;
import com.korur.oba.apps.kazan.ticket.enums.TicketDrillOutcome;
import com.korur.oba.apps.kazan.ticket.enums.TicketDrillType;
import com.korur.oba.apps.kazan.ticket.enums.TicketPriority;
import com.korur.oba.apps.kazan.ticket.enums.TicketStatus;
import com.korur.oba.apps.kazan.ticket.enums.TicketType;
import com.korur.oba.apps.kazan.ticket.helper.TicketComplianceLinkReader;
import com.korur.oba.apps.kazan.ticket.helper.TicketSeriesReader;
import com.korur.oba.apps.kazan.ticket.support.TicketUpdateRequestBuilder;
import com.korur.oba.apps.kazan.vulnerability.dto.response.VulnerabilitySummaryResponse;
import com.korur.oba.connect.azure.service.BlobUrlRewriterMapper;
import com.korur.oba.shrine.agent.service.AgentTicketRunReader;
import com.korur.oba.shrine.identity.entity.User;

@ExtendWith(MockitoExtension.class)
class TicketMapperUnitTest {

    private static final TicketComplianceLinksInternal NO_LINKS = new TicketComplianceLinksInternal(Map.of(),
            Map.of(), Map.of());

    @Mock
    private LabelMapper labelMapper;

    @Mock
    private TicketEmbeddedMapper ticketEmbeddedMapper;

    @Mock
    private ProjectMapper projectMapper;

    @Mock
    private BoardMapper boardMapper;

    @Mock
    private BlobUrlRewriterMapper blobUrlRewriterMapper;

    @Mock
    private TicketComplianceLinkReader ticketComplianceLinkReader;

    @Mock
    private TicketSeriesReader ticketSeriesReader;

    @Mock
    private PlaybookQueryService playbookQueryService;

    @Mock
    private RunbookQueryService runbookQueryService;

    @Mock
    private AgentTicketRunReader agentTicketRunReader;

    @InjectMocks
    private TicketMapper ticketMapper;

    private final UUID organizationId = UUID.randomUUID();

    private final UUID readerId = UUID.randomUUID();

    @Nested
    @DisplayName("Creating a ticket from a request")
    class ToEntity {

        @Test
        @DisplayName("Every field the request carries is copied, the incident review into the incident details")
        void fullRequest_copiesEveryField() {
            // Arrange: a request with every field the mapper copies set.
            Instant dueDate = Instant.parse("2026-12-31T00:00:00Z");
            TicketCreateRequest request = new TicketCreateRequest("Title", "Description", TicketType.INCIDENT,
                    TicketPriority.HIGH, TicketStatus.IN_PROGRESS, 5, MissionRank.L, "Root cause", "Lessons",
                    dueDate, null, null, null, null, null, null, null, null, List.of(), List.of(), List.of(), null,
                    null);

            // Act
            Ticket ticket = ticketMapper.toEntity(request);

            // Assert
            assertThat(ticket.getTitle()).isEqualTo("Title");
            assertThat(ticket.getDescription()).isEqualTo("Description");
            assertThat(ticket.getType()).isEqualTo(TicketType.INCIDENT);
            assertThat(ticket.getPriority()).isEqualTo(TicketPriority.HIGH);
            assertThat(ticket.getStatus()).isEqualTo(TicketStatus.IN_PROGRESS);
            assertThat(ticket.getWeight()).isEqualTo(5);
            assertThat(ticket.getMissionRank()).isEqualTo(MissionRank.L);
            assertThat(ticket.getDueDate()).isEqualTo(dueDate);
            assertThat(ticket.getIncident().getRca()).isEqualTo("Root cause");
            assertThat(ticket.getIncident().getLessonsLearned()).isEqualTo("Lessons");
            assertThat(ticket.getIncident().getIncidentKey()).isNull();
            assertThat(ticket.getIncident().getPlaybookId()).isNull();
            assertThat(ticket.getPercentage()).isZero();
            assertThat(ticket.getSubTickets()).isEmpty();
        }
    }

    @Nested
    @DisplayName("Applying a full update")
    class UpdateEntity {

        @Test
        @DisplayName("Every plain field is overwritten, the incident key stays and the status is left to the service")
        void fullUpdate_overwritesEveryPlainField() {
            // Arrange: a stored incident and an update that changes every plain field.
            Ticket ticket = Ticket.builder().title("Old").description("Old description").type(TicketType.BUG)
                    .status(TicketStatus.TODO).priority(TicketPriority.LOW).percentage(10).weight(1)
                    .missionRank(MissionRank.S).dueDate(Instant.parse("2026-01-01T00:00:00Z"))
                    .incident(TicketIncident.builder().incidentKey("alert-1").rca("Old cause").build()).build();
            Instant dueDate = Instant.parse("2026-12-31T00:00:00Z");
            Ticket wanted = Ticket.builder().title("New").description("New description").type(TicketType.INCIDENT)
                    .status(TicketStatus.IN_REVIEW).priority(TicketPriority.HIGHEST).percentage(80).weight(8)
                    .missionRank(MissionRank.XL).dueDate(dueDate)
                    .incident(TicketIncident.builder().rca("New cause").lessonsLearned("New lessons").build()).build();
            TicketUpdateRequest request = TicketUpdateRequestBuilder.resending(wanted).build();

            // Act
            ticketMapper.updateEntity(ticket, request);

            // Assert
            assertThat(ticket.getTitle()).isEqualTo("New");
            assertThat(ticket.getDescription()).isEqualTo("New description");
            assertThat(ticket.getType()).isEqualTo(TicketType.INCIDENT);
            assertThat(ticket.getPriority()).isEqualTo(TicketPriority.HIGHEST);
            assertThat(ticket.getPercentage()).isEqualTo(80);
            assertThat(ticket.getWeight()).isEqualTo(8);
            assertThat(ticket.getMissionRank()).isEqualTo(MissionRank.XL);
            assertThat(ticket.getDueDate()).isEqualTo(dueDate);
            assertThat(ticket.getIncident().getRca()).isEqualTo("New cause");
            assertThat(ticket.getIncident().getLessonsLearned()).isEqualTo("New lessons");
            assertThat(ticket.getIncident().getIncidentKey()).isEqualTo("alert-1");
            assertThat(ticket.getStatus()).isEqualTo(TicketStatus.TODO);
        }

        @Test
        @DisplayName("A null optional field clears it, and a ticket without incident details gets new ones")
        void nullOptionalFields_clearTheTicket() {
            // Arrange: a ticket without incident details and an update that leaves the optional fields empty.
            Ticket ticket = Ticket.builder().title("Old").description("Old description").weight(3)
                    .dueDate(Instant.parse("2026-01-01T00:00:00Z")).build();
            Ticket wanted = Ticket.builder().title("New").type(TicketType.BUG).percentage(0).build();
            TicketUpdateRequest request = TicketUpdateRequestBuilder.resending(wanted).build();

            // Act
            ticketMapper.updateEntity(ticket, request);

            // Assert
            assertThat(ticket.getDescription()).isNull();
            assertThat(ticket.getWeight()).isNull();
            assertThat(ticket.getDueDate()).isNull();
            assertThat(ticket.getIncident()).isNotNull();
            assertThat(ticket.getIncident().getRca()).isNull();
            assertThat(ticket.getIncident().getLessonsLearned()).isNull();
        }
    }

    @Nested
    @DisplayName("Creating drill details from a request")
    class ToDrill {

        @Test
        @DisplayName("Every drill field is copied and the previous ticket stays empty")
        void fullRequest_copiesEveryField() {
            // Arrange
            TicketDrillRequest request = fullDrillRequest();

            // Act
            TicketDrill drill = ticketMapper.toDrill(request);

            // Assert
            assertThat(drill.getType()).isEqualTo(TicketDrillType.CHAOS_EXPERIMENT);
            assertThat(drill.getRunbookId()).isEqualTo(request.runbookId());
            assertThat(drill.getPlaybookId()).isEqualTo(request.playbookId());
            assertThat(drill.getIntervalMonths()).isEqualTo(6);
            assertThat(drill.getHypothesis()).isEqualTo("Hypothesis");
            assertThat(drill.getScope()).isEqualTo("Scope");
            assertThat(drill.getAllowedFaults()).isEqualTo("Faults");
            assertThat(drill.getAbortConditions()).isEqualTo("Abort");
            assertThat(drill.getRollback()).isEqualTo("Rollback");
            assertThat(drill.getScenario()).isEqualTo("Scenario");
            assertThat(drill.getSuccessCriteria()).isEqualTo("Success criteria");
            assertThat(drill.getOutcome()).isEqualTo(TicketDrillOutcome.PASSED);
            assertThat(drill.getPreviousTicketId()).isNull();
        }
    }

    @Nested
    @DisplayName("Replacing drill details")
    class UpdateDrill {

        @Test
        @DisplayName("Every drill field is replaced and the previous ticket stays")
        void fullRequest_replacesEveryFieldButThePreviousTicket() {
            // Arrange
            UUID previousTicketId = UUID.randomUUID();
            TicketDrill drill = TicketDrill.builder().type(TicketDrillType.PROCEDURE_TEST)
                    .runbookId(UUID.randomUUID()).previousTicketId(previousTicketId).build();
            TicketDrillRequest request = fullDrillRequest();

            // Act
            ticketMapper.updateDrill(drill, request);

            // Assert
            assertThat(drill.getType()).isEqualTo(TicketDrillType.CHAOS_EXPERIMENT);
            assertThat(drill.getRunbookId()).isEqualTo(request.runbookId());
            assertThat(drill.getPlaybookId()).isEqualTo(request.playbookId());
            assertThat(drill.getIntervalMonths()).isEqualTo(6);
            assertThat(drill.getHypothesis()).isEqualTo("Hypothesis");
            assertThat(drill.getScope()).isEqualTo("Scope");
            assertThat(drill.getAllowedFaults()).isEqualTo("Faults");
            assertThat(drill.getAbortConditions()).isEqualTo("Abort");
            assertThat(drill.getRollback()).isEqualTo("Rollback");
            assertThat(drill.getScenario()).isEqualTo("Scenario");
            assertThat(drill.getSuccessCriteria()).isEqualTo("Success criteria");
            assertThat(drill.getOutcome()).isEqualTo(TicketDrillOutcome.PASSED);
            assertThat(drill.getPreviousTicketId()).isEqualTo(previousTicketId);
        }
    }

    @Nested
    @DisplayName("Building a ticket's detail")
    class ToDetailResponse {

        @Test
        @DisplayName("Every field of the detail is filled from the ticket and what it names")
        void fullTicket_fillsEveryField() {
            // Arrange: a ticket with every field set, a live playbook, agent runs and readable links.
            Ticket ticket = fullTicket();
            UUID playbookId = UUID.randomUUID();
            ticket.setIncident(TicketIncident.builder().rca("Cause").lessonsLearned("Lessons").playbookId(playbookId)
                    .build());
            Playbook playbook = Playbook.builder().key("KPBK-01").title("Ransomware").build();
            ComplianceRequirementControlResponse control = mock(ComplianceRequirementControlResponse.class);
            VulnerabilitySummaryResponse vulnerability = mock(VulnerabilitySummaryResponse.class);
            TicketComplianceLinksInternal links = new TicketComplianceLinksInternal(
                    Map.of(ticket.getControlId(), control), Map.of(ticket.getVulnerabilityId(), vulnerability),
                    Map.of());
            when(ticketComplianceLinkReader.readLinks(organizationId, readerId, List.of(ticket))).thenReturn(links);
            when(playbookQueryService.getEntitiesByIds(organizationId, List.of(playbookId)))
                    .thenReturn(Map.of(playbookId, playbook));
            when(agentTicketRunReader.hasRuns(ticket.getId())).thenReturn(true);
            when(blobUrlRewriterMapper.rewriteHtmlBlobUrls("<p>Description</p>")).thenReturn("<p>Signed</p>");
            Parts parts = stubParts(ticket);

            // Act
            TicketDetailResponse response = ticketMapper.toDetailResponse(ticket, readerId);

            // Assert
            assertThat(response.id()).isEqualTo(ticket.getId());
            assertThat(response.createdAt()).isEqualTo(ticket.getCreatedAt());
            assertThat(response.updatedAt()).isEqualTo(ticket.getUpdatedAt());
            assertThat(response.title()).isEqualTo("Title");
            assertThat(response.description()).isEqualTo("<p>Signed</p>");
            assertThat(response.key()).isEqualTo("B-7");
            assertThat(response.displayOrder()).isEqualTo(4);
            assertThat(response.type()).isEqualTo(TicketType.INCIDENT);
            assertThat(response.status()).isEqualTo(TicketStatus.IN_PROGRESS);
            assertThat(response.priority()).isEqualTo(TicketPriority.HIGH);
            assertThat(response.missionRank()).isEqualTo(MissionRank.M);
            assertThat(response.percentage()).isEqualTo(40);
            assertThat(response.weight()).isEqualTo(3);
            assertThat(response.dueDate()).isEqualTo(ticket.getDueDate());
            assertThat(response.rca()).isEqualTo("Cause");
            assertThat(response.lessonsLearned()).isEqualTo("Lessons");
            assertThat(response.playbookId()).isEqualTo(playbookId);
            assertThat(response.playbookKey()).isEqualTo("KPBK-01");
            assertThat(response.playbookTitle()).isEqualTo("Ransomware");
            assertThat(response.createdBy()).isSameAs(parts.createdBy());
            assertThat(response.createdBySystemActor()).isSameAs(parts.createdBySystemActor());
            assertThat(response.assignees()).containsExactly(parts.assignee());
            assertThat(response.reviewers()).containsExactly(parts.reviewer());
            assertThat(response.project()).isSameAs(parts.project());
            assertThat(response.milestone().id()).isEqualTo(ticket.getMilestone().getId());
            assertThat(response.milestone().name()).isEqualTo("Milestone");
            assertThat(response.milestone().status()).isEqualTo(MilestoneStatus.OPEN);
            assertThat(response.milestone().targetDate()).isEqualTo(LocalDate.of(2027, 1, 31));
            assertThat(response.milestone().boardId()).isEqualTo(ticket.getBoard().getId());
            assertThat(response.control()).isSameAs(control);
            assertThat(response.vulnerability()).isSameAs(vulnerability);
            assertThat(response.board().id()).isEqualTo(ticket.getBoard().getId());
            assertThat(response.board().name()).isEqualTo("Board");
            assertThat(response.board().prefix()).isEqualTo("B");
            assertThat(response.board().slug()).isEqualTo("board");
            assertThat(response.board().icon()).isEqualTo("icon");
            assertThat(response.board().color()).isEqualTo("#112233");
            assertThat(response.parentTicketId()).isEqualTo(ticket.getParentTicket().getId());
            assertThat(response.subTickets()).hasSize(1);
            assertThat(response.subTickets().get(0).id()).isEqualTo(ticket.getSubTickets().get(0).getId());
            assertThat(response.labels()).containsExactly(parts.label());
            assertThat(response.sprint().id()).isEqualTo(ticket.getSprint().getId());
            assertThat(response.sprint().name()).isEqualTo("Sprint 1");
            assertThat(response.sprint().status()).isEqualTo(SprintStatus.ACTIVE);
            assertThat(response.backlog().id()).isEqualTo(ticket.getBacklog().getId());
            assertThat(response.drill()).isNull();
            assertThat(response.hasAgentRuns()).isTrue();
            assertThat(response.version()).isEqualTo(9L);
        }

        @Test
        @DisplayName("A guest's detail shows no control or vulnerability, while the ticket keeps its links")
        void guestReader_showsNoComplianceLinks() {
            // Arrange: the link reader returns no summaries for a guest.
            Ticket ticket = minimalTicket();
            ticket.setControlId(UUID.randomUUID());
            ticket.setVulnerabilityId(UUID.randomUUID());
            when(ticketComplianceLinkReader.readLinks(organizationId, readerId, List.of(ticket))).thenReturn(NO_LINKS);

            // Act
            TicketDetailResponse response = ticketMapper.toDetailResponse(ticket, readerId);

            // Assert
            assertThat(response.control()).isNull();
            assertThat(response.vulnerability()).isNull();
            assertThat(ticket.getControlId()).isNotNull();
        }

        @Test
        @DisplayName("A ticket without incident details has no review and no playbook, and reads none")
        void ticketWithoutIncident_hasNoPlaybook() {
            // Arrange
            Ticket ticket = minimalTicket();
            when(ticketComplianceLinkReader.readLinks(organizationId, readerId, List.of(ticket))).thenReturn(NO_LINKS);

            // Act
            TicketDetailResponse response = ticketMapper.toDetailResponse(ticket, readerId);

            // Assert
            assertThat(response.rca()).isNull();
            assertThat(response.lessonsLearned()).isNull();
            assertThat(response.playbookId()).isNull();
            assertThat(response.playbookKey()).isNull();
            assertThat(response.playbookTitle()).isNull();
            assertThat(response.drill()).isNull();
            assertThat(response.hasAgentRuns()).isFalse();
            verifyNoInteractions(playbookQueryService, runbookQueryService, ticketSeriesReader);
        }

        @Test
        @DisplayName("An incident whose playbook was deleted still opens, its playbook named by ID alone")
        void incidentWithDeletedPlaybook_namesThePlaybookByIdAlone() {
            // Arrange
            Ticket ticket = minimalTicket();
            UUID playbookId = UUID.randomUUID();
            ticket.setIncident(TicketIncident.builder().playbookId(playbookId).build());
            when(ticketComplianceLinkReader.readLinks(organizationId, readerId, List.of(ticket))).thenReturn(NO_LINKS);
            when(playbookQueryService.getEntitiesByIds(organizationId, List.of(playbookId))).thenReturn(Map.of());

            // Act
            TicketDetailResponse response = ticketMapper.toDetailResponse(ticket, readerId);

            // Assert
            assertThat(response.playbookId()).isEqualTo(playbookId);
            assertThat(response.playbookKey()).isNull();
            assertThat(response.playbookTitle()).isNull();
            verify(playbookQueryService, never()).getEntityById(any(), any());
        }

        @Test
        @DisplayName("A procedure test's detail names its runbook and its previous and next drill tickets")
        void procedureTest_namesRunbookAndNeighbours() {
            // Arrange: a procedure test with a live runbook and both neighbours.
            Ticket ticket = minimalTicket();
            UUID runbookId = UUID.randomUUID();
            UUID previousId = UUID.randomUUID();
            ticket.setDrill(TicketDrill.builder().type(TicketDrillType.PROCEDURE_TEST).runbookId(runbookId)
                    .intervalMonths(6).previousTicketId(previousId).build());
            Runbook runbook = Runbook.builder().key("KRBK-01").title("Restore").build();
            Ticket previous = Ticket.builder().key("B-3").build();
            Ticket next = Ticket.builder().key("B-12").build();
            next.setId(UUID.randomUUID());
            when(ticketComplianceLinkReader.readLinks(organizationId, readerId, List.of(ticket))).thenReturn(NO_LINKS);
            when(runbookQueryService.getEntitiesByIds(organizationId, List.of(runbookId)))
                    .thenReturn(Map.of(runbookId, runbook));
            when(ticketSeriesReader.findPreviousTicket(previousId)).thenReturn(previous);
            when(ticketSeriesReader.findNextDrillTicket(ticket.getId())).thenReturn(next);

            // Act
            TicketDrillResponse drill = ticketMapper.toDetailResponse(ticket, readerId).drill();

            // Assert
            assertThat(drill.type()).isEqualTo(TicketDrillType.PROCEDURE_TEST);
            assertThat(drill.runbookId()).isEqualTo(runbookId);
            assertThat(drill.runbookKey()).isEqualTo("KRBK-01");
            assertThat(drill.runbookTitle()).isEqualTo("Restore");
            assertThat(drill.playbookId()).isNull();
            assertThat(drill.playbookKey()).isNull();
            assertThat(drill.playbookTitle()).isNull();
            assertThat(drill.intervalMonths()).isEqualTo(6);
            assertThat(drill.previousTicketId()).isEqualTo(previousId);
            assertThat(drill.previousTicketKey()).isEqualTo("B-3");
            assertThat(drill.nextTicketId()).isEqualTo(next.getId());
            assertThat(drill.nextTicketKey()).isEqualTo("B-12");
            verifyNoInteractions(playbookQueryService);
        }

        @Test
        @DisplayName("A drill whose runbook and previous ticket were deleted still opens, both named by ID alone")
        void drillWithDeletedRunbookAndPreviousTicket_namesThemByIdAlone() {
            // Arrange
            Ticket ticket = minimalTicket();
            UUID runbookId = UUID.randomUUID();
            UUID previousId = UUID.randomUUID();
            ticket.setDrill(TicketDrill.builder().type(TicketDrillType.PROCEDURE_TEST).runbookId(runbookId)
                    .previousTicketId(previousId).build());
            when(ticketComplianceLinkReader.readLinks(organizationId, readerId, List.of(ticket))).thenReturn(NO_LINKS);
            when(runbookQueryService.getEntitiesByIds(organizationId, List.of(runbookId))).thenReturn(Map.of());

            // Act
            TicketDrillResponse drill = ticketMapper.toDetailResponse(ticket, readerId).drill();

            // Assert
            assertThat(drill.runbookId()).isEqualTo(runbookId);
            assertThat(drill.runbookKey()).isNull();
            assertThat(drill.runbookTitle()).isNull();
            assertThat(drill.previousTicketId()).isEqualTo(previousId);
            assertThat(drill.previousTicketKey()).isNull();
            assertThat(drill.nextTicketId()).isNull();
            assertThat(drill.nextTicketKey()).isNull();
        }

        @Test
        @DisplayName("A chaos experiment's detail carries its five experiment fields and reads no runbook")
        void chaosExperiment_readsNoRunbook() {
            // Arrange
            Ticket ticket = minimalTicket();
            ticket.setDrill(TicketDrill.builder().type(TicketDrillType.CHAOS_EXPERIMENT).hypothesis("Holds")
                    .scope("Staging").allowedFaults("Kill a pod").abortConditions("Errors").rollback("Restart")
                    .scenario("Server deleted").successCriteria("All rows are back")
                    .outcome(TicketDrillOutcome.FAILED)
                    .build());
            when(ticketComplianceLinkReader.readLinks(organizationId, readerId, List.of(ticket))).thenReturn(NO_LINKS);

            // Act
            TicketDrillResponse drill = ticketMapper.toDetailResponse(ticket, readerId).drill();

            // Assert
            assertThat(drill.hypothesis()).isEqualTo("Holds");
            assertThat(drill.scope()).isEqualTo("Staging");
            assertThat(drill.allowedFaults()).isEqualTo("Kill a pod");
            assertThat(drill.abortConditions()).isEqualTo("Errors");
            assertThat(drill.rollback()).isEqualTo("Restart");
            assertThat(drill.scenario()).isEqualTo("Server deleted");
            assertThat(drill.successCriteria()).isEqualTo("All rows are back");
            assertThat(drill.outcome()).isEqualTo(TicketDrillOutcome.FAILED);
            assertThat(drill.runbookKey()).isNull();
            verifyNoInteractions(runbookQueryService, playbookQueryService);
        }

        @Test
        @DisplayName("A response exercise's detail names the playbook it rehearses")
        void responseExercise_namesItsPlaybook() {
            // Arrange
            Ticket ticket = minimalTicket();
            UUID playbookId = UUID.randomUUID();
            ticket.setDrill(TicketDrill.builder().type(TicketDrillType.RESPONSE_EXERCISE).playbookId(playbookId)
                    .build());
            Playbook playbook = Playbook.builder().key("KPBK-02").title("Phishing").build();
            when(ticketComplianceLinkReader.readLinks(organizationId, readerId, List.of(ticket))).thenReturn(NO_LINKS);
            when(playbookQueryService.getEntitiesByIds(organizationId, List.of(playbookId)))
                    .thenReturn(Map.of(playbookId, playbook));

            // Act
            TicketDrillResponse drill = ticketMapper.toDetailResponse(ticket, readerId).drill();

            // Assert
            assertThat(drill.playbookId()).isEqualTo(playbookId);
            assertThat(drill.playbookKey()).isEqualTo("KPBK-02");
            assertThat(drill.playbookTitle()).isEqualTo("Phishing");
            verifyNoInteractions(runbookQueryService);
        }
    }

    @Nested
    @DisplayName("Building the rows of a board list")
    class ToListResponses {

        @Test
        @DisplayName("Every field of a row is filled, with the links read once for the whole list")
        void fullTicket_fillsEveryFieldWithLinksReadOnce() {
            // Arrange: a ticket with every field set, listed apart from its parent, with readable links.
            Ticket ticket = fullTicket();
            ComplianceRequirementControlResponse control = mock(ComplianceRequirementControlResponse.class);
            VulnerabilitySummaryResponse vulnerability = mock(VulnerabilitySummaryResponse.class);
            TicketComplianceLinksInternal links = new TicketComplianceLinksInternal(
                    Map.of(ticket.getControlId(), control), Map.of(ticket.getVulnerabilityId(), vulnerability),
                    Map.of());
            when(ticketComplianceLinkReader.readLinks(organizationId, readerId, List.of(ticket))).thenReturn(links);
            Parts parts = stubParts(ticket);

            // Act
            List<TicketListResponse> rows = ticketMapper.toListResponses(organizationId, readerId, List.of(ticket));

            // Assert
            assertThat(rows).hasSize(1);
            TicketListResponse row = rows.get(0);
            assertThat(row.id()).isEqualTo(ticket.getId());
            assertThat(row.createdAt()).isEqualTo(ticket.getCreatedAt());
            assertThat(row.title()).isEqualTo("Title");
            assertThat(row.key()).isEqualTo("B-7");
            assertThat(row.displayOrder()).isEqualTo(4);
            assertThat(row.type()).isEqualTo(TicketType.INCIDENT);
            assertThat(row.status()).isEqualTo(TicketStatus.IN_PROGRESS);
            assertThat(row.priority()).isEqualTo(TicketPriority.HIGH);
            assertThat(row.missionRank()).isEqualTo(MissionRank.M);
            assertThat(row.percentage()).isEqualTo(40);
            assertThat(row.weight()).isEqualTo(3);
            assertThat(row.dueDate()).isEqualTo(ticket.getDueDate());
            assertThat(row.createdBy()).isSameAs(parts.createdBy());
            assertThat(row.createdBySystemActor()).isSameAs(parts.createdBySystemActor());
            assertThat(row.assignees()).containsExactly(parts.assignee());
            assertThat(row.reviewers()).containsExactly(parts.reviewer());
            assertThat(row.project()).isSameAs(parts.project());
            assertMilestone(row.milestone(), ticket.getMilestone());
            assertThat(row.control()).isSameAs(control);
            assertThat(row.vulnerability()).isSameAs(vulnerability);
            assertBoard(row.board(), ticket.getBoard());
            assertThat(row.parentTicketId()).isEqualTo(ticket.getParentTicket().getId());
            assertThat(row.subTickets()).hasSize(1);
            assertSubTicketRow(row.subTickets().get(0), ticket);
            assertThat(row.labels()).containsExactly(parts.label());
            assertSprint(row.sprint(), ticket.getSprint());
            assertThat(row.parentTicket().id()).isEqualTo(ticket.getParentTicket().getId());
            assertThat(row.parentTicket().key()).isEqualTo("B-1");
            assertThat(row.parentTicket().title()).isEqualTo("Parent");
            assertThat(row.parentTicket().status()).isEqualTo(TicketStatus.TODO);
            assertThat(row.parentTicket().type()).isEqualTo(TicketType.FEATURE);
            assertThat(row.parentTicket().subTickets()).hasSize(1);
            assertThat(row.parentTicket().subTickets().get(0).id()).isEqualTo(ticket.getId());
            assertThat(row.parentTicket().subTickets().get(0).status()).isEqualTo(TicketStatus.IN_PROGRESS);
            assertThat(row.parentTicket().subTickets().get(0).sprint().id()).isEqualTo(ticket.getSprint().getId());
            verify(ticketComplianceLinkReader).readLinks(organizationId, readerId, List.of(ticket));
        }

        @Test
        @DisplayName("A sub-ticket's control comes from the summaries read once for the list")
        void subTicketControl_comesFromTheSameRead() {
            // Arrange: a parent and a sub-ticket that implements a control.
            Ticket parent = minimalTicket();
            Ticket subTicket = minimalTicket();
            subTicket.setControlId(UUID.randomUUID());
            parent.getSubTickets().add(subTicket);
            ComplianceRequirementControlResponse control = mock(ComplianceRequirementControlResponse.class);
            TicketComplianceLinksInternal links = new TicketComplianceLinksInternal(
                    Map.of(subTicket.getControlId(), control), Map.of(), Map.of());
            when(ticketComplianceLinkReader.readLinks(organizationId, readerId, List.of(parent))).thenReturn(links);

            // Act
            List<TicketListResponse> rows = ticketMapper.toListResponses(organizationId, readerId, List.of(parent));

            // Assert
            assertThat(rows.get(0).control()).isNull();
            assertThat(rows.get(0).subTickets().get(0).control()).isSameAs(control);
        }
    }

    @Nested
    @DisplayName("Building list rows without compliance links")
    class ToListResponsesWithoutLinks {

        @Test
        @DisplayName("A row shows no control or vulnerability and no links are read")
        void linkedTicket_showsNoLinksAndReadsNone() {
            // Arrange
            Ticket ticket = minimalTicket();
            ticket.setControlId(UUID.randomUUID());
            ticket.setVulnerabilityId(UUID.randomUUID());

            // Act
            List<TicketListResponse> rows = ticketMapper.toListResponsesWithoutLinks(List.of(ticket));

            // Assert
            assertThat(rows).hasSize(1);
            assertThat(rows.get(0).id()).isEqualTo(ticket.getId());
            assertThat(rows.get(0).control()).isNull();
            assertThat(rows.get(0).vulnerability()).isNull();
            verifyNoInteractions(ticketComplianceLinkReader);
        }
    }

    @Nested
    @DisplayName("Building the rows of the cross-board list")
    class ToAllTicketListResponses {

        @Test
        @DisplayName("Every field of a row is filled, with the drill type and the sub-tickets without links")
        void fullTicket_fillsEveryField() {
            // Arrange
            Ticket ticket = fullTicket();
            ticket.setDrill(TicketDrill.builder().type(TicketDrillType.RESPONSE_EXERCISE).build());
            Parts parts = stubParts(ticket);

            // Act
            List<AllTicketListResponse> rows = ticketMapper.toAllTicketListResponses(List.of(ticket));

            // Assert
            assertThat(rows).hasSize(1);
            AllTicketListResponse row = rows.get(0);
            assertThat(row.id()).isEqualTo(ticket.getId());
            assertThat(row.createdAt()).isEqualTo(ticket.getCreatedAt());
            assertThat(row.title()).isEqualTo("Title");
            assertThat(row.key()).isEqualTo("B-7");
            assertThat(row.displayOrder()).isEqualTo(4);
            assertThat(row.type()).isEqualTo(TicketType.INCIDENT);
            assertThat(row.status()).isEqualTo(TicketStatus.IN_PROGRESS);
            assertThat(row.priority()).isEqualTo(TicketPriority.HIGH);
            assertThat(row.missionRank()).isEqualTo(MissionRank.M);
            assertThat(row.percentage()).isEqualTo(40);
            assertThat(row.weight()).isEqualTo(3);
            assertThat(row.dueDate()).isEqualTo(ticket.getDueDate());
            assertThat(row.createdBy()).isSameAs(parts.createdBy());
            assertThat(row.createdBySystemActor()).isSameAs(parts.createdBySystemActor());
            assertThat(row.assignees()).containsExactly(parts.assignee());
            assertThat(row.reviewers()).containsExactly(parts.reviewer());
            assertThat(row.project()).isSameAs(parts.project());
            assertMilestone(row.milestone(), ticket.getMilestone());
            assertBoard(row.board(), ticket.getBoard());
            assertThat(row.parentTicketId()).isEqualTo(ticket.getParentTicket().getId());
            assertThat(row.subTickets()).hasSize(1);
            assertSubTicketRow(row.subTickets().get(0), ticket);
            assertThat(row.subTickets().get(0).control()).isNull();
            assertThat(row.labels()).containsExactly(parts.label());
            assertSprint(row.sprint(), ticket.getSprint());
            assertThat(row.backlog().id()).isEqualTo(ticket.getBacklog().getId());
            assertThat(row.drillType()).isEqualTo(TicketDrillType.RESPONSE_EXERCISE);
            verifyNoInteractions(ticketComplianceLinkReader);
        }

        @Test
        @DisplayName("A ticket that is not a drill has no drill type")
        void otherTicket_hasNoDrillType() {
            // Arrange
            Ticket ticket = minimalTicket();

            // Act
            List<AllTicketListResponse> rows = ticketMapper.toAllTicketListResponses(List.of(ticket));

            // Assert
            assertThat(rows.get(0).drillType()).isNull();
            assertThat(rows.get(0).milestone()).isNull();
            assertThat(rows.get(0).sprint()).isNull();
            assertThat(rows.get(0).backlog()).isNull();
            assertThat(rows.get(0).parentTicketId()).isNull();
        }
    }

    @Nested
    @DisplayName("Building the home page summary")
    class ToHomeSummaryResponse {

        @Test
        @DisplayName("Both open work counts are carried into the summary")
        void counts_areCarriedIntoTheSummary() {
            // Act
            HomeSummaryResponse response = ticketMapper.toHomeSummaryResponse(3L, 11L);

            // Assert
            assertThat(response.openIncidents()).isEqualTo(3L);
            assertThat(response.openSprintTickets()).isEqualTo(11L);
        }
    }

    @Nested
    @DisplayName("Building a focus board entry")
    class ToHomeBoardResponse {

        @Test
        @DisplayName("The board is built by the board's own mapper")
        void board_isBuiltByTheBoardMapper() {
            // Arrange
            Board board = Board.builder().name("Board").build();
            BoardListResponse expected = mock(BoardListResponse.class);
            when(boardMapper.toListResponse(board)).thenReturn(expected);

            // Act
            BoardListResponse response = ticketMapper.toHomeBoardResponse(board);

            // Assert
            assertThat(response).isSameAs(expected);
        }
    }

    @Nested
    @DisplayName("Building the milestone a ticket shows")
    class ToMilestoneResponse {

        @Test
        @DisplayName("Every field of a board's milestone is filled")
        void boardMilestone_fillsEveryField() {
            // Arrange
            Milestone milestone = fullTicket().getMilestone();

            // Act
            TicketMilestoneResponse response = ticketMapper.toMilestoneResponse(milestone);

            // Assert
            assertMilestone(response, milestone);
        }

        @Test
        @DisplayName("A milestone of no board names no board")
        void milestoneWithoutBoard_hasNoBoardId() {
            // Arrange
            Milestone milestone = Milestone.builder().name("Milestone").status(MilestoneStatus.OPEN)
                    .targetDate(LocalDate.of(2027, 1, 31)).build();
            milestone.setId(UUID.randomUUID());

            // Act
            TicketMilestoneResponse response = ticketMapper.toMilestoneResponse(milestone);

            // Assert
            assertThat(response.id()).isEqualTo(milestone.getId());
            assertThat(response.name()).isEqualTo("Milestone");
            assertThat(response.status()).isEqualTo(MilestoneStatus.OPEN);
            assertThat(response.targetDate()).isEqualTo(LocalDate.of(2027, 1, 31));
            assertThat(response.boardId()).isNull();
        }

        @Test
        @DisplayName("A ticket that counts towards no milestone shows none")
        void noMilestone_showsNone() {
            // Act and Assert
            assertThat(ticketMapper.toMilestoneResponse(null)).isNull();
        }
    }

    @Nested
    @DisplayName("Building the board a ticket shows")
    class ToBoardResponse {

        @Test
        @DisplayName("Every field of the board is filled, and a ticket without a board shows none")
        void board_fillsEveryField() {
            // Arrange
            Board board = board();

            // Act
            TicketBoardResponse response = ticketMapper.toBoardResponse(board);

            // Assert
            assertBoard(response, board);
            assertThat(ticketMapper.toBoardResponse(null)).isNull();
        }
    }

    @Nested
    @DisplayName("Building the sprint a ticket shows")
    class ToSprintResponse {

        @Test
        @DisplayName("Every field of the sprint is filled, and a ticket in the backlog shows none")
        void sprint_fillsEveryField() {
            // Arrange
            Sprint sprint = fullTicket().getSprint();

            // Act
            TicketSprintResponse response = ticketMapper.toSprintResponse(sprint);

            // Assert
            assertSprint(response, sprint);
            assertThat(ticketMapper.toSprintResponse(null)).isNull();
        }
    }

    @Nested
    @DisplayName("Building the backlog a ticket shows")
    class ToBacklogResponse {

        @Test
        @DisplayName("The backlog is named by its id, and a ticket in a sprint shows none")
        void backlog_isNamedByItsId() {
            // Arrange
            Backlog backlog = fullTicket().getBacklog();

            // Act
            TicketBacklogResponse response = ticketMapper.toBacklogResponse(backlog);

            // Assert
            assertThat(response.id()).isEqualTo(backlog.getId());
            assertThat(ticketMapper.toBacklogResponse(null)).isNull();
        }
    }

    @Nested
    @DisplayName("Building the parent a sub-ticket shows")
    class ToParentResponse {

        @Test
        @DisplayName("Every field of the parent is filled, with the status and sprint of each sub-ticket")
        void parent_fillsEveryFieldWithPlacements() {
            // Arrange
            Ticket ticket = fullTicket();
            Ticket parent = ticket.getParentTicket();

            // Act
            TicketParentResponse response = ticketMapper.toParentResponse(parent);

            // Assert
            assertThat(response.id()).isEqualTo(parent.getId());
            assertThat(response.key()).isEqualTo("B-1");
            assertThat(response.title()).isEqualTo("Parent");
            assertThat(response.status()).isEqualTo(TicketStatus.TODO);
            assertThat(response.type()).isEqualTo(TicketType.FEATURE);
            assertThat(response.subTickets()).hasSize(1);
            assertThat(response.subTickets().get(0).id()).isEqualTo(ticket.getId());
            assertThat(response.subTickets().get(0).status()).isEqualTo(TicketStatus.IN_PROGRESS);
            assertSprint(response.subTickets().get(0).sprint(), ticket.getSprint());
            assertThat(ticketMapper.toParentResponse(null)).isNull();
        }
    }

    @Nested
    @DisplayName("Finding the control a ticket implements")
    class ToLinkedControl {

        @Test
        @DisplayName("The control comes from the summaries read; no link or a control not read gives null")
        void control_comesFromTheSummariesRead() {
            // Arrange
            UUID controlId = UUID.randomUUID();
            ComplianceRequirementControlResponse control = mock(ComplianceRequirementControlResponse.class);
            TicketComplianceLinksInternal links = new TicketComplianceLinksInternal(Map.of(controlId, control),
                    Map.of(), Map.of());

            // Act
            ComplianceRequirementControlResponse response = ticketMapper.toLinkedControl(controlId, links);

            // Assert
            assertThat(response).isSameAs(control);
            assertThat(ticketMapper.toLinkedControl(null, links)).isNull();
            assertThat(ticketMapper.toLinkedControl(UUID.randomUUID(), links)).isNull();
        }
    }

    @Nested
    @DisplayName("Finding the vulnerability a ticket fixes")
    class ToLinkedVulnerability {

        @Test
        @DisplayName("The vulnerability comes from the summaries read; no link or one not read gives null")
        void vulnerability_comesFromTheSummariesRead() {
            // Arrange
            UUID vulnerabilityId = UUID.randomUUID();
            VulnerabilitySummaryResponse vulnerability = mock(VulnerabilitySummaryResponse.class);
            TicketComplianceLinksInternal links = new TicketComplianceLinksInternal(Map.of(),
                    Map.of(vulnerabilityId, vulnerability), Map.of());

            // Act
            VulnerabilitySummaryResponse response = ticketMapper.toLinkedVulnerability(vulnerabilityId, links);

            // Assert
            assertThat(response).isSameAs(vulnerability);
            assertThat(ticketMapper.toLinkedVulnerability(null, links)).isNull();
            assertThat(ticketMapper.toLinkedVulnerability(UUID.randomUUID(), links)).isNull();
        }
    }

    /**
     * The parts the shared embedded, label and project mappers build, so a test asserts they reach the response.
     * The stubs are lenient because the nested sub-ticket and parent rows ask the same mappers for their own,
     * empty parts.
     */
    private record Parts(TicketCreatedByResponse createdBy, TicketCreatedBySystemActorResponse createdBySystemActor,
                         TicketAssigneeResponse assignee, TicketReviewerResponse reviewer, LabelResponse label,
                         ProjectListResponse project) {
    }

    private Parts stubParts(Ticket ticket) {
        Parts parts = new Parts(mock(TicketCreatedByResponse.class), mock(TicketCreatedBySystemActorResponse.class),
                mock(TicketAssigneeResponse.class), mock(TicketReviewerResponse.class), mock(LabelResponse.class),
                mock(ProjectListResponse.class));
        lenient().when(ticketEmbeddedMapper.toCreatedByResponse(ticket.getCreatedBy())).thenReturn(parts.createdBy());
        lenient().when(ticketEmbeddedMapper.toCreatedBySystemActorResponse(ticket.getCreatedBySystemActor()))
                .thenReturn(parts.createdBySystemActor());
        lenient().when(ticketEmbeddedMapper.toAssigneeResponse(ticket.getAssignees().get(0))).thenReturn(parts.assignee());
        lenient().when(ticketEmbeddedMapper.toReviewerResponse(ticket.getReviewers().get(0))).thenReturn(parts.reviewer());
        lenient().when(labelMapper.ticketLabelToLabelResponse(ticket.getTicketLabels().get(0))).thenReturn(parts.label());
        lenient().when(projectMapper.toListResponse(ticket.getProject())).thenReturn(parts.project());
        return parts;
    }

    // The milestone, board and sprint are built by this mapper, so every field of each is checked.
    private static void assertMilestone(TicketMilestoneResponse response, Milestone milestone) {
        assertThat(response.id()).isEqualTo(milestone.getId());
        assertThat(response.name()).isEqualTo("Milestone");
        assertThat(response.status()).isEqualTo(MilestoneStatus.OPEN);
        assertThat(response.targetDate()).isEqualTo(LocalDate.of(2027, 1, 31));
        assertThat(response.boardId()).isEqualTo(milestone.getBoard().getId());
    }

    private static void assertBoard(TicketBoardResponse response, Board board) {
        assertThat(response.id()).isEqualTo(board.getId());
        assertThat(response.name()).isEqualTo("Board");
        assertThat(response.prefix()).isEqualTo("B");
        assertThat(response.slug()).isEqualTo("board");
        assertThat(response.icon()).isEqualTo("icon");
        assertThat(response.color()).isEqualTo("#112233");
    }

    private static void assertSprint(TicketSprintResponse response, Sprint sprint) {
        assertThat(response.id()).isEqualTo(sprint.getId());
        assertThat(response.name()).isEqualTo("Sprint 1");
        assertThat(response.status()).isEqualTo(SprintStatus.ACTIVE);
    }

    // The sub-ticket of the full ticket, nested as a row of its own kind under its parent.
    private static void assertSubTicketRow(TicketListResponse subTicketRow, Ticket parent) {
        Ticket subTicket = parent.getSubTickets().get(0);
        assertThat(subTicketRow.id()).isEqualTo(subTicket.getId());
        assertThat(subTicketRow.key()).isEqualTo("B-8");
        assertThat(subTicketRow.title()).isEqualTo("Sub");
        assertThat(subTicketRow.type()).isEqualTo(TicketType.BUG);
        assertThat(subTicketRow.parentTicketId()).isEqualTo(parent.getId());
        assertThat(subTicketRow.board().id()).isEqualTo(subTicket.getBoard().getId());
        assertThat(subTicketRow.subTickets()).isEmpty();
    }

    private Board board() {
        Board board = Board.builder().name("Board").prefix("B").slug("board").icon("icon").color("#112233").build();
        board.setId(UUID.randomUUID());
        board.setOrganizationId(organizationId);
        return board;
    }

    private Ticket minimalTicket() {
        Ticket ticket = Ticket.builder().title("Minimal").key("B-2").type(TicketType.BUG).board(board()).build();
        ticket.setId(UUID.randomUUID());
        return ticket;
    }

    private Ticket fullTicket() {
        Board board = board();
        Sprint sprint = Sprint.builder().name("Sprint 1").status(SprintStatus.ACTIVE).build();
        sprint.setId(UUID.randomUUID());
        Backlog backlog = Backlog.builder().build();
        backlog.setId(UUID.randomUUID());
        Milestone milestone = Milestone.builder().name("Milestone").status(MilestoneStatus.OPEN)
                .targetDate(LocalDate.of(2027, 1, 31)).board(board).build();
        milestone.setId(UUID.randomUUID());
        Project project = Project.builder().build();
        project.setId(UUID.randomUUID());
        Ticket parent = Ticket.builder().title("Parent").key("B-1").type(TicketType.FEATURE).status(TicketStatus.TODO)
                .board(board).build();
        parent.setId(UUID.randomUUID());
        Ticket ticket = Ticket.builder().title("Title").description("<p>Description</p>").key("B-7").displayOrder(4)
                .type(TicketType.INCIDENT).status(TicketStatus.IN_PROGRESS).priority(TicketPriority.HIGH)
                .missionRank(MissionRank.M).percentage(40).weight(3).dueDate(Instant.parse("2027-01-15T00:00:00Z"))
                .controlId(UUID.randomUUID()).vulnerabilityId(UUID.randomUUID()).version(9L).board(board)
                .sprint(sprint).backlog(backlog).milestone(milestone).project(project).parentTicket(parent)
                .createdBy(User.builder().email("ada@example.com").build()).createdBySystemActor(new SystemActor())
                .build();
        ticket.setId(UUID.randomUUID());
        ticket.setCreatedAt(Instant.parse("2026-12-01T09:00:00Z"));
        ticket.setUpdatedAt(Instant.parse("2026-12-02T09:00:00Z"));
        parent.getSubTickets().add(ticket);
        ticket.getAssignees().add(TicketAssignee.builder().ticket(ticket).build());
        ticket.getReviewers().add(TicketReviewer.builder().ticket(ticket).build());
        ticket.getTicketLabels().add(TicketLabel.builder().ticket(ticket).build());
        Ticket subTicket = Ticket.builder().title("Sub").key("B-8").type(TicketType.BUG).board(board)
                .parentTicket(ticket).build();
        subTicket.setId(UUID.randomUUID());
        ticket.getSubTickets().add(subTicket);
        return ticket;
    }

    private static TicketDrillRequest fullDrillRequest() {
        return new TicketDrillRequest(TicketDrillType.CHAOS_EXPERIMENT, UUID.randomUUID(), UUID.randomUUID(), 6,
                "Hypothesis", "Scope", "Faults", "Abort", "Rollback",
                "Scenario", "Success criteria", TicketDrillOutcome.PASSED);
    }
}
