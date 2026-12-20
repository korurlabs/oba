package com.korur.oba.shrine.device.controller.integration;

// 1. Framework-level
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;

// 2. Third-party
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import static org.hamcrest.Matchers.contains;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// 3. Java SDK
import java.time.Instant;
import java.util.UUID;

// 4. Internal
import com.korur.oba.shrine.device.entity.Device;
import com.korur.oba.shrine.device.enums.DeviceStatus;
import com.korur.oba.shrine.device.repository.DeviceRepository;
import com.korur.oba.support.AbstractTenantIT;

/**
 * Purpose:
 * Runs GET /devices against the Flyway-migrated PostgreSQL schema, with the access interceptor, every
 * filter of the list and its sort.
 *
 * Bigger picture:
 * Only the real stack shows that the organization scope, the soft delete mapping and the native status
 * enum work together in the list query, and that the owner names come back for the page.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-20
 * @updated 2026-12-20
 */
@DisplayName("Listing an organization's managed Macs")
class DeviceListIT extends AbstractTenantIT {

    @Autowired
    private DeviceRepository deviceRepository;

    /**
     * Purpose:
     * A live device of the tenant's organization with the given facts.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param tenant      the tenant
     * @param serial      the serial number
     * @param osVersion   the macOS version
     * @param status      the status
     * @param lastCheckIn the last check-in, or null
     * @param ownerUserId the owner, or null
     * @return the device
     */
    private Device aDevice(Tenant tenant, String serial, String osVersion, DeviceStatus status, Instant lastCheckIn,
                           UUID ownerUserId) {
        return deviceRepository.saveAndFlush(Device.builder()
                .organizationId(tenant.organization().getId())
                .serialNumber(serial)
                .name("Mac " + serial)
                .osVersion(osVersion)
                .status(status)
                .lastCheckInAt(lastCheckIn)
                .ownerUserId(ownerUserId)
                .build());
    }

    /**
     * Purpose:
     * The endpoint as an admin and others call it.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     */
    @Nested
    @DisplayName("GET /devices")
    class ListDevices {

        /**
         * Purpose:
         * An admin sees the live Macs of the organization only, by serial number, with the owner's names.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-20
         * @updated 2026-12-20
         */
        @Test
        @DisplayName("An admin sees the organization's live Macs by serial, with their owners")
        void admin_seesOwnLiveDevicesBySerial() throws Exception {
            // Arrange
            Tenant tenant = newTenant();
            Tenant other = newTenant();
            UUID ownerId = tenant.member().getUser().getId();
            aDevice(tenant, "C02B" + uniqueSuffix().toUpperCase(), "15.2", DeviceStatus.ENROLLED, null, ownerId);
            Device first = aDevice(tenant, "C02A" + uniqueSuffix().toUpperCase(), "15.1", DeviceStatus.PENDING,
                    null, null);
            Device removed = aDevice(tenant, "C02C" + uniqueSuffix().toUpperCase(), "15.2", DeviceStatus.UNENROLLED,
                    null, null);
            deviceRepository.delete(removed);
            deviceRepository.flush();
            aDevice(other, "C02D" + uniqueSuffix().toUpperCase(), "15.2", DeviceStatus.ENROLLED, null, null);

            // Act and Assert
            mockMvc.perform(in(tenant, MockMvcRequestBuilders.get("/devices"), jwtOf(tenant.admin().getUser()), null))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.pagination.totalElements").value(2))
                    .andExpect(jsonPath("$.data[0].id").value(first.getId().toString()))
                    .andExpect(jsonPath("$.data[0].owner").doesNotExist())
                    .andExpect(jsonPath("$.data[1].owner.id").value(ownerId.toString()))
                    .andExpect(jsonPath("$.data[1].owner.email").value(tenant.member().getUser().getEmail()))
                    .andExpect(jsonPath("$.data[1].status").value("ENROLLED"));
        }

