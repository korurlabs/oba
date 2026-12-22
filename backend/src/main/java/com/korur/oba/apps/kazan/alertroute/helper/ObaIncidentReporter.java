package com.korur.oba.apps.kazan.alertroute.helper;

// 1. Framework-level
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

// 2. Third-party
import lombok.RequiredArgsConstructor;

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
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;

/**
 * Reports an incident that oba finds itself, through the same route as an Alertmanager alert: a
 * P1 INCIDENT ticket on the board the organization's alert map gives the incident's system, else
 * on its default board, and a push to that board's members. The ticket names the OBA system
 * actor as its creator, and a new ticket is worked by the playbook of that route. An incident that already has an open ticket on that board writes
 * nothing, so a repeated report of one incident key opens one ticket.
 *
 * No credential is checked: oba itself is the reporter, so the caller is oba's own code and
 * names the organization. Without a mapped or default board the report is refused with
 * {@link ExceptionDomainKazanError#NOT_BOARD_FOUND}, so the caller can log the gap and try again
 * once a board is set.
 *
 * The incident key can name a person's device, such as a Mac's serial number, so it is written only at debug level;
 * the lines at info, warn and error name the organization, the system and the board instead.
 */
@Component
@RequiredArgsConstructor
public class ObaIncidentReporter {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(ObaIncidentReporter.class);

    private final SystemActorQueryService systemActorQueryService;
    private final AlertRouteQueryService alertRouteQueryService;
    private final TicketService ticketService;
    private final LoggingService loggingService;

    /**
     * Reports one incident; see the class for the rules.
     *
     * @param organizationId the organization whose board receives the ticket
     * @param system         the alert map's system key the incident belongs to
     * @param report         the incident key, ticket title and description, already shortened
     * @return CREATED when a ticket was opened, IGNORED when the incident already has an open one
     */
    @Transactional
    public IncidentOutcome report(UUID organizationId, String system, IncidentReport report) {
        // Ties the key to the organization and system the other lines of this report name, at debug only.
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, ObaIncidentServiceLogConstant.REPORTING_INCIDENT,
                report.key(), organizationId, system);
        SystemActor actor = resolveActor(organizationId, system);
        AlertRouteTarget route = resolveRoute(organizationId, system);
        IncidentOutcome outcome = ticketService.reportIncident(actor, organizationId, route.boardId(),
                route.playbookId(), report, true);
        loggingService.info(LOG_PREFIX, LogLayer.HELPER, ObaIncidentServiceLogConstant.INCIDENT_REPORTED,
                organizationId, system, route.boardId(), outcome);
        return outcome;
    }

    /**
     * Finds the OBA system actor that names oba as the ticket's creator. A seed migration creates
     * it, so its absence is a broken deployment, not a state to work around.
     */
    private SystemActor resolveActor(UUID organizationId, String system) {
        Optional<SystemActor> actor = systemActorQueryService.findByType(SystemActorType.OBA);
        if (actor.isEmpty()) {
            loggingService.error(LOG_PREFIX, LogLayer.HELPER, ObaIncidentServiceLogConstant.SYSTEM_ACTOR_MISSING,
                    organizationId, system, SystemActorType.OBA);
            throw new InternalServerErrorException(ExceptionInternalError.UNEXPECTED);
        }
        return actor.get();
    }

    /**
     * Chooses the route, its board and playbook: the one the alert map gives the system, else the
     * default route. Without either the incident has nowhere to go, and the report is refused so
     * the gap is visible.
     */
    private AlertRouteTarget resolveRoute(UUID organizationId, String system) {
        Map<String, AlertRouteTarget> routesBySystem = alertRouteQueryService.getRoutesBySystem(organizationId);
        if (routesBySystem.containsKey(system)) {
            return routesBySystem.get(system);
        }

        Optional<AlertRouteTarget> defaultRoute = alertRouteQueryService.getDefaultRoute(organizationId);
        if (defaultRoute.isPresent()) {
            loggingService.warn(LOG_PREFIX, LogLayer.HELPER, ObaIncidentServiceLogConstant.SYSTEM_NOT_ROUTED,
                    organizationId, system);
            return defaultRoute.get();
        }

        loggingService.warn(LOG_PREFIX, LogLayer.HELPER, ObaIncidentServiceLogConstant.BOARD_NOT_CONFIGURED,
                organizationId, system);
        throw new NotFoundException(ExceptionDomainKazanError.NOT_BOARD_FOUND);
    }
}
