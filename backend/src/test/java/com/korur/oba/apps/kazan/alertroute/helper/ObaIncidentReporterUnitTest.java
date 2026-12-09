package com.korur.oba.apps.kazan.alertroute.helper;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

// 3. Java SDK
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.alertroute.constant.service.ObaIncidentServiceLogConstant;
import com.korur.oba.apps.kazan.alertroute.dto.internal.AlertRouteTarget;
import com.korur.oba.apps.kazan.alertroute.service.AlertRouteQueryService;
import com.korur.oba.apps.kazan.exception.ExceptionDomainKazanError;
import com.korur.oba.apps.kazan.systemactor.entity.SystemActor;
import com.korur.oba.apps.kazan.systemactor.enums.SystemActorType;
import com.korur.oba.apps.kazan.systemactor.service.SystemActorQueryService;
import com.korur.oba.apps.kazan.ticket.dto.command.IncidentReport;
import com.korur.oba.apps.kazan.ticket.enums.IncidentOutcome;
import com.korur.oba.apps.kazan.ticket.service.TicketService;
import com.korur.oba.dojo.exception.enums.ExceptionInternalError;
import com.korur.oba.dojo.exception.internal.business.NotFoundException;
import com.korur.oba.dojo.exception.internal.infrastructure.InternalServerErrorException;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.service.LoggingService;

@ExtendWith(MockitoExtension.class)
class ObaIncidentReporterUnitTest {

    private static final String SYSTEM = "github";

    @Mock
    private SystemActorQueryService systemActorQueryService;

    @Mock
    private AlertRouteQueryService alertRouteQueryService;

    @Mock
    private TicketService ticketService;

    @Mock
    private LoggingService loggingService;

    private ObaIncidentReporter reporter;
    private UUID organizationId;
    private UUID githubBoard;
    private UUID defaultBoard;
    private UUID githubPlaybook;
    private SystemActor actor;
    private IncidentReport report;

    @BeforeEach
    void setUp() {
        reporter = new ObaIncidentReporter(systemActorQueryService, alertRouteQueryService, ticketService,
                loggingService);
        organizationId = UUID.randomUUID();
        githubBoard = UUID.randomUUID();
        defaultBoard = UUID.randomUUID();
        githubPlaybook = UUID.randomUUID();
        actor = SystemActor.builder().name("Oba").type(SystemActorType.OBA).build();
        report = new IncidentReport("incident-key", "Title", "Description");
    }

    @Test
    void report_systemWithAnAlertRoute_reportsOnItsBoardAsTheObaActor() {
        // Arrange
        when(systemActorQueryService.findByType(SystemActorType.OBA)).thenReturn(Optional.of(actor));
        when(alertRouteQueryService.getRoutesBySystem(organizationId)).thenReturn(Map.of(SYSTEM, new AlertRouteTarget(githubBoard, githubPlaybook)));
        when(ticketService.reportIncident(actor, organizationId, githubBoard, githubPlaybook, report, true))
                .thenReturn(IncidentOutcome.CREATED);

        // Act
        IncidentOutcome outcome = reporter.report(organizationId, SYSTEM, report);

        // Assert
        assertThat(outcome).isEqualTo(IncidentOutcome.CREATED);
        verify(ticketService).reportIncident(actor, organizationId, githubBoard, githubPlaybook, report, true);
    }

    @Test
    void report_systemWithoutAnAlertRoute_reportsOnTheDefaultBoardAndWarns() {
        // Arrange
        when(systemActorQueryService.findByType(SystemActorType.OBA)).thenReturn(Optional.of(actor));
        when(alertRouteQueryService.getRoutesBySystem(organizationId))
                .thenReturn(Map.of("kagi", new AlertRouteTarget(UUID.randomUUID(), null)));
        when(alertRouteQueryService.getDefaultRoute(organizationId)).thenReturn(Optional.of(new AlertRouteTarget(defaultBoard, null)));
        when(ticketService.reportIncident(actor, organizationId, defaultBoard, null, report, true))
                .thenReturn(IncidentOutcome.CREATED);

        // Act
        IncidentOutcome outcome = reporter.report(organizationId, SYSTEM, report);

        // Assert
        assertThat(outcome).isEqualTo(IncidentOutcome.CREATED);
        verify(loggingService).warn(any(), eq(LogLayer.HELPER), eq(ObaIncidentServiceLogConstant.SYSTEM_NOT_ROUTED),
                eq("incident-key"), eq(SYSTEM));
    }

    @Test
    void report_incidentAlreadyOpen_returnsIgnored() {
        // Arrange
        when(systemActorQueryService.findByType(SystemActorType.OBA)).thenReturn(Optional.of(actor));
        when(alertRouteQueryService.getRoutesBySystem(organizationId)).thenReturn(Map.of(SYSTEM, new AlertRouteTarget(githubBoard, githubPlaybook)));
        when(ticketService.reportIncident(actor, organizationId, githubBoard, githubPlaybook, report, true))
                .thenReturn(IncidentOutcome.IGNORED);

        // Act
        IncidentOutcome outcome = reporter.report(organizationId, SYSTEM, report);

        // Assert
        assertThat(outcome).isEqualTo(IncidentOutcome.IGNORED);
    }

    @Test
    void report_noAlertRouteAndNoDefaultBoard_throwsBoardNotFoundWithoutReporting() {
        // Arrange
        when(systemActorQueryService.findByType(SystemActorType.OBA)).thenReturn(Optional.of(actor));
        when(alertRouteQueryService.getRoutesBySystem(organizationId)).thenReturn(Map.of());
        when(alertRouteQueryService.getDefaultRoute(organizationId)).thenReturn(Optional.empty());

        // Act and assert
        assertThatThrownBy(() -> reporter.report(organizationId, SYSTEM, report))
                .isInstanceOf(NotFoundException.class)
                .extracting("errorCode").isEqualTo(ExceptionDomainKazanError.NOT_BOARD_FOUND.getCode());
        verifyNoInteractions(ticketService);
    }

    @Test
    void report_obaSystemActorMissing_throwsUnexpectedWithoutReporting() {
        // Arrange
        when(systemActorQueryService.findByType(SystemActorType.OBA)).thenReturn(Optional.empty());

        // Act and assert
        assertThatThrownBy(() -> reporter.report(organizationId, SYSTEM, report))
                .isInstanceOf(InternalServerErrorException.class)
                .extracting("errorCode").isEqualTo(ExceptionInternalError.UNEXPECTED.getCode());
        verify(loggingService).error(any(), eq(LogLayer.HELPER),
                eq(ObaIncidentServiceLogConstant.SYSTEM_ACTOR_MISSING), eq("incident-key"), eq(SystemActorType.OBA));
        verifyNoInteractions(ticketService, alertRouteQueryService);
    }
}
