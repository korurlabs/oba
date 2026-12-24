package com.korur.oba.apps.kazan.compliance.service.integration;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.support.TransactionTemplate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// 3. Java SDK
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.dto.internal.ComplianceDevicePostureInternal;
import com.korur.oba.apps.kazan.compliance.dto.internal.ComplianceDeviceRuleResultInternal;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceDeviceRuleKey;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceDeviceRuleOutcome;
import com.korur.oba.apps.kazan.compliance.service.ComplianceDeviceFindingService;
import com.korur.oba.shrine.agent.support.AbstractAgentIT;

/**
 * The device findings against the real schema and the real reporter: a Mac failing two rules opens one P1 incident
 * per rule on the board Ulak incidents are routed to, and a second run opens no more. A report refused because no
 * board takes Ulak incidents rolls back only its own transaction, so a write of the caller's transaction made before
 * the findings still commits. A rule the Mac passes again closes its open incident in the board's ACTIVE sprint.
 *
 * Other test classes share the database, so every read is narrowed to this test's board or organization.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-22
 * @updated 2026-12-24
 */
@DisplayName("Reporting the device rules Macs fail, against the database")
class ComplianceDeviceFindingServiceIT extends AbstractAgentIT {

    @Autowired
    private ComplianceDeviceFindingService deviceFindingService;

    // Runs the caller's transaction around the findings.
    @Autowired
    private PlatformTransactionManager transactionManager;

    private Tenant tenant;
    private UUID boardId;
    private String serialNumber;

    @BeforeEach
    void setUp() throws Exception {
        tenant = newTenant();
        String prefix = "D" + uniqueSuffix().substring(0, 8).toUpperCase();
        boardId = UUID.fromString(read(mockMvc.perform(in(tenant, post("/kazan/boards"), ownerJwt(tenant),
                        "{\"name\":\"Board " + prefix + "\",\"prefix\":\"" + prefix + "\"}"))
                .andExpect(status().is2xxSuccessful()).andReturn(), "$.data.id"));
        serialNumber = "C02" + uniqueSuffix().substring(0, 9).toUpperCase();
    }

    /**
     * Routes the organization's Ulak incidents to the test board.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-22
     */
    private void routeUlakIncidentsToTheBoard() {
        jdbcTemplate.update("INSERT INTO kazan.alert_routes (id, system_key, board_id, organization_id) "
                + "VALUES (?, ?, ?, ?)", UUID.randomUUID(), "ulak", boardId, tenant.organization().getId());
    }

    /**
     * A Mac of the test that fails the given rules.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-22
     */
    private ComplianceDevicePostureInternal aMacFailing(ComplianceDeviceRuleKey... ruleKeys) {
        return aMac(ComplianceDeviceRuleOutcome.FAIL, ruleKeys);
    }

    /**
     * The Mac of the test with the given outcome on each given rule, checked at a fixed instant.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-24
     * @updated 2026-12-24
     */
    private ComplianceDevicePostureInternal aMac(ComplianceDeviceRuleOutcome outcome,
                                                 ComplianceDeviceRuleKey... ruleKeys) {
        List<ComplianceDeviceRuleResultInternal> results = new ArrayList<>();
        for (ComplianceDeviceRuleKey ruleKey : ruleKeys) {
            results.add(new ComplianceDeviceRuleResultInternal(ruleKey, outcome));
        }
        return ComplianceDevicePostureInternal.builder()
                .deviceId(UUID.randomUUID())
                .serialNumber(serialNumber)
                .results(results)
                .checkedAt(Instant.parse("2026-12-24T09:30:00Z"))
                .build();
    }

    /**
     * Starts an ACTIVE sprint on the test board, which a closed backlog incident joins.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-24
     * @updated 2026-12-24
     */
    private String startASprint() throws Exception {
        String sprintId = read(mockMvc.perform(in(tenant, post("/kazan/boards/" + boardId + "/sprints"),
                        ownerJwt(tenant), "{\"name\":\"Running\"}"))
                .andExpect(status().is2xxSuccessful()).andReturn(), "$.data.id");
        jdbcTemplate.update("UPDATE kazan.sprints SET status = 'ACTIVE'::kazan_sprint_status_enum WHERE id = ?::uuid",
                sprintId);
        return sprintId;
    }

    /**
     * The status, sprint and RCA of the test Mac's incident of the given rule.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-24
     * @updated 2026-12-24
     */
    private Map<String, Object> incidentTicket(ComplianceDeviceRuleKey ruleKey) {
        return jdbcTemplate.queryForMap("SELECT status::text AS status, sprint_id::text AS sprint_id, rca "
                + "FROM kazan.tickets WHERE board_id = ? AND incident_key = ?", boardId,
                "ulak-device:" + serialNumber + ":" + ruleKey.name());
    }

    /**
     * How many P1 incident tickets of the given rule of the test Mac the board holds.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-22
     */
    private long incidentTickets(ComplianceDeviceRuleKey ruleKey) {
        Long count = jdbcTemplate.queryForObject("SELECT count(*) FROM kazan.tickets WHERE board_id = ? "
                        + "AND incident_key = ? AND type::text = 'INCIDENT' AND priority::text = 'P1'", Long.class,
                boardId, "ulak-device:" + serialNumber + ":" + ruleKey.name());
        // A count query always answers a row; an absent one counts as no ticket.
        if (count == null) {
            return 0;
        }
        return count;
    }

