package com.korur.oba.shrine.device.repository.integration;

// 1. Framework-level
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.PageRequest;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.support.TransactionTemplate;

// 2. Third-party
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

// 3. Java SDK
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.shrine.device.entity.Device;
import com.korur.oba.shrine.device.repository.DeviceRepository;
import com.korur.oba.shrine.organization.entity.Organization;
import com.korur.oba.support.ObaIntegrationTest;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Purpose:
 * Runs the Apple Business reads of the device table against the Flyway-migrated PostgreSQL schema.
 *
 * Bigger picture:
 * The sync relies on the database for which Macs wait for the profile, in which order, and on the
 * soft-delete and organization rules of the locked serial lookup; a mock cannot show either. Each test
 * makes its own organizations and serial numbers.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-20
 * @updated 2026-12-20
 */
class DeviceAbmRepositoryIT extends ObaIntegrationTest {

    private static final String PROFILE_UUID = "profile-of-the-connection";
    private static final Instant ASSIGNED_AT = Instant.parse("2026-12-01T10:00:00Z");

    @Autowired
    private DeviceRepository deviceRepository;

    @Autowired
    private PlatformTransactionManager transactionManager;

    private Organization organization;
    private Organization otherOrganization;

    /**
     * Purpose:
     * Makes two organizations of their own for each test.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     */
    @BeforeEach
    void setUp() {
        organization = createOrganization();
        otherOrganization = createOrganization();
    }

    /**
     * Purpose:
     * Stores a Mac of the organization that Apple Business lists, with the given profile and error.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param owningOrganization the organization
     * @param profileUuid        the profile Apple reports, or null
     * @param profileError       the error of the last assignment, or null
     * @return the stored device
     */
    private Device aListedDevice(Organization owningOrganization, String profileUuid, String profileError) {
        return deviceRepository.saveAndFlush(Device.builder()
                .organizationId(owningOrganization.getId())
                .serialNumber("C02" + uniqueSuffix().toUpperCase())
                .abmAssignedAt(ASSIGNED_AT)
                .abmProfileUuid(profileUuid)
                .abmProfileError(profileError)
                .build());
    }

    /**
     * Purpose:
     * Which Macs wait for the enrollment profile, and in which order.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     */
    @Nested
    @DisplayName("Listing the Macs awaiting the enrollment profile")
    class FindSerialNumbersAwaitingProfile {

        /**
         * Purpose:
         * Only listed Macs of the organization without the profile wait.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-20
         * @updated 2026-12-20
         */
        @Test
        @DisplayName("Only listed Macs of the organization without the profile wait")
        void onlyListedMacsWithoutTheProfile_wait() {
            // Arrange: one Mac of each kind.
            Device withoutProfile = aListedDevice(organization, null, null);
            Device withOtherProfile = aListedDevice(organization, "another-profile", null);
            aListedDevice(organization, PROFILE_UUID, null);
            Device removed = aListedDevice(organization, null, null);
            removed.setAbmRemovedAt(ASSIGNED_AT.plusSeconds(60));
            deviceRepository.saveAndFlush(removed);
            deviceRepository.saveAndFlush(Device.builder().organizationId(organization.getId())
                    .serialNumber("C02" + uniqueSuffix().toUpperCase()).build());
            aListedDevice(otherOrganization, null, null);

            // Act: list the waiting Macs.
            List<String> waiting = deviceRepository.findSerialNumbersAwaitingProfile(organization.getId(),
                    PROFILE_UUID, PageRequest.of(0, 10));

            // Assert: the Mac without a profile and the one with another profile, nothing else.
            assertEquals(List.of(withoutProfile.getSerialNumber(), withOtherProfile.getSerialNumber()), waiting);
        }

        /**
         * Purpose:
         * A Mac whose assignment failed comes after the Macs that never failed, and the limit holds.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-20
         * @updated 2026-12-20
         */
        @Test
        @DisplayName("A failed Mac comes after the Macs that never failed, and the limit holds")
        void failedMac_comesLast() {
            // Arrange: a failed Mac stored first, then two fresh ones.
            aListedDevice(organization, null, "APL_UPS_008");
            Device firstFresh = aListedDevice(organization, null, null);
            Device secondFresh = aListedDevice(organization, null, null);

            // Act: list two, before a profile is defined.
            List<String> waiting = deviceRepository.findSerialNumbersAwaitingProfile(organization.getId(), "",
                    PageRequest.of(0, 2));

            // Assert: the fresh ones in the order they were stored.
            assertEquals(List.of(firstFresh.getSerialNumber(), secondFresh.getSerialNumber()), waiting);
        }
    }

