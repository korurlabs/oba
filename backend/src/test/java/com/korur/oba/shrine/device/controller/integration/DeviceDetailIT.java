package com.korur.oba.shrine.device.controller.integration;

// 1. Framework-level
import jakarta.persistence.EntityManagerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;

// 2. Third-party
import org.hibernate.SessionFactory;
import org.hibernate.stat.Statistics;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// 3. Java SDK
import java.sql.Timestamp;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;

// 4. Internal
import com.korur.oba.shrine.device.entity.Device;
import com.korur.oba.shrine.device.entity.DeviceCommand;
import com.korur.oba.shrine.device.entity.DeviceEnrollment;
import com.korur.oba.shrine.device.entity.DeviceInventory;
import com.korur.oba.shrine.device.enums.DeviceCommandRequestType;
import com.korur.oba.shrine.device.enums.DeviceCommandStatus;
import com.korur.oba.shrine.device.enums.DeviceDeactivationReason;
import com.korur.oba.shrine.device.enums.DeviceEnrollmentStatus;
import com.korur.oba.shrine.device.enums.DeviceInventoryKind;
import com.korur.oba.shrine.device.enums.DeviceStatus;
import com.korur.oba.shrine.device.repository.DeviceCommandRepository;
import com.korur.oba.shrine.device.repository.DeviceEnrollmentRepository;
import com.korur.oba.shrine.device.repository.DeviceInventoryRepository;
import com.korur.oba.shrine.device.repository.DeviceRepository;
import com.korur.oba.support.AbstractTenantIT;

/**
 * Purpose:
 * Runs GET /devices/{deviceId} and GET /devices/{deviceId}/commands against the Flyway-migrated PostgreSQL
 * schema, with the access interceptor.
 *
 * Bigger picture:
 * Only the real stack shows that the organization scope holds on both reads, that the active enrollment is
 * found among the device's enrollments, and that the command history pages in order without ever answering
 * a payload, result, PIN or ErrorChain.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-20
 * @updated 2026-12-20
 */
@DisplayName("Reading one managed Mac and its command history")
class DeviceDetailIT extends AbstractTenantIT {

    // Stored values a response must never carry.
    private static final String NEVER_SHOWN = "plain-text-that-must-never-be-printed";

    @Autowired
    private DeviceRepository deviceRepository;

    @Autowired
    private DeviceEnrollmentRepository deviceEnrollmentRepository;

    @Autowired
    private DeviceCommandRepository deviceCommandRepository;

    @Autowired
    private DeviceInventoryRepository deviceInventoryRepository;

    @Autowired
    private EntityManagerFactory entityManagerFactory;

    /**
     * Purpose:
     * A live enrolled device of the tenant's organization with the given owner.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param tenant      the tenant
     * @param ownerUserId the owner, or null
     * @return the device
     */
    private Device aDevice(Tenant tenant, UUID ownerUserId) {
        return deviceRepository.saveAndFlush(Device.builder()
                .organizationId(tenant.organization().getId())
                .serialNumber("C02" + uniqueSuffix().toUpperCase())
                .name("Test Mac")
                .osVersion("15.2")
                .osBuild("24C101")
                .status(DeviceStatus.ENROLLED)
                .ownerUserId(ownerUserId)
                .suggestedOwnerEmail("reported@example.com")
                .build());
    }

    /**
     * Purpose:
     * An enrollment of the device with the status and certificate end.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param device   the device
     * @param status   the status
     * @param notAfter the certificate end
     * @return the enrollment
     */
    private DeviceEnrollment anEnrollment(Device device, DeviceEnrollmentStatus status, Instant notAfter) {
        DeviceEnrollment.DeviceEnrollmentBuilder builder = DeviceEnrollment.builder()
                .organizationId(device.getOrganizationId())
                .deviceId(device.getId())
                .status(status)
                .identityCertificateSha256(UUID.randomUUID().toString().replace("-", "")
                        + UUID.randomUUID().toString().replace("-", ""))
                .identityCertificateNotAfter(notAfter)
                .attestedSerialNumber(device.getSerialNumber())
                .attestedUdid(UUID.randomUUID().toString().toUpperCase())
                .pushToken(NEVER_SHOWN);
        // The database check ties the deactivation time and reason to the INACTIVE status exactly.
        if (status == DeviceEnrollmentStatus.INACTIVE) {
            builder.deactivatedAt(Instant.parse("2026-06-01T00:00:00Z"))
                    .deactivationReason(DeviceDeactivationReason.REPLACED);
        }
        return deviceEnrollmentRepository.saveAndFlush(builder.build());
    }