        /**
         * Purpose:
         * The owner, macOS version and status filters each narrow the list, ANDed.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-20
         * @updated 2026-12-20
         */
        @Test
        @DisplayName("Owner, macOS version and status narrow the list together")
        void ownerVersionAndStatus_narrowTheList() throws Exception {
            // Arrange
            Tenant tenant = newTenant();
            UUID ownerId = tenant.member().getUser().getId();
            Device match = aDevice(tenant, "C02A" + uniqueSuffix().toUpperCase(), "15.2", DeviceStatus.ENROLLED,
                    null, ownerId);
            aDevice(tenant, "C02B" + uniqueSuffix().toUpperCase(), "15.1", DeviceStatus.ENROLLED, null, ownerId);
            aDevice(tenant, "C02C" + uniqueSuffix().toUpperCase(), "15.2", DeviceStatus.PENDING, null, ownerId);
            aDevice(tenant, "C02D" + uniqueSuffix().toUpperCase(), "15.2", DeviceStatus.ENROLLED, null, null);

            // Act and Assert
            mockMvc.perform(in(tenant, MockMvcRequestBuilders.get("/devices")
                                    .param("ownerUserId", ownerId.toString())
                                    .param("osVersion", "15.2")
                                    .param("status", "ENROLLED"),
                            jwtOf(tenant.admin().getUser()), null))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data[*].id", contains(match.getId().toString())));
        }

        /**
         * Purpose:
         * The last check-in bounds keep the Macs inside them, and leave out a Mac that never checked in.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-20
         * @updated 2026-12-20
         */
        @Test
        @DisplayName("Last check-in bounds keep the Macs inside them, sorted by last check-in")
        void lastCheckInBounds_keepMacsInside() throws Exception {
            // Arrange
            Tenant tenant = newTenant();
            Instant from = Instant.parse("2026-12-10T00:00:00Z");
            Instant to = Instant.parse("2026-12-20T00:00:00Z");
            aDevice(tenant, "C02A" + uniqueSuffix().toUpperCase(), "15.2", DeviceStatus.ENROLLED,
                    Instant.parse("2026-12-09T23:59:59Z"), null);
            Device later = aDevice(tenant, "C02B" + uniqueSuffix().toUpperCase(), "15.2", DeviceStatus.ENROLLED,
                    Instant.parse("2026-12-19T12:00:00Z"), null);
            Device atFrom = aDevice(tenant, "C02C" + uniqueSuffix().toUpperCase(), "15.2", DeviceStatus.ENROLLED,
                    from, null);
            aDevice(tenant, "C02D" + uniqueSuffix().toUpperCase(), "15.2", DeviceStatus.ENROLLED, to, null);
            aDevice(tenant, "C02E" + uniqueSuffix().toUpperCase(), "15.2", DeviceStatus.PENDING, null, null);

            // Act and Assert
            mockMvc.perform(in(tenant, MockMvcRequestBuilders.get("/devices")
                                    .param("lastCheckInFrom", from.toString())
                                    .param("lastCheckInTo", to.toString())
                                    .param("sortBy", "lastCheckInAt")
                                    .param("sortDirection", "desc"),
                            jwtOf(tenant.admin().getUser()), null))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data[*].id", contains(later.getId().toString(),
                            atFrom.getId().toString())));
        }

        /**
         * Purpose:
         * The search matches part of the serial number with case ignored, and its wildcards match only
         * themselves.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-20
         * @updated 2026-12-20
         */
        @Test
        @DisplayName("Search matches part of the serial, case ignored, and a wildcard only itself")
        void search_matchesSerialPartWithoutWildcards() throws Exception {
            // Arrange
            Tenant tenant = newTenant();
            String suffix = uniqueSuffix().toUpperCase();
            Device match = aDevice(tenant, "C02X" + suffix, "15.2", DeviceStatus.ENROLLED, null, null);
            aDevice(tenant, "C02Y" + suffix, "15.2", DeviceStatus.ENROLLED, null, null);

            // Act and Assert: part of the serial in lower case finds the one Mac.
            mockMvc.perform(in(tenant, MockMvcRequestBuilders.get("/devices").param("search", "c02x"),
                            jwtOf(tenant.admin().getUser()), null))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data[*].id", contains(match.getId().toString())));

            // Act and Assert: an underscore is no wildcard, so it matches nothing.
            mockMvc.perform(in(tenant, MockMvcRequestBuilders.get("/devices").param("search", "C02_"),
                            jwtOf(tenant.admin().getUser()), null))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.pagination.totalElements").value(0));
        }

        /**
         * Purpose:
         * A member who is not an admin is refused.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-20
         * @updated 2026-12-20
         */
        @Test
        @DisplayName("A member who is not an admin is refused")
        void member_isForbidden() throws Exception {
            // Arrange
            Tenant tenant = newTenant();

            // Act and Assert
            mockMvc.perform(in(tenant, MockMvcRequestBuilders.get("/devices"), jwtOf(tenant.member().getUser()),
                            null))
                    .andExpect(status().isForbidden());
        }
    }
}