    /**
     * Purpose:
     * Which Macs a completed full read did not name.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     */
    @Nested
    @DisplayName("Listing the Macs not listed since a full read started")
    class FindSerialNumbersNotListedSince {

        /**
         * Purpose:
         * Only the organization's assigned, not removed, live Macs not listed since the start are named.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-20
         * @updated 2026-12-20
         */
        @Test
        @DisplayName("Only the organization's assigned Macs not listed since the start are named")
        void onlyUnlistedMacsOfTheOrganization_areNamed() {
            // Arrange: Macs listed before and after the start, never listed, removed, deleted, never assigned,
            // and one of another organization.
            Instant startedAt = ASSIGNED_AT.plusSeconds(3600);
            Device listedBefore = aListedDevice(organization, null, null);
            listedBefore.setAbmListedAt(startedAt.minusSeconds(1));
            deviceRepository.saveAndFlush(listedBefore);
            Device neverListed = aListedDevice(organization, null, null);
            Device listedAfter = aListedDevice(organization, null, null);
            listedAfter.setAbmListedAt(startedAt);
            deviceRepository.saveAndFlush(listedAfter);
            Device removed = aListedDevice(organization, null, null);
            removed.setAbmRemovedAt(ASSIGNED_AT.plusSeconds(60));
            deviceRepository.saveAndFlush(removed);
            Device deleted = aListedDevice(organization, null, null);
            deviceRepository.delete(deleted);
            deviceRepository.flush();
            deviceRepository.saveAndFlush(Device.builder().organizationId(organization.getId())
                    .serialNumber("C02" + uniqueSuffix().toUpperCase()).build());
            aListedDevice(otherOrganization, null, null);

            // Act: list the Macs not named since the start.
            List<String> notListed = deviceRepository.findSerialNumbersNotListedSince(organization.getId(),
                    startedAt);

            // Assert: the one listed before the start and the one never listed, oldest first.
            assertEquals(List.of(listedBefore.getSerialNumber(), neverListed.getSerialNumber()), notListed);
        }
    }

    /**
     * Purpose:
     * Locking the live device of an organization by its serial number.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     */
    @Nested
    @DisplayName("Locking a device by its serial number")
    class FindByOrganizationIdAndSerialNumberForUpdate {

        /**
         * Purpose:
         * The lock finds the organization's live device, never another organization's or a deleted one.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-20
         * @updated 2026-12-20
         */
        @Test
        @DisplayName("The lock finds the organization's live device, not another's and not a deleted one")
        void liveDeviceOfTheOrganization_isLocked() {
            // Arrange: a live device and a deleted one; the lock needs a transaction.
            Device live = aListedDevice(organization, null, null);
            Device deleted = aListedDevice(organization, null, null);
            deviceRepository.delete(deleted);
            deviceRepository.flush();
            TransactionTemplate transaction = new TransactionTemplate(transactionManager);

            // Act: lock each by serial, the live one also from another organization.
            Optional<Device> own = transaction.execute((TransactionStatus status) ->
                    deviceRepository.findByOrganizationIdAndSerialNumberForUpdate(organization.getId(),
                            live.getSerialNumber()));
            Optional<Device> other = transaction.execute((TransactionStatus status) ->
                    deviceRepository.findByOrganizationIdAndSerialNumberForUpdate(otherOrganization.getId(),
                            live.getSerialNumber()));
            Optional<Device> gone = transaction.execute((TransactionStatus status) ->
                    deviceRepository.findByOrganizationIdAndSerialNumberForUpdate(organization.getId(),
                            deleted.getSerialNumber()));

            // Assert: only the live device of the organization, with its Apple Business columns.
            assertEquals(live.getId(), own.orElseThrow().getId());
            assertEquals(ASSIGNED_AT, own.orElseThrow().getAbmAssignedAt());
            assertNull(own.orElseThrow().getAbmRemovedAt());
            assertTrue(other.isEmpty());
            assertTrue(gone.isEmpty());
        }
    }
}
