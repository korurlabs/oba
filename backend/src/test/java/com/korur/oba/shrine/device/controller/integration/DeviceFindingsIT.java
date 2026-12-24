package com.korur.oba.shrine.device.controller.integration;

// 1. Framework-level
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;

// 2. Third-party
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.startsWith;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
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
import com.korur.oba.shrine.device.entity.Device;
import com.korur.oba.shrine.device.enums.DeviceStatus;
import com.korur.oba.shrine.device.repository.DeviceRepository;

/**
 * Purpose:
 * Runs GET /devices/{deviceId}/findings and GET /devices/findings through the whole security chain against
 * PostgreSQL, with finding tickets opened by the real reporter.
 *
 * Bigger picture:
 * Both are for organization admins only, answer only the tickets that are not DONE, and never reveal a device of
 * another organization.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-24
 * @updated 2026-12-24
 */
@DisplayName("GET /devices/findings and /devices/{deviceId}/findings")
class DeviceFindingsIT extends AbstractAgentIT {

    @Autowired
    private DeviceRepository deviceRepository;

    @Autowired
    private ComplianceDeviceFindingService deviceFindingService;

    private Tenant tenant;
    private String boardPrefix;

    @BeforeEach
    void setUp() throws Exception {
        tenant = newTenant();
        boardPrefix = "F" + uniqueSuffix().substring(0, 8).toUpperCase();
        UUID boardId = UUID.fromString(read(mockMvc.perform(in(tenant, post("/kazan/boards"), ownerJwt(tenant),
                        "{\"name\":\"Board " + boardPrefix + "\",\"prefix\":\"" + boardPrefix + "\"}"))
                .andExpect(status().is2xxSuccessful()).andReturn(), "$.data.id"));
        jdbcTemplate.update("INSERT INTO kazan.alert_routes (id, system_key, board_id, organization_id) "
                + "VALUES (?, ?, ?, ?)", UUID.randomUUID(), "ulak", boardId, tenant.organization().getId());
    }

    /** A live enrolled device of the given tenant's organization. */
    private Device aDevice(Tenant owner) {
        return deviceRepository.saveAndFlush(Device.builder()
                .organizationId(owner.organization().getId())
                .serialNumber("C02" + uniqueSuffix().substring(0, 9).toUpperCase())
                .status(DeviceStatus.ENROLLED)
                .build());
    }

    /** Opens the finding tickets of the Mac failing the given rules, as a discovery sync does. */
    private void reportFailing(Device device, ComplianceDeviceRuleKey... ruleKeys) {
        List<ComplianceDeviceRuleResultInternal> results = new ArrayList<>();
        for (ComplianceDeviceRuleKey ruleKey : ruleKeys) {
            results.add(new ComplianceDeviceRuleResultInternal(ruleKey, ComplianceDeviceRuleOutcome.FAIL));
        }
        deviceFindingService.reportFailedRules(device.getOrganizationId(), List.of(ComplianceDevicePostureInternal
                .builder().deviceId(device.getId()).serialNumber(device.getSerialNumber()).results(results).build()));
    }

    @Test
    @DisplayName("An admin sees a Mac's open findings with their ticket keys; a DONE ticket is left out")
    void admin_seesOpenFindingsWithoutTheDoneOnes() throws Exception {
        // Arrange: the Mac fails FileVault and the firewall; the firewall ticket is then done.
        Device device = aDevice(tenant);
        reportFailing(device, ComplianceDeviceRuleKey.FILEVAULT, ComplianceDeviceRuleKey.FIREWALL);
        jdbcTemplate.update("UPDATE kazan.tickets SET status = 'DONE' WHERE incident_key = ?",
                "ulak-device:" + device.getSerialNumber() + ":FIREWALL");

        // Act and Assert: only the FileVault finding is open, with its ticket key on the test board.
        mockMvc.perform(in(tenant, MockMvcRequestBuilders.get("/devices/" + device.getId() + "/findings"),
                        jwtOf(tenant.admin().getUser()), null))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.deviceId").value(device.getId().toString()))
                .andExpect(jsonPath("$.data.openFindingCount").value(1))
                .andExpect(jsonPath("$.data.openFindings[0].ruleKey").value("FILEVAULT"))
                .andExpect(jsonPath("$.data.openFindings[0].priority").value("P1"))
                .andExpect(jsonPath("$.data.openFindings[0].ticketKey").value(
                        startsWith(boardPrefix + "-")))
                .andExpect(jsonPath("$.data.openFindings[0].openedAt").exists());
    }

    @Test
    @DisplayName("The batch answers each of the organization's Macs and leaves out a Mac of another organization")
    void batch_answersOnlyTheOrganizationsMacs() throws Exception {
        // Arrange: one failing Mac, one compliant Mac, one Mac of another organization.
        Device failing = aDevice(tenant);
        Device compliant = aDevice(tenant);
        Device foreign = aDevice(newTenant());
        reportFailing(failing, ComplianceDeviceRuleKey.SIP);

        // Act and Assert: two rows, the failing Mac with one finding and the compliant one with none.
        mockMvc.perform(in(tenant, MockMvcRequestBuilders.get("/devices/findings")
                                .param("deviceIds", failing.getId().toString(), compliant.getId().toString(),
                                        foreign.getId().toString()),
                        jwtOf(tenant.admin().getUser()), null))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data", hasSize(2)))
                .andExpect(jsonPath("$.data[*].deviceId", containsInAnyOrder(failing.getId().toString(),
                        compliant.getId().toString())))
                .andExpect(jsonPath("$.data[?(@.deviceId == '" + failing.getId() + "')].openFindingCount")
                        .value(1))
                .andExpect(jsonPath("$.data[?(@.deviceId == '" + compliant.getId() + "')].openFindingCount")
                        .value(0));
    }

    @Test
    @DisplayName("The findings of another organization's device are not found")
    void deviceOfAnotherOrganization_isNotFound() throws Exception {
        // Arrange
        Device foreign = aDevice(newTenant());

        // Act and Assert
        mockMvc.perform(in(tenant, MockMvcRequestBuilders.get("/devices/" + foreign.getId() + "/findings"),
                        jwtOf(tenant.admin().getUser()), null))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error.code").value("DEV_NOT_001"));
    }

    @Test
    @DisplayName("A batch without a device id is refused")
    void batchWithoutIds_isRefused() throws Exception {
        // Act and Assert
        mockMvc.perform(in(tenant, MockMvcRequestBuilders.get("/devices/findings"),
                        jwtOf(tenant.admin().getUser()), null))
                .andExpect(status().isUnprocessableEntity());
    }

    @Test
    @DisplayName("A member who is not an admin is refused on both paths")
    void member_isForbidden() throws Exception {
        // Arrange
        Device device = aDevice(tenant);

        // Act and Assert
        mockMvc.perform(in(tenant, MockMvcRequestBuilders.get("/devices/" + device.getId() + "/findings"),
                        jwtOf(tenant.member().getUser()), null))
                .andExpect(status().isForbidden());
        mockMvc.perform(in(tenant, MockMvcRequestBuilders.get("/devices/findings")
                                .param("deviceIds", device.getId().toString()),
                        jwtOf(tenant.member().getUser()), null))
                .andExpect(status().isForbidden());
    }
}
