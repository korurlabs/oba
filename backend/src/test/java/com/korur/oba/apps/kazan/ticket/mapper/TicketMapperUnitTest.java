package com.korur.oba.apps.kazan.ticket.mapper;

// 1. Framework-level
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

// 2. Third-party
import org.mockito.InjectMocks;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;

// 3. Java SDK
import java.time.Instant;
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.ticket.dto.request.TicketCreateRequest;
import com.korur.oba.apps.kazan.ticket.dto.request.TicketDrillRequest;
import com.korur.oba.apps.kazan.ticket.dto.request.TicketUpdateRequest;
import com.korur.oba.apps.kazan.ticket.dto.response.HomeSummaryResponse;
import com.korur.oba.apps.kazan.ticket.entity.Ticket;
import com.korur.oba.apps.kazan.ticket.entity.embedded.TicketDrill;
import com.korur.oba.apps.kazan.ticket.entity.embedded.TicketIncident;
import com.korur.oba.apps.kazan.ticket.enums.MissionRank;
import com.korur.oba.apps.kazan.ticket.enums.TicketDrillType;
import com.korur.oba.apps.kazan.ticket.enums.TicketPriority;
import com.korur.oba.apps.kazan.ticket.enums.TicketStatus;
import com.korur.oba.apps.kazan.ticket.enums.TicketType;
import com.korur.oba.apps.kazan.ticket.support.TicketUpdateRequestBuilder;

@ExtendWith(MockitoExtension.class)
class TicketMapperUnitTest {

    // The request and summary mappings need none of the mappers the generated methods use.
    @InjectMocks
    private TicketMapperImpl ticketMapper;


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
                    dueDate, null, null, null, null, null, null, null, null, List.of(), List.of(), List.of(), null);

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
            assertThat(drill.getPreviousTicketId()).isEqualTo(previousTicketId);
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

    private static TicketDrillRequest fullDrillRequest() {
        return new TicketDrillRequest(TicketDrillType.CHAOS_EXPERIMENT, UUID.randomUUID(), UUID.randomUUID(), 6,
                "Hypothesis", "Scope", "Faults", "Abort", "Rollback");
    }
}