    /**
     * Purpose:
     * A command of the device under the enrollment, queued at the given time, with every secret column set.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param enrollment  the enrollment
     * @param status      the status
     * @param requesterId who asked for it, or null
     * @param queuedAt    when it was queued
     * @return the command
     */
    private DeviceCommand aCommand(DeviceEnrollment enrollment, DeviceCommandStatus status, UUID requesterId,
                                   Instant queuedAt) {
        DeviceCommand saved = deviceCommandRepository.saveAndFlush(DeviceCommand.builder()
                .organizationId(enrollment.getOrganizationId())
                .deviceId(enrollment.getDeviceId())
                .enrollmentId(enrollment.getId())
                .commandUuid(UUID.randomUUID())
                .requestType(DeviceCommandRequestType.SECURITY_INFO)
                .payloadPlistEncrypted(NEVER_SHOWN)
                .resultPlistEncrypted(NEVER_SHOWN)
                .errorChain(NEVER_SHOWN)
                .status(status)
                .requestedByUserId(requesterId)
                .build());
        jdbcTemplate.update("UPDATE shrine.device_commands SET created_at = ? WHERE id = ?",
                Timestamp.from(queuedAt), saved.getId());
        return saved;
    }

    /**
     * Purpose:
     * Lists the first page of the given size of the device's commands as an admin and counts the SQL
     * statements it ran.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param tenant the tenant
     * @param device the device
     * @param amount the page size
     * @return the number of prepared statements
     * @throws Exception if the request fails
     */
    private long countStatementsOfListing(Tenant tenant, Device device, int amount) throws Exception {
        Statistics statistics = entityManagerFactory.unwrap(SessionFactory.class).getStatistics();
        boolean statisticsWereEnabled = statistics.isStatisticsEnabled();
        try {
            // Statistics are on for the listing only, so the setup statements are not counted.
            statistics.setStatisticsEnabled(true);
            statistics.clear();
            mockMvc.perform(in(tenant, MockMvcRequestBuilders.get("/devices/" + device.getId() + "/commands")
                                    .param("amount", String.valueOf(amount))
                                    .param("page", "1"),
                            jwtOf(tenant.admin().getUser()), null))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.length()").value(amount));
            return statistics.getPrepareStatementCount();
        } finally {
            statistics.setStatisticsEnabled(statisticsWereEnabled);
        }
    }

    /**
     * Purpose:
     * The device page as an admin and others read it.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     */
    @Nested
    @DisplayName("GET /devices/{deviceId}")
    class GetDevice {

        /**
         * Purpose:
         * An admin sees the Mac with its owner and its ACTIVE enrollment, not an ended one, and no secret.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-20
         * @updated 2026-12-20
         * @throws Exception if the request fails
         */
        @Test
        @DisplayName("An admin sees the Mac with its owner and active enrollment, without secrets")
        void admin_seesDeviceWithOwnerAndActiveEnrollment() throws Exception {
            // Arrange
            Tenant tenant = newTenant();
            UUID ownerId = tenant.member().getUser().getId();
            Device device = aDevice(tenant, ownerId);
            anEnrollment(device, DeviceEnrollmentStatus.INACTIVE, Instant.parse("2026-01-01T00:00:00Z"));
            DeviceEnrollment active = anEnrollment(device, DeviceEnrollmentStatus.ACTIVE,
                    Instant.parse("2027-12-20T00:00:00Z"));
            deviceInventoryRepository.saveAndFlush(DeviceInventory.builder()
                    .organizationId(device.getOrganizationId())
                    .deviceId(device.getId())
                    .kind(DeviceInventoryKind.SECURITY_INFO)
                    .data(Map.of("FDE_Enabled", true, "FirewallSettings.FirewallEnabled", false))
                    .collectedAt(Instant.parse("2026-12-20T09:01:05Z"))
                    .build());

            // Act
            MvcResult result = mockMvc.perform(in(tenant, MockMvcRequestBuilders.get("/devices/" + device.getId()),
                            jwtOf(tenant.admin().getUser()), null))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.id").value(device.getId().toString()))
                    .andExpect(jsonPath("$.data.osBuild").value("24C101"))
                    .andExpect(jsonPath("$.data.owner.email").value(tenant.member().getUser().getEmail()))
                    .andExpect(jsonPath("$.data.suggestedOwnerEmail").value("reported@example.com"))
                    .andExpect(jsonPath("$.data.activeEnrollment.id").value(active.getId().toString()))
                    .andExpect(jsonPath("$.data.activeEnrollment.certificateNotAfter")
                            .value("2027-12-20T00:00:00Z"))
                    .andExpect(jsonPath("$.data.security.fileVaultEnabled").value(true))
                    .andExpect(jsonPath("$.data.security.firewallEnabled").value(false))
                    .andExpect(jsonPath("$.data.security.systemIntegrityProtectionEnabled").doesNotExist())
                    .andExpect(jsonPath("$.data.security.collectedAt").value("2026-12-20T09:01:05Z"))
                    .andExpect(jsonPath("$.data.belowMinimumMacos").value(false))
                    .andReturn();

            // Assert
            assertThat(result.getResponse().getContentAsString()).doesNotContain(NEVER_SHOWN);
        }

