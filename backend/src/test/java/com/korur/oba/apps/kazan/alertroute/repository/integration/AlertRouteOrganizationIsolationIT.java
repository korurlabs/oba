package com.korur.oba.apps.kazan.alertroute.repository.integration;

// 1. Framework-level
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

// 2. Third-party
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

// 3. Java SDK
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.alertroute.dto.projection.AlertRouteBoardProjection;
import com.korur.oba.apps.kazan.alertroute.dto.projection.AlertRouteListProjection;
import com.korur.oba.apps.kazan.alertroute.helper.AlertmanagerIncidentHandler;
import com.korur.oba.apps.kazan.alertroute.mapper.AlertmanagerIncidentMapper;
import com.korur.oba.apps.kazan.alertroute.mapper.AlertRouteMapper;
import com.korur.oba.apps.kazan.alertroute.dto.internal.AlertRouteTarget;
import com.korur.oba.apps.kazan.playbook.service.PlaybookQueryService;
import com.korur.oba.apps.kazan.alertroute.repository.AlertRouteRepository;
import com.korur.oba.apps.kazan.alertroute.service.impl.AlertRouteQueryServiceImpl;
import com.korur.oba.apps.kazan.alertroute.validator.AlertRouteValidator;
import com.korur.oba.apps.kazan.systemactor.entity.SystemActor;
import com.korur.oba.apps.kazan.systemactor.enums.SystemActorType;
import com.korur.oba.apps.kazan.systemactor.service.SystemActorQueryService;
import com.korur.oba.apps.kazan.ticket.dto.command.IncidentReport;
import com.korur.oba.apps.kazan.ticket.enums.IncidentOutcome;
import com.korur.oba.apps.kazan.ticket.service.TicketService;
import com.korur.oba.connect.alertmanager.dto.request.AlertmanagerAlertRequest;
import com.korur.oba.connect.alertmanager.dto.request.AlertmanagerWebhookRequest;
import com.korur.oba.dojo.exception.internal.business.NotFoundException;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.organization.entity.Organization;
import com.korur.oba.shrine.organization.enums.OrganizationStatus;
import com.korur.oba.shrine.organization.service.OrganizationQueryService;
import com.korur.oba.support.ObaIntegrationTest;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Runs the alert route queries with two organizations in one database, because
 * what they protect is the isolation of the maps: an organization sees, changes,
 * deletes and routes to only its own routes, even when both organizations use the
 * same system key and both have a default. A webhook bound to one organization
 * must file an alert only on that organization's board.
 *
 * Each test creates its own organizations, boards and routes and removes them in
 * the cleanup.
 */
class AlertRouteOrganizationIsolationIT extends ObaIntegrationTest {

    private static final String SYSTEM = "api";

    @Autowired
    private AlertRouteRepository alertRouteRepository;

    @Autowired
    private AlertRouteMapper alertRouteMapper;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private PlatformTransactionManager transactionManager;

    private final UUID orgA = UUID.randomUUID();
    private final UUID orgB = UUID.randomUUID();
    private UUID boardA;
    private UUID boardB;
    private UUID secondBoardA;

    @BeforeEach
    void insertOrganizationsAndBoards() {
        insertOrganization(orgA);
        insertOrganization(orgB);
        boardA = insertBoard(orgA);
        secondBoardA = insertBoard(orgA);
        boardB = insertBoard(orgB);
    }

    @AfterEach
    void cleanUp() {
        // Boards and routes go with the organization (ON DELETE CASCADE).
        jdbc.update("DELETE FROM shrine.organizations WHERE id IN (?, ?)", orgA, orgB);
    }

    private void insertOrganization(UUID id) {
        jdbc.update("INSERT INTO shrine.organizations (id, name, status) VALUES (?, ?, 'ACTIVE')",
                id, "itest org " + id);
    }

    private UUID insertBoard(UUID organizationId) {
        UUID id = UUID.randomUUID();
        String prefix = "I" + id.toString().replace("-", "").substring(0, 8).toUpperCase();
        jdbc.update("INSERT INTO kazan.boards (id, name, prefix, slug, organization_id) VALUES (?, ?, ?, ?, ?)",
                id, "itest " + prefix, prefix, "itest-" + id, organizationId);
        return id;
    }