    @Nested
    @DisplayName("Reporting the failed rules")
    class ReportFailedRules {

        @Test
        @DisplayName("A Mac failing two rules keeps one open P1 incident per rule across two runs")
        void macFailingTwice_keepsOneIncidentPerRule() {
            // Arrange: Ulak incidents go to the board; a Mac fails FileVault and the firewall.
            routeUlakIncidentsToTheBoard();
            ComplianceDevicePostureInternal mac = aMacFailing(ComplianceDeviceRuleKey.FILEVAULT,
                    ComplianceDeviceRuleKey.FIREWALL);

            // Act: two syncs find the same failures.
            deviceFindingService.reportFailedRules(tenant.organization().getId(), List.of(mac));
            deviceFindingService.reportFailedRules(tenant.organization().getId(), List.of(mac));

            // Assert: one incident per rule.
            assertThat(incidentTickets(ComplianceDeviceRuleKey.FILEVAULT)).isEqualTo(1);
            assertThat(incidentTickets(ComplianceDeviceRuleKey.FIREWALL)).isEqualTo(1);
        }

        @Test
        @DisplayName("A report refused for want of a board never rolls back the caller's transaction")
        void refusedReport_neverRollsBackTheCallersTransaction() {
            // Arrange: no board takes Ulak incidents; the caller renames the organization before the findings.
            UUID organizationId = tenant.organization().getId();
            String storedBeforeTheFindings = "Renamed " + uniqueSuffix();
            ComplianceDevicePostureInternal mac = aMacFailing(ComplianceDeviceRuleKey.FILEVAULT);

            // Act and Assert: the caller's transaction commits; a joined refusal would fail it as rollback-only.
            assertThatCode(() -> new TransactionTemplate(transactionManager)
                    .executeWithoutResult((TransactionStatus transaction) -> {
                        jdbcTemplate.update("UPDATE shrine.organizations SET name = ? WHERE id = ?",
                                storedBeforeTheFindings, organizationId);
                        deviceFindingService.reportFailedRules(organizationId, List.of(mac));
                    })).doesNotThrowAnyException();

            // Assert: the caller's write is stored and no ticket was opened.
            String storedName = jdbcTemplate.queryForObject("SELECT name FROM shrine.organizations WHERE id = ?",
                    String.class, organizationId);
            assertThat(storedName).isEqualTo(storedBeforeTheFindings);
            assertThat(incidentTickets(ComplianceDeviceRuleKey.FILEVAULT)).isZero();
        }
    }

    @Nested
    @DisplayName("Closing the findings of passed rules")
    class ClosePassedRules {

        @Test
        @DisplayName("A rule the Mac passes again closes its open incident in the board's ACTIVE sprint, with a review")
        void macPassingAgain_closesItsIncident() throws Exception {
            // Arrange: Ulak incidents go to the board, which runs a sprint; the Mac failed FileVault.
            routeUlakIncidentsToTheBoard();
            String sprintId = startASprint();
            UUID organizationId = tenant.organization().getId();
            deviceFindingService.reportFailedRules(organizationId,
                    List.of(aMacFailing(ComplianceDeviceRuleKey.FILEVAULT)));

            // Act: the next sync finds FileVault on.
            deviceFindingService.closePassedRules(organizationId,
                    List.of(aMac(ComplianceDeviceRuleOutcome.PASS, ComplianceDeviceRuleKey.FILEVAULT)));

            // Assert: the incident is DONE in the sprint, its RCA naming the check.
            Map<String, Object> ticket = incidentTicket(ComplianceDeviceRuleKey.FILEVAULT);
            assertThat(ticket.get("status")).isEqualTo("DONE");
            assertThat(ticket.get("sprint_id")).isEqualTo(sprintId);
            assertThat(ticket.get("rca"))
                    .isEqualTo("Ulak found the Mac passing this device rule again at 2026-12-24T09:30:00Z.");
        }

        @Test
        @DisplayName("A rule that cannot be judged leaves its open incident open")
        void unknownRule_leavesTheIncidentOpen() throws Exception {
            // Arrange: as above, but the next sync cannot judge FileVault.
            routeUlakIncidentsToTheBoard();
            startASprint();
            UUID organizationId = tenant.organization().getId();
            deviceFindingService.reportFailedRules(organizationId,
                    List.of(aMacFailing(ComplianceDeviceRuleKey.FILEVAULT)));

            // Act
            deviceFindingService.closePassedRules(organizationId,
                    List.of(aMac(ComplianceDeviceRuleOutcome.UNKNOWN, ComplianceDeviceRuleKey.FILEVAULT)));

            // Assert: still TODO in the backlog.
            Map<String, Object> ticket = incidentTicket(ComplianceDeviceRuleKey.FILEVAULT);
            assertThat(ticket.get("status")).isEqualTo("TODO");
            assertThat(ticket.get("sprint_id")).isNull();
        }
    }
}