        /**
         * Purpose:
         * A device of another organization answers 404, like a missing one.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-20
         * @updated 2026-12-20
         * @throws Exception if the request fails
         */
        @Test
        @DisplayName("A device of another organization is not found")
        void deviceOfAnotherOrganization_isNotFound() throws Exception {
            // Arrange
            Tenant tenant = newTenant();
            Tenant other = newTenant();
            Device foreign = aDevice(other, null);

            // Act and Assert
            mockMvc.perform(in(tenant, MockMvcRequestBuilders.get("/devices/" + foreign.getId()),
                            jwtOf(tenant.admin().getUser()), null))
                    .andExpect(status().isNotFound())
                    .andExpect(jsonPath("$.error.code").value("DEV_NOT_001"));
        }

        /**
         * Purpose:
         * A member who is not an admin is refused.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-20
         * @updated 2026-12-20
         * @throws Exception if the request fails
         */
        @Test
        @DisplayName("A member who is not an admin is refused")
        void member_isForbidden() throws Exception {
            // Arrange
            Tenant tenant = newTenant();
            Device device = aDevice(tenant, null);

            // Act and Assert
            mockMvc.perform(in(tenant, MockMvcRequestBuilders.get("/devices/" + device.getId()),
                            jwtOf(tenant.member().getUser()), null))
                    .andExpect(status().isForbidden());
        }
    }

    /**
     * Purpose:
     * The command history as an admin and others read it.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     */
    @Nested
    @DisplayName("GET /devices/{deviceId}/commands")
    class ListCommands {

