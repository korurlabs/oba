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
import java.util.ArrayList;
import java.util.List;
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
 * the findings still commits.
 *
 * Other test classes share the database, so every read is narrowed to this test's board or organization.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-22
 * @updated 2026-12-22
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
        List<ComplianceDeviceRuleResultInternal> results = new ArrayList<>();
        for (ComplianceDeviceRuleKey ruleKey : ruleKeys) {
            results.add(new ComplianceDeviceRuleResultInternal(ruleKey, ComplianceDeviceRuleOutcome.FAIL));
        }
        return ComplianceDevicePostureInternal.builder()
                .deviceId(UUID.randomUUID())
                .serialNumber(serialNumber)
                .results(results)
                .build();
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
}