    private UUID insertRoute(UUID organizationId, String systemKey, UUID boardId, boolean isDefault) {
        UUID id = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO kazan.alert_routes (id, system_key, board_id, is_default, organization_id)
                VALUES (?, ?, ?, ?, ?)
                """, id, systemKey, boardId, isDefault, organizationId);
        return id;
    }

    private UUID insertRoute(UUID organizationId, String systemKey, UUID boardId, boolean isDefault,
                             UUID playbookId) {
        UUID id = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO kazan.alert_routes (id, system_key, board_id, is_default, organization_id, playbook_id)
                VALUES (?, ?, ?, ?, ?, ?)
                """, id, systemKey, boardId, isDefault, organizationId, playbookId);
        return id;
    }

    // Playbooks go with the organization too (ON DELETE CASCADE), together with the routes that name them.
    private UUID insertPlaybook(UUID organizationId, String key) {
        UUID id = UUID.randomUUID();
        int number = Integer.parseInt(key.substring(key.indexOf('-') + 1));
        jdbc.update("INSERT INTO kazan.playbooks (id, organization_id, number, key, title) VALUES (?, ?, ?, ?, ?)",
                id, organizationId, number, key, "Playbook " + key);
        return id;
    }

    private <T> T inTransaction(java.util.function.Supplier<T> action) {
        return new TransactionTemplate(transactionManager).execute(status -> action.get());
    }

    @Test
    void findAllWithBoard_sameSystemKeyInBothOrganizations_listsOnlyTheOrganizationsOwnRoutes() {
        UUID routeA = insertRoute(orgA, SYSTEM, boardA, true);
        UUID routeB = insertRoute(orgB, SYSTEM, boardB, true);

        List<AlertRouteListProjection> listedA = alertRouteRepository.findAllWithBoard(orgA);
        List<AlertRouteListProjection> listedB = alertRouteRepository.findAllWithBoard(orgB);

        assertEquals(List.of(routeA), listedA.stream().map(AlertRouteListProjection::getId).toList());
        assertEquals(boardA, listedA.get(0).getBoardId());
        assertEquals(List.of(routeB), listedB.stream().map(AlertRouteListProjection::getId).toList());
        assertEquals(boardB, listedB.get(0).getBoardId());
    }

    @Test
    void findWithBoardByIdAndFindBoardRouteById_routeOfAnotherOrganization_isNotFound() {
        UUID routeA = insertRoute(orgA, SYSTEM, boardA, false);

        Optional<AlertRouteListProjection> withBoard = alertRouteRepository.findWithBoardById(orgB, routeA);
        Optional<AlertRouteBoardProjection> boardRoute = alertRouteRepository.findBoardRouteById(orgB, routeA);

        assertTrue(withBoard.isEmpty());
        assertTrue(boardRoute.isEmpty());
        assertTrue(alertRouteRepository.findWithBoardById(orgA, routeA).isPresent());
        assertTrue(alertRouteRepository.findBoardRouteById(orgA, routeA).isPresent());
    }

    @Test
    void updateRouteById_routeOfAnotherOrganization_changesNothing() {
        UUID routeA = insertRoute(orgA, SYSTEM, boardA, false);

        Integer updated = inTransaction(() -> alertRouteRepository.updateRouteById(orgB, routeA, boardB, true, null));

        assertEquals(0, updated);
        AlertRouteListProjection unchanged = alertRouteRepository.findWithBoardById(orgA, routeA).orElseThrow();
        assertEquals(boardA, unchanged.getBoardId());
        assertFalse(unchanged.getIsDefault());
    }

    @Test
    void updateRouteById_routeOfTheOrganization_repointsToABoardOfTheSameOrganization() {
        UUID routeA = insertRoute(orgA, SYSTEM, boardA, false);

        Integer updated = inTransaction(() -> alertRouteRepository.updateRouteById(orgA, routeA, secondBoardA, false, null));

        assertEquals(1, updated);
        assertEquals(secondBoardA, alertRouteRepository.findWithBoardById(orgA, routeA).orElseThrow().getBoardId());
    }

    @Test
    void deleteRouteById_routeOfAnotherOrganization_leavesTheRouteInPlace() {
        UUID routeA = insertRoute(orgA, SYSTEM, boardA, false);
        UUID routeB = insertRoute(orgB, SYSTEM, boardB, false);

        Integer deletedWithWrongOrganization = inTransaction(() -> alertRouteRepository.deleteRouteById(orgB, routeA));

        assertEquals(0, deletedWithWrongOrganization);
        assertTrue(alertRouteRepository.findBoardRouteById(orgA, routeA).isPresent());

        Integer deleted = inTransaction(() -> alertRouteRepository.deleteRouteById(orgA, routeA));

        assertEquals(1, deleted);
        assertTrue(alertRouteRepository.findBoardRouteById(orgA, routeA).isEmpty());
        assertTrue(alertRouteRepository.findBoardRouteById(orgB, routeB).isPresent());
    }

    @Test
    void existsByOrganizationIdAndSystemKey_systemMappedOnlyInOneOrganization_isTrueOnlyThere() {
        insertRoute(orgA, "only-a", boardA, false);
        insertRoute(orgA, SYSTEM, boardA, false);
        insertRoute(orgB, SYSTEM, boardB, false);

        assertTrue(alertRouteRepository.existsByOrganizationIdAndSystemKey(orgA, "only-a"));
        assertFalse(alertRouteRepository.existsByOrganizationIdAndSystemKey(orgB, "only-a"));
        assertTrue(alertRouteRepository.existsByOrganizationIdAndSystemKey(orgA, SYSTEM));
        assertTrue(alertRouteRepository.existsByOrganizationIdAndSystemKey(orgB, SYSTEM));
    }

    @Test
    void findRoutesBySystemAndFindDefaultRoute_sameSystemAndDefaultInBothOrganizations_returnEachOwnBoard() {
        insertRoute(orgA, SYSTEM, boardA, false);
        insertRoute(orgA, "web", secondBoardA, true);
        insertRoute(orgB, SYSTEM, boardB, true);

        Map<String, AlertRouteTarget> mapA = routesBySystem(orgA);
        Map<String, AlertRouteTarget> mapB = routesBySystem(orgB);

        assertEquals(Map.of(SYSTEM, new AlertRouteTarget(boardA, null), "web", new AlertRouteTarget(secondBoardA, null)),
                mapA);
        assertEquals(Map.of(SYSTEM, new AlertRouteTarget(boardB, null)), mapB);
        assertEquals(secondBoardA, defaultBoardOf(orgA));
        assertEquals(boardB, defaultBoardOf(orgB));
    }

    /**
     * A route's playbook travels with its board to the handler, for a mapped system and for the default route,
     * and the playbook keys list names only the routes of the playbook's organization.
     */
    @Test
    void routesWithPlaybook_carryThePlaybookAndAreListedByPlaybook() {
        // Arrange: a playbook of A on a mapped route and on the default route of A.
        UUID playbookA = insertPlaybook(orgA, "KPBK-01");
        insertRoute(orgA, SYSTEM, boardA, false, playbookA);
        insertRoute(orgA, "web", secondBoardA, true, playbookA);
        insertRoute(orgA, "plain", secondBoardA, false);
        insertRoute(orgB, SYSTEM, boardB, true);

        // Act: read the routes as the handler does, and the routes that use the playbook.
        Map<String, AlertRouteTarget> mapA = routesBySystem(orgA);
        AlertRouteTarget defaultA = new AlertRouteQueryServiceImpl(alertRouteRepository, alertRouteMapper)
                .getDefaultRoute(orgA).orElseThrow();
        List<String> usingA = alertRouteRepository.findSystemKeysByPlaybookId(orgA, playbookA);
        List<String> usingB = alertRouteRepository.findSystemKeysByPlaybookId(orgB, playbookA);

        // Assert: the playbook is on both routes that name it, and listed in system key order for A only.
        assertEquals(new AlertRouteTarget(boardA, playbookA), mapA.get(SYSTEM));
        assertEquals(new AlertRouteTarget(secondBoardA, null), mapA.get("plain"));
        assertEquals(new AlertRouteTarget(secondBoardA, playbookA), defaultA);
        assertEquals(List.of(SYSTEM, "web"), usingA);
        assertTrue(usingB.isEmpty());
    }

    /**
     * The route list answers each route with its playbook's key and title, and a route whose playbook was deleted
     * keeps the id but shows no key or title.
     */
    @Test
    void findWithBoardById_routeWithPlaybook_namesThePlaybookWhileItIsLive() {
        // Arrange: a route naming a playbook of A.
        UUID playbookA = insertPlaybook(orgA, "KPBK-02");
        UUID routeA = insertRoute(orgA, SYSTEM, boardA, false, playbookA);

        // Act: read the route, then again after the playbook is soft-deleted.
        AlertRouteListProjection live = alertRouteRepository.findWithBoardById(orgA, routeA).orElseThrow();
        jdbc.update("UPDATE kazan.playbooks SET deleted = TRUE WHERE id = ?", playbookA);
        AlertRouteListProjection afterDelete = alertRouteRepository.findWithBoardById(orgA, routeA).orElseThrow();

        // Assert: the live playbook is named; the deleted one only by id.
        assertEquals(playbookA, live.getPlaybookId());
        assertEquals("KPBK-02", live.getPlaybookKey());
        assertEquals("Playbook KPBK-02", live.getPlaybookTitle());
        assertEquals(playbookA, afterDelete.getPlaybookId());
        assertNull(afterDelete.getPlaybookKey());
        assertNull(afterDelete.getPlaybookTitle());
    }

    /**
     * Updating a route writes its playbook, and an update without one clears it.
     */
    @Test
    void updateRouteById_withPlaybookThenWithout_setsThenClearsIt() {
        // Arrange: a route of A without a playbook, and a playbook of A.
        UUID routeA = insertRoute(orgA, SYSTEM, boardA, false);
        UUID playbookA = insertPlaybook(orgA, "KPBK-03");

        // Act: point the route at the playbook, then clear it.
        inTransaction(() -> alertRouteRepository.updateRouteById(orgA, routeA, boardA, false, playbookA));
        UUID afterSet = alertRouteRepository.findWithBoardById(orgA, routeA).orElseThrow().getPlaybookId();
        inTransaction(() -> alertRouteRepository.updateRouteById(orgA, routeA, boardA, false, null));
        UUID afterClear = alertRouteRepository.findWithBoardById(orgA, routeA).orElseThrow().getPlaybookId();

        // Assert: set, then cleared.
        assertEquals(playbookA, afterSet);
        assertNull(afterClear);
    }

    /**
     * The composite foreign key refuses a route that names a playbook of another organization.
     */
    @Test
    void updateRouteById_playbookOfAnotherOrganization_isRefusedByTheDatabase() {
        // Arrange: a route of A and a playbook of B.
        UUID routeA = insertRoute(orgA, SYSTEM, boardA, false);
        UUID playbookB = insertPlaybook(orgB, "KPBK-04");

        // Act and Assert: the write breaks the foreign key and the route keeps no playbook.
        assertThrows(DataIntegrityViolationException.class, () ->
                inTransaction(() -> alertRouteRepository.updateRouteById(orgA, routeA, boardA, false, playbookB)));
        assertNull(alertRouteRepository.findWithBoardById(orgA, routeA).orElseThrow().getPlaybookId());
    }

    @Test
    void findDefaultBoardId_organizationWithoutDefault_isEmptyEvenWhenAnotherOrganizationHasOne() {
        insertRoute(orgA, SYSTEM, boardA, false);
        insertRoute(orgB, SYSTEM, boardB, true);

        assertTrue(alertRouteRepository.findDefaultRoute(orgA).isEmpty());
    }

    @Test
    void clearDefault_organizationA_leavesTheDefaultOfOrganizationBInPlace() {
        UUID defaultA = insertRoute(orgA, SYSTEM, boardA, true);
        insertRoute(orgB, SYSTEM, boardB, true);

        Integer cleared = inTransaction(() -> alertRouteRepository.clearDefault(orgA));

        assertEquals(1, cleared);
        assertFalse(alertRouteRepository.findWithBoardById(orgA, defaultA).orElseThrow().getIsDefault());
        assertTrue(alertRouteRepository.findDefaultRoute(orgA).isEmpty());
        assertEquals(boardB, defaultBoardOf(orgB));
    }

    @Test
    void clearDefault_thenNewDefaultInOrganizationA_keepsOneDefaultPerOrganization() {
        insertRoute(orgA, SYSTEM, boardA, true);
        UUID second = insertRoute(orgA, "web", secondBoardA, false);
        insertRoute(orgB, SYSTEM, boardB, true);

        inTransaction(() -> {
            alertRouteRepository.clearDefault(orgA);
            return alertRouteRepository.updateRouteById(orgA, second, secondBoardA, true, null);
        });

        assertEquals(secondBoardA, defaultBoardOf(orgA));
        assertEquals(boardB, defaultBoardOf(orgB));
    }

    // ---- webhook routing, with the real queries behind the handler ----

    @Test
    void handle_webhookBoundToOrganizationA_filesMappedSystemOnTheBoardOfA() {
        insertRoute(orgA, SYSTEM, boardA, false);
        insertRoute(orgA, "fallback", secondBoardA, true);
        insertRoute(orgB, SYSTEM, boardB, true);
        TicketService ticketService = mock(TicketService.class);
        AlertmanagerIncidentHandler handler = handlerWith(ticketService);

        handler.handle(orgA, request(alert("fp1", SYSTEM)));

        verify(ticketService).reportIncident(any(SystemActor.class), eq(orgA), eq(boardA),
                any(), any(IncidentReport.class), anyBoolean());
        verify(ticketService, never()).reportIncident(any(), any(), eq(boardB), any(), any(), anyBoolean());
    }

    @Test
    void handle_webhookBoundToOrganizationA_sendsUnroutedAlertToTheDefaultOfAAndNeverB() {
        insertRoute(orgA, "fallback", secondBoardA, true);
        insertRoute(orgB, "other", boardB, true);
        TicketService ticketService = mock(TicketService.class);
        AlertmanagerIncidentHandler handler = handlerWith(ticketService);

        handler.handle(orgA, request(alert("fp1", "unmapped")));

        verify(ticketService).reportIncident(any(SystemActor.class), eq(orgA), eq(secondBoardA),
                any(), any(IncidentReport.class), anyBoolean());
        verify(ticketService, never()).reportIncident(any(), any(), eq(boardB), any(), any(), anyBoolean());
    }

    @Test
    void handle_webhookBoundToOrganizationAWithoutRoutesOrDefault_isRefusedEvenWhenBHasBoth() {
        insertRoute(orgB, SYSTEM, boardB, true);
        TicketService ticketService = mock(TicketService.class);
        AlertmanagerIncidentHandler handler = handlerWith(ticketService);

        assertThrows(NotFoundException.class, () -> handler.handle(orgA, request(alert("fp1", SYSTEM))));

        verify(ticketService, never()).reportIncident(any(), any(), any(), any(), any(), anyBoolean());
    }

    private Map<String, AlertRouteTarget> routesBySystem(UUID organizationId) {
        return new AlertRouteQueryServiceImpl(alertRouteRepository, alertRouteMapper).getRoutesBySystem(organizationId);
    }

    private UUID defaultBoardOf(UUID organizationId) {
        return alertRouteRepository.findDefaultRoute(organizationId).orElseThrow().getBoardId();
    }

    private AlertmanagerIncidentHandler handlerWith(TicketService ticketService) {
        SystemActorQueryService systemActorQueryService = mock(SystemActorQueryService.class);
        SystemActor actor = SystemActor.builder().name("Alertmanager").type(SystemActorType.ALERTMANAGER).build();
        when(systemActorQueryService.findByType(SystemActorType.ALERTMANAGER)).thenReturn(Optional.of(actor));
        OrganizationQueryService organizationQueryService = mock(OrganizationQueryService.class);
        when(organizationQueryService.getOrganizationEntityById(any(UUID.class)))
                .thenReturn(Organization.builder().status(OrganizationStatus.ACTIVE).build());
        when(ticketService.reportIncident(any(), any(), any(), any(), any(), anyBoolean())).thenReturn(IncidentOutcome.CREATED);
        LoggingService loggingService = mock(LoggingService.class);
        return new AlertmanagerIncidentHandler(systemActorQueryService,
                new AlertRouteQueryServiceImpl(alertRouteRepository, alertRouteMapper),
                new AlertRouteValidator(alertRouteRepository, organizationQueryService,
                        mock(PlaybookQueryService.class), loggingService),
                new AlertmanagerIncidentMapper(), ticketService, loggingService);
    }

    private static AlertmanagerAlertRequest alert(String fingerprint, String system) {
        return new AlertmanagerAlertRequest("firing", Map.of("system", system), null, Instant.now(), null, null,
                fingerprint);
    }

    private static AlertmanagerWebhookRequest request(AlertmanagerAlertRequest alert) {
        return new AlertmanagerWebhookRequest("4", null, null, null, null, null, null, null, null, List.of(alert));
    }
}