        /**
         * Purpose:
         * An admin pages through the device's commands newest first, with requester and error flag, and
         * no stored plist reaches the response.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-20
         * @updated 2026-12-20
         * @throws Exception if the request fails
         */
        @Test
        @DisplayName("An admin pages through the commands newest first, without any plist")
        void admin_pagesCommandsNewestFirstWithoutPlists() throws Exception {
            // Arrange
            Tenant tenant = newTenant();
            UUID requesterId = tenant.admin().getUser().getId();
            Device device = aDevice(tenant, null);
            DeviceEnrollment enrollment = anEnrollment(device, DeviceEnrollmentStatus.ACTIVE,
                    Instant.parse("2027-12-20T00:00:00Z"));
            aCommand(enrollment, DeviceCommandStatus.ACKNOWLEDGED, null, Instant.parse("2026-12-20T08:00:00Z"));
            DeviceCommand newest = aCommand(enrollment, DeviceCommandStatus.ERROR, requesterId,
                    Instant.parse("2026-12-20T10:00:00Z"));
            DeviceCommand middle = aCommand(enrollment, DeviceCommandStatus.QUEUED, null,
                    Instant.parse("2026-12-20T09:00:00Z"));
            jdbcTemplate.update("UPDATE shrine.device_commands SET error_chain = ? WHERE id = ?", """
                    <?xml version="1.0" encoding="UTF-8"?>
                    <plist version="1.0"><array><dict><key>ErrorCode</key><integer>12021</integer>
                    <key>ErrorDomain</key><string>MCMDMErrorDomain</string>
                    <key>USEnglishDescription</key><string>plain-text-that-must-never-be-printed</string>
                    </dict></array></plist>
                    """, newest.getId());
            Device otherDevice = aDevice(tenant, null);
            aCommand(anEnrollment(otherDevice, DeviceEnrollmentStatus.ACTIVE, Instant.parse("2027-12-20T00:00:00Z")),
                    DeviceCommandStatus.QUEUED, null, Instant.parse("2026-12-20T11:00:00Z"));

            // Act
            MvcResult result = mockMvc.perform(in(tenant, MockMvcRequestBuilders
                                    .get("/devices/" + device.getId() + "/commands")
                                    .param("amount", "2"),
                            jwtOf(tenant.admin().getUser()), null))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.pagination.totalElements").value(3))
                    .andExpect(jsonPath("$.data[*].id", contains(newest.getId().toString(),
                            middle.getId().toString())))
                    .andExpect(jsonPath("$.data[0].status").value("ERROR"))
                    .andExpect(jsonPath("$.data[0].errorReported").value(true))
                    .andExpect(jsonPath("$.data[0].errorCodes[0].errorDomain").value("MCMDMErrorDomain"))
                    .andExpect(jsonPath("$.data[0].errorCodes[0].errorCode").value(12021))
                    .andExpect(jsonPath("$.data[0].requestedBy.id").value(requesterId.toString()))
                    .andExpect(jsonPath("$.data[1].requestedBy").doesNotExist())
                    .andReturn();

            // Assert
            assertThat(result.getResponse().getContentAsString()).doesNotContain(NEVER_SHOWN);
        }

        /**
         * Purpose:
         * The commands of a device of another organization answer 404, like a missing device.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-20
         * @updated 2026-12-20
         * @throws Exception if the request fails
         */
        @Test
        @DisplayName("The commands of another organization's device are not found")
        void deviceOfAnotherOrganization_isNotFound() throws Exception {
            // Arrange
            Tenant tenant = newTenant();
            Tenant other = newTenant();
            Device foreign = aDevice(other, null);

            // Act and Assert
            mockMvc.perform(in(tenant, MockMvcRequestBuilders.get("/devices/" + foreign.getId() + "/commands"),
                            jwtOf(tenant.admin().getUser()), null))
                    .andExpect(status().isNotFound())
                    .andExpect(jsonPath("$.error.code").value("DEV_NOT_001"));
        }

        /**
         * Purpose:
         * Checks that a page of 2 and a page of 5 commands, each with a requester, run the same number of
         * SQL statements, so the requesters are not loaded one command at a time.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-20
         * @updated 2026-12-20
         * @throws Exception if a request fails
         */
        @Test
        @DisplayName("A page of 2 and a page of 5 commands with requesters run the same number of statements")
        void pageOfTwoAndPageOfFive_runTheSameNumberOfStatements() throws Exception {
            // Arrange
            Tenant tenant = newTenant();
            UUID adminId = tenant.admin().getUser().getId();
            UUID ownerId = tenant.owner().getUser().getId();
            Device device = aDevice(tenant, null);
            DeviceEnrollment enrollment = anEnrollment(device, DeviceEnrollmentStatus.ACTIVE,
                    Instant.parse("2027-12-20T00:00:00Z"));
            for (int index = 0; index < 5; index++) {
                UUID requesterId = adminId;
                if (index % 2 == 0) {
                    requesterId = ownerId;
                }
                aCommand(enrollment, DeviceCommandStatus.QUEUED, requesterId,
                        Instant.parse("2026-12-20T08:00:00Z").plusSeconds(index));
            }
            // The first call warms the plan caches and the connection pool, as a running server has.
            countStatementsOfListing(tenant, device, 2);

            // Act
            long statementsForTwo = countStatementsOfListing(tenant, device, 2);
            long statementsForFive = countStatementsOfListing(tenant, device, 5);

            // Assert
            assertThat(statementsForFive).as("statements for 5 vs 2 commands").isEqualTo(statementsForTwo);
        }
    }
}
