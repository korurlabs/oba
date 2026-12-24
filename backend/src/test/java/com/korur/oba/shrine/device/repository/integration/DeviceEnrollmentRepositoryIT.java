package com.korur.oba.shrine.device.repository.integration;

// 1. Framework-level
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

// 2. Third-party
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

// 3. Java SDK
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.shrine.device.entity.Device;
import com.korur.oba.shrine.device.entity.DeviceEnrollment;
import com.korur.oba.shrine.device.enums.DeviceDeactivationReason;
import com.korur.oba.shrine.device.enums.DeviceEnrollmentStatus;
import com.korur.oba.shrine.device.repository.DeviceEnrollmentRepository;
import com.korur.oba.shrine.device.repository.DeviceRepository;
import com.korur.oba.shrine.organization.entity.Organization;
import com.korur.oba.support.ObaIntegrationTest;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Purpose:
 * Runs the device enrollment table and its repository against the Flyway-migrated PostgreSQL schema.
 *
 * Bigger picture:
 * What these tests protect lives in the database, not in Java: the partial unique index that allows
 * one ACTIVE enrollment per device, the composite foreign keys that keep an enrollment and the one it
 * renews on the same device and organization, the global uniqueness of the certificate fingerprint,
 * the check that ties the deactivation fields to INACTIVE and the cascade from the organization. A mock
 * cannot show any of them. Each test makes its own organizations, devices and fingerprints, so a
 * database shared with other tests is not disturbed.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-20
 * @updated 2026-12-20
 */
class DeviceEnrollmentRepositoryIT extends ObaIntegrationTest {

    private static final String ACTIVE_UNIQUE_INDEX = "device_enrollments_device_id_active_uk";
    private static final String DEVICE_FOREIGN_KEY = "device_enrollments_device_id_organization_id_fk";
    private static final String FINGERPRINT_UNIQUE = "device_enrollments_identity_certificate_sha256_uk";
    private static final String RENEWAL_FOREIGN_KEY = "device_enrollments_renews_enrollment_id_fk";
    private static final String INACTIVE_CHECK = "device_enrollments_inactive_ck";
    private static final Instant DEACTIVATED_AT = Instant.parse("2026-12-20T08:00:00Z");

    @Autowired
    private DeviceRepository deviceRepository;

    @Autowired
    private DeviceEnrollmentRepository deviceEnrollmentRepository;

    @Autowired
    private PlatformTransactionManager transactionManager;

    private Organization organization;
    private Organization otherOrganization;
    private Device device;

    /**
     * Purpose:
     * Makes two organizations of their own and a managed Mac of the first for each test.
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
        device = saveDevice(organization);
    }

    /**
     * Purpose:
     * A new saved device of the organization with a serial no other test uses.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param owningOrganization the organization that manages the Mac
     * @return the saved device
     */
    private Device saveDevice(Organization owningOrganization) {
        return deviceRepository.saveAndFlush(Device.builder()
                .organizationId(owningOrganization.getId())
                .serialNumber("C02" + uniqueSuffix().toUpperCase())
                .build());
    }

    /**
     * Purpose:
     * A SHA-256 fingerprint no other test uses, as 64 lowercase hex characters.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     * @return a fresh fingerprint
     */
    private static String aFingerprint() {
        return UUID.randomUUID().toString().replace("-", "") + UUID.randomUUID().toString().replace("-", "");
    }

    /**
     * Purpose:
     * A new PENDING enrollment of the device in the organization, as certificate issuance writes it.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param owningOrganization the organization the enrollment is written for
     * @param enrolledDevice     the device the enrollment names
     * @return the unsaved enrollment
     */
    private static DeviceEnrollment anEnrollment(Organization owningOrganization, Device enrolledDevice) {
        return DeviceEnrollment.builder()
                .organizationId(owningOrganization.getId())
                .deviceId(enrolledDevice.getId())
                .identityCertificateSha256(aFingerprint())
                .identityCertificateNotAfter(Instant.parse("2027-12-20T00:00:00Z"))
                .attestedSerialNumber(enrolledDevice.getSerialNumber())
                .attestedUdid(UUID.randomUUID().toString().toUpperCase())
                .build();
    }

    /**
     * Purpose:
     * A new ACTIVE enrollment of the device, as it stands after its first TokenUpdate.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param owningOrganization the organization the enrollment is written for
     * @param enrolledDevice     the device the enrollment names
     * @return the unsaved enrollment
     */
    private static DeviceEnrollment anActiveEnrollment(Organization owningOrganization, Device enrolledDevice) {
        DeviceEnrollment enrollment = anEnrollment(owningOrganization, enrolledDevice);
        enrollment.setStatus(DeviceEnrollmentStatus.ACTIVE);
        enrollment.setEnrolledAt(DEACTIVATED_AT.minusSeconds(3600));
        return enrollment;
    }

    /**
     * Purpose:
     * A new INACTIVE enrollment of the device, ended because a newer one replaced it.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param owningOrganization the organization the enrollment is written for
     * @param enrolledDevice     the device the enrollment names
     * @return the unsaved enrollment
     */
    private static DeviceEnrollment anInactiveEnrollment(Organization owningOrganization, Device enrolledDevice) {
        DeviceEnrollment enrollment = anEnrollment(owningOrganization, enrolledDevice);
        enrollment.setStatus(DeviceEnrollmentStatus.INACTIVE);
        enrollment.setDeactivatedAt(DEACTIVATED_AT);
        enrollment.setDeactivationReason(DeviceDeactivationReason.REPLACED);
        return enrollment;
    }

    /**
     * Purpose:
     * The message of the database error that refused a write.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param refusal the exception the write raised
     * @return the message of its root cause, which names the constraint
     */
    private static String refusalReason(DataIntegrityViolationException refusal) {
        return refusal.getMostSpecificCause().getMessage();
    }

    /**
     * Purpose:
     * Saving an enrollment, where the database rules on status, device, fingerprint and renewal hold.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     */
    @Nested
    @DisplayName("Saving an enrollment")
    class SaveAndFlush {

        /**
         * Purpose:
         * A device has at most one ACTIVE enrollment, the one its commands go to.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-20
         * @updated 2026-12-20
         */
        @Test
        @DisplayName("A second ACTIVE enrollment of one device is refused")
        void secondActiveEnrollment_isRefused() {
            // Arrange
            // The Mac is managed under an ACTIVE enrollment.
            deviceEnrollmentRepository.saveAndFlush(anActiveEnrollment(organization, device));

            // Act: a second ACTIVE enrollment of the same device is saved.
            DataIntegrityViolationException refusal = assertThrows(DataIntegrityViolationException.class,
                    () -> deviceEnrollmentRepository.saveAndFlush(anActiveEnrollment(organization, device)));

            // Assert: the partial unique index on ACTIVE refused it.
            assertTrue(refusalReason(refusal).contains(ACTIVE_UNIQUE_INDEX));
        }

        /**
         * Purpose:
         * The ended enrollments of a device stay as its history beside the ACTIVE one.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-20
         * @updated 2026-12-20
         */
        @Test
        @DisplayName("Several INACTIVE enrollments and one ACTIVE enrollment of one device coexist")
        void inactiveEnrollmentsBesideOneActive_areKept() {
            // Arrange
            // The Mac was enrolled twice before.
            deviceEnrollmentRepository.saveAndFlush(anInactiveEnrollment(organization, device));
            deviceEnrollmentRepository.saveAndFlush(anInactiveEnrollment(organization, device));

            // Act: its current enrollment is saved ACTIVE.
            deviceEnrollmentRepository.saveAndFlush(anActiveEnrollment(organization, device));

            // Assert: all three rows exist, one of them ACTIVE.
            assertEquals(3L, count("SELECT count(*) FROM shrine.device_enrollments WHERE device_id = ?",
                    device.getId()));
            assertEquals(1L, count("SELECT count(*) FROM shrine.device_enrollments WHERE device_id = ? "
                    + "AND status = 'ACTIVE'", device.getId()));
        }

        /**
         * Purpose:
         * An enrollment can never name a device of another organization.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-20
         * @updated 2026-12-20
         */
        @Test
        @DisplayName("An enrollment naming a device of another organization is refused")
        void deviceOfOtherOrganization_isRefused() {
            // Arrange
            // Another organization writes an enrollment that names this organization's device.
            DeviceEnrollment enrollment = anEnrollment(otherOrganization, device);

            // Act: the enrollment is saved.
            DataIntegrityViolationException refusal = assertThrows(DataIntegrityViolationException.class,
                    () -> deviceEnrollmentRepository.saveAndFlush(enrollment));

            // Assert: the composite device foreign key refused it.
            assertTrue(refusalReason(refusal).contains(DEVICE_FOREIGN_KEY));
        }

        /**
         * Purpose:
         * A certificate fingerprint selects one enrollment before the organization is known, so it is
         * unique across all organizations.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-20
         * @updated 2026-12-20
         */
        @Test
        @DisplayName("The same certificate fingerprint in two organizations is refused")
        void sameFingerprintInTwoOrganizations_isRefused() {
            // Arrange
            // The organization's Mac holds a certificate; another organization manages a Mac too.
            DeviceEnrollment saved = deviceEnrollmentRepository.saveAndFlush(anEnrollment(organization, device));
            DeviceEnrollment other = anEnrollment(otherOrganization, saveDevice(otherOrganization));
            other.setIdentityCertificateSha256(saved.getIdentityCertificateSha256());

            // Act: the other organization saves an enrollment with the same fingerprint.
            DataIntegrityViolationException refusal = assertThrows(DataIntegrityViolationException.class,
                    () -> deviceEnrollmentRepository.saveAndFlush(other));

            // Assert: the fingerprint unique constraint refused it.
            assertTrue(refusalReason(refusal).contains(FINGERPRINT_UNIQUE));
        }

        /**
         * Purpose:
         * A renewal points at the enrollment of the same device it renews.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-20
         * @updated 2026-12-20
         */
        @Test
        @DisplayName("A renewal may point at an enrollment of the same device")
        void renewalOfSameDevice_isStored() {
            // Arrange
            // The Mac is managed under an ACTIVE enrollment whose certificate is renewed.
            DeviceEnrollment renewed = deviceEnrollmentRepository.saveAndFlush(anActiveEnrollment(organization, device));
            DeviceEnrollment renewal = anEnrollment(organization, device);
            renewal.setRenewsEnrollmentId(renewed.getId());

            // Act: the PENDING renewal is saved.
            DeviceEnrollment saved = deviceEnrollmentRepository.saveAndFlush(renewal);

            // Assert: the renewal is read back pointing at the renewed enrollment.
            DeviceEnrollment found = deviceEnrollmentRepository
                    .findByIdAndOrganizationId(saved.getId(), organization.getId()).orElseThrow();
            assertEquals(renewed.getId(), found.getRenewsEnrollmentId());
        }

        /**
         * Purpose:
         * A renewal can never point at an enrollment of another device of the organization.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-20
         * @updated 2026-12-20
         */
        @Test
        @DisplayName("A renewal pointing at an enrollment of another device is refused")
        void renewalOfOtherDevice_isRefused() {
            // Arrange
            // Another Mac of the organization has an ACTIVE enrollment; a renewal of this Mac names it.
            DeviceEnrollment ofOtherDevice = deviceEnrollmentRepository
                    .saveAndFlush(anActiveEnrollment(organization, saveDevice(organization)));
            DeviceEnrollment renewal = anEnrollment(organization, device);
            renewal.setRenewsEnrollmentId(ofOtherDevice.getId());

            // Act: the renewal is saved.
            DataIntegrityViolationException refusal = assertThrows(DataIntegrityViolationException.class,
                    () -> deviceEnrollmentRepository.saveAndFlush(renewal));

            // Assert: the composite renewal foreign key refused it.
            assertTrue(refusalReason(refusal).contains(RENEWAL_FOREIGN_KEY));
        }

        /**
         * Purpose:
         * A renewal can never point at an enrollment of another organization.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-20
         * @updated 2026-12-20
         */
        @Test
        @DisplayName("A renewal pointing at an enrollment of another organization is refused")
        void renewalOfOtherOrganization_isRefused() {
            // Arrange
            // This organization's Mac has an ACTIVE enrollment; a renewal in another organization names it.
            DeviceEnrollment renewed = deviceEnrollmentRepository.saveAndFlush(anActiveEnrollment(organization, device));
            DeviceEnrollment renewal = anEnrollment(otherOrganization, saveDevice(otherOrganization));
            renewal.setRenewsEnrollmentId(renewed.getId());

            // Act: the renewal is saved.
            DataIntegrityViolationException refusal = assertThrows(DataIntegrityViolationException.class,
                    () -> deviceEnrollmentRepository.saveAndFlush(renewal));

            // Assert: the composite renewal foreign key refused it.
            assertTrue(refusalReason(refusal).contains(RENEWAL_FOREIGN_KEY));
        }

        /**
         * Purpose:
         * An INACTIVE enrollment always says when and why it ended.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-20
         * @updated 2026-12-20
         */
        @Test
        @DisplayName("An INACTIVE enrollment without its deactivation reason is refused")
        void inactiveWithoutReason_isRefused() {
            // Arrange
            // An enrollment is ended with a time and no reason.
            DeviceEnrollment enrollment = anInactiveEnrollment(organization, device);
            enrollment.setDeactivationReason(null);

            // Act: the enrollment is saved.
            DataIntegrityViolationException refusal = assertThrows(DataIntegrityViolationException.class,
                    () -> deviceEnrollmentRepository.saveAndFlush(enrollment));

            // Assert: the INACTIVE check refused it.
            assertTrue(refusalReason(refusal).contains(INACTIVE_CHECK));
        }

        /**
         * Purpose:
         * An enrollment that has not ended carries no deactivation time or reason.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-20
         * @updated 2026-12-20
         */
        @Test
        @DisplayName("An ACTIVE enrollment with a deactivation time and reason is refused")
        void activeWithDeactivation_isRefused() {
            // Arrange
            // An ACTIVE enrollment carries the fields of an ended one.
            DeviceEnrollment enrollment = anActiveEnrollment(organization, device);
            enrollment.setDeactivatedAt(DEACTIVATED_AT);
            enrollment.setDeactivationReason(DeviceDeactivationReason.FORCED);

            // Act: the enrollment is saved.
            DataIntegrityViolationException refusal = assertThrows(DataIntegrityViolationException.class,
                    () -> deviceEnrollmentRepository.saveAndFlush(enrollment));

            // Assert: the INACTIVE check refused it.
            assertTrue(refusalReason(refusal).contains(INACTIVE_CHECK));
        }

        /**
         * Purpose:
         * The status and deactivation reason are stored as values of their native enums.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-20
         * @updated 2026-12-20
         */
        @Test
        @DisplayName("The status and reason round-trip through the PostgreSQL enums")
        void inactiveEnrollment_isStoredInTheNativeEnums() {
            // Arrange
            // An enrollment ended because a newer one replaced it.
            DeviceEnrollment enrollment = anInactiveEnrollment(organization, device);

            // Act: the enrollment is saved.
            DeviceEnrollment saved = deviceEnrollmentRepository.saveAndFlush(enrollment);

            // Assert: the columns hold INACTIVE and REPLACED.
            assertEquals("INACTIVE/REPLACED", jdbcTemplate.queryForObject(
                    "SELECT status::text || '/' || deactivation_reason::text FROM shrine.device_enrollments "
                            + "WHERE id = ?", String.class, saved.getId()));
        }

        /**
         * Purpose:
         * An enrollment that a check-out voids before it was ever promoted is written INACTIVE with the
         * VOIDED reason and its time.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-20
         * @updated 2026-12-21
         */
        @Test
        @DisplayName("An INACTIVE enrollment with the VOIDED reason is written")
        void voidedEnrollment_isWritten() {
            // Arrange
            // An AUTHENTICATED enrollment that a check-out ends before promotion.
            DeviceEnrollment authenticated = anEnrollment(organization, device);
            authenticated.setStatus(DeviceEnrollmentStatus.AUTHENTICATED);
            DeviceEnrollment saved = deviceEnrollmentRepository.saveAndFlush(authenticated);
            saved.setStatus(DeviceEnrollmentStatus.INACTIVE);
            saved.setDeactivationReason(DeviceDeactivationReason.VOIDED);
            saved.setDeactivatedAt(DEACTIVATED_AT);

            // Act: the voided row is written.
            deviceEnrollmentRepository.saveAndFlush(saved);

            // Assert: the row holds the VOIDED reason.
            assertEquals(DeviceDeactivationReason.VOIDED,
                    deviceEnrollmentRepository.findById(saved.getId()).orElseThrow().getDeactivationReason());
        }
    }

    /**
     * Purpose:
     * Finding an enrollment of the organization by its ID.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     */
    @Nested
    @DisplayName("Finding an enrollment of the organization")
    class FindByIdAndOrganizationId {

        /**
         * Purpose:
         * An enrollment of another organization reads as missing.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-20
         * @updated 2026-12-20
         */
        @Test
        @DisplayName("An enrollment of another organization is not found")
        void enrollmentOfOtherOrganization_isNotFound() {
            // Arrange
            // The organization's Mac has an enrollment.
            DeviceEnrollment enrollment = deviceEnrollmentRepository.saveAndFlush(anEnrollment(organization, device));

            // Act: another organization looks it up by its ID.
            Optional<DeviceEnrollment> found = deviceEnrollmentRepository
                    .findByIdAndOrganizationId(enrollment.getId(), otherOrganization.getId());

            // Assert: nothing is found.
            assertTrue(found.isEmpty());
        }
    }

    /**
     * Purpose:
     * Finding the enrollment of a certificate by its fingerprint.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     */
    @Nested
    @DisplayName("Finding an enrollment by certificate fingerprint")
    class FindByIdentityCertificateSha256 {

        /**
         * Purpose:
         * The fingerprint of an issued certificate finds its enrollment.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-20
         * @updated 2026-12-20
         */
        @Test
        @DisplayName("An issued certificate finds its enrollment")
        void issuedCertificate_findsItsEnrollment() {
            // Arrange
            // A certificate was issued to the organization's Mac.
            DeviceEnrollment enrollment = deviceEnrollmentRepository.saveAndFlush(anEnrollment(organization, device));

            // Act: the enrollment is looked up by the certificate fingerprint.
            Optional<DeviceEnrollment> found = deviceEnrollmentRepository
                    .findByIdentityCertificateSha256(enrollment.getIdentityCertificateSha256());

            // Assert: the enrollment and its device are found.
            assertEquals(enrollment.getId(), found.orElseThrow().getId());
            assertEquals(device.getId(), found.orElseThrow().getDeviceId());
        }

        /**
         * Purpose:
         * A certificate never issued to a Mac finds nothing.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-20
         * @updated 2026-12-20
         */
        @Test
        @DisplayName("A certificate with no enrollment finds nothing")
        void unknownCertificate_findsNothing() {
            // Arrange
            // A fingerprint no enrollment has.
            String fingerprint = aFingerprint();

            // Act: the enrollment is looked up by it.
            Optional<DeviceEnrollment> found = deviceEnrollmentRepository.findByIdentityCertificateSha256(fingerprint);

            // Assert: nothing is found.
            assertTrue(found.isEmpty());
        }
    }

    /**
     * Purpose:
     * Finding the enrollment of a device with a status, the ACTIVE one.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     */
    @Nested
    @DisplayName("Finding the ACTIVE enrollment of a device")
    class FindByDeviceIdAndOrganizationIdAndStatus {

        /**
         * Purpose:
         * The ACTIVE enrollment is found beside the device's ended ones.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-20
         * @updated 2026-12-20
         */
        @Test
        @DisplayName("The ACTIVE enrollment is found among ended ones")
        void activeEnrollment_isFoundAmongInactive() {
            // Arrange
            // The Mac has an ended enrollment and an ACTIVE one.
            deviceEnrollmentRepository.saveAndFlush(anInactiveEnrollment(organization, device));
            DeviceEnrollment active = deviceEnrollmentRepository.saveAndFlush(anActiveEnrollment(organization, device));

            // Act: the ACTIVE enrollment of the device is looked up.
            Optional<DeviceEnrollment> found = deviceEnrollmentRepository.findByDeviceIdAndOrganizationIdAndStatus(
                    device.getId(), organization.getId(), DeviceEnrollmentStatus.ACTIVE);

            // Assert: the ACTIVE enrollment is found.
            assertEquals(active.getId(), found.orElseThrow().getId());
        }

        /**
         * Purpose:
         * Another organization does not find the ACTIVE enrollment of this organization's device.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-20
         * @updated 2026-12-20
         */
        @Test
        @DisplayName("The ACTIVE enrollment is not found for another organization")
        void activeEnrollmentForOtherOrganization_isNotFound() {
            // Arrange
            // The organization's Mac has an ACTIVE enrollment.
            deviceEnrollmentRepository.saveAndFlush(anActiveEnrollment(organization, device));

            // Act: another organization looks up the ACTIVE enrollment of the device.
            Optional<DeviceEnrollment> found = deviceEnrollmentRepository.findByDeviceIdAndOrganizationIdAndStatus(
                    device.getId(), otherOrganization.getId(), DeviceEnrollmentStatus.ACTIVE);

            // Assert: nothing is found.
            assertTrue(found.isEmpty());
        }
    }

    @Nested
    @DisplayName("Listing an organization's ACTIVE enrollments in device order")
    class FindByOrganizationIdAndStatusOrderByDeviceIdAsc {

        @Test
        @DisplayName("Lists only the organization's ACTIVE enrollments, by device id ascending")
        void activeEnrollments_comeBackInDeviceOrder() {
            // Arrange: three Macs of the organization, one of them retired, and an ACTIVE Mac of another one.
            Device second = saveDevice(organization);
            Device third = saveDevice(organization);
            DeviceEnrollment firstActive = deviceEnrollmentRepository.saveAndFlush(
                    anActiveEnrollment(organization, device));
            DeviceEnrollment secondActive = deviceEnrollmentRepository.saveAndFlush(
                    anActiveEnrollment(organization, second));
            deviceEnrollmentRepository.saveAndFlush(anInactiveEnrollment(organization, third));
            deviceEnrollmentRepository.saveAndFlush(anActiveEnrollment(otherOrganization,
                    saveDevice(otherOrganization)));

            // Act
            List<DeviceEnrollment> found = deviceEnrollmentRepository.findByOrganizationIdAndStatusOrderByDeviceIdAsc(
                    organization.getId(), DeviceEnrollmentStatus.ACTIVE);

            // Assert: the two ACTIVE enrollments, ordered by their device ids. PostgreSQL orders a uuid by its
            // bytes, which is the order of its lowercase text, not of UUID.compareTo.
            List<UUID> expected = List.of(firstActive.getId(), secondActive.getId());
            if (second.getId().toString().compareTo(device.getId().toString()) < 0) {
                expected = List.of(secondActive.getId(), firstActive.getId());
            }
            List<UUID> foundIds = new ArrayList<>();
            for (DeviceEnrollment enrollment : found) {
                foundIds.add(enrollment.getId());
            }
            assertEquals(expected, foundIds);
        }
    }

    /**
     * Purpose:
     * Telling whether an organization still has an enrollment in one of the open statuses, the check
     * before its Apple connection may be deleted.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     */
    @Nested
    @DisplayName("Telling whether the organization has an open enrollment")
    class ExistsByOrganizationIdAndStatusIn {

        // The statuses in which a Mac still depends on the organization's Apple connection.
        private final List<DeviceEnrollmentStatus> openStatuses = List.of(DeviceEnrollmentStatus.PENDING,
                DeviceEnrollmentStatus.AUTHENTICATED, DeviceEnrollmentStatus.ACTIVE);

        @Test
        @DisplayName("A PENDING enrollment counts as open")
        void pendingEnrollment_isFound() {
            // Arrange: the Mac has a certificate issued but not yet used.
            deviceEnrollmentRepository.saveAndFlush(anEnrollment(organization, device));

            // Act: the organization is checked for an open enrollment.
            boolean found = deviceEnrollmentRepository.existsByOrganizationIdAndStatusIn(organization.getId(),
                    openStatuses);

            // Assert: the PENDING enrollment counts.
            assertTrue(found);
        }

        @Test
        @DisplayName("An ACTIVE enrollment counts as open")
        void activeEnrollment_isFound() {
            // Arrange: the Mac is managed.
            deviceEnrollmentRepository.saveAndFlush(anActiveEnrollment(organization, device));

            // Act: the organization is checked for an open enrollment.
            boolean found = deviceEnrollmentRepository.existsByOrganizationIdAndStatusIn(organization.getId(),
                    openStatuses);

            // Assert: the ACTIVE enrollment counts.
            assertTrue(found);
        }

        @Test
        @DisplayName("Only INACTIVE enrollments do not count")
        void onlyInactiveEnrollments_areNotFound() {
            // Arrange: the Mac's only enrollment has ended.
            deviceEnrollmentRepository.saveAndFlush(anInactiveEnrollment(organization, device));

            // Act: the organization is checked for an open enrollment.
            boolean found = deviceEnrollmentRepository.existsByOrganizationIdAndStatusIn(organization.getId(),
                    openStatuses);

            // Assert: nothing open is found.
            assertFalse(found);
        }

        @Test
        @DisplayName("An ACTIVE enrollment of another organization does not count")
        void activeEnrollmentOfOtherOrganization_isNotFound() {
            // Arrange: only the first organization's Mac is managed.
            deviceEnrollmentRepository.saveAndFlush(anActiveEnrollment(organization, device));

            // Act: the other organization is checked for an open enrollment.
            boolean found = deviceEnrollmentRepository.existsByOrganizationIdAndStatusIn(otherOrganization.getId(),
                    openStatuses);

            // Assert: the other organization has none.
            assertFalse(found);
        }
    }

    /**
     * Purpose:
     * Clearing the push token Apple refused, only while the enrollment still holds it.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     */
    @Nested
    @DisplayName("Clearing a refused push token")
    class ClearPushToken {

        /**
         * Purpose:
         * Saves an ACTIVE enrollment of the Mac holding the token, then runs the conditional clear in a
         * transaction of its own, as the outbox handler does.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-20
         * @updated 2026-12-20
         * @param storedToken     the token the enrollment holds
         * @param refusedToken    the token Apple refused
         * @param requestingOrgId the organization the clear is asked for
         * @return the enrollment id and the number of rows cleared
         */
        private Object[] clearAfterStoring(String storedToken, String refusedToken, UUID requestingOrgId) {
            DeviceEnrollment enrollment = anActiveEnrollment(organization, device);
            enrollment.setPushToken(storedToken);
            enrollment.setPushMagic("magic-of-the-mac");
            DeviceEnrollment saved = deviceEnrollmentRepository.saveAndFlush(enrollment);
            Integer cleared = new TransactionTemplate(transactionManager).execute(status ->
                    deviceEnrollmentRepository.clearPushToken(saved.getId(), requestingOrgId, refusedToken));
            return new Object[]{saved.getId(), cleared};
        }

        /**
         * Purpose:
         * Reads the push token stored for the enrollment.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-20
         * @updated 2026-12-20
         * @param enrollmentId the enrollment
         * @return the stored token, null when cleared
         */
        private String storedToken(Object enrollmentId) {
            return jdbcTemplate.queryForObject("SELECT push_token FROM shrine.device_enrollments WHERE id = ?",
                    String.class, enrollmentId);
        }

        @Test
        @DisplayName("The refused token is cleared while the enrollment still holds it")
        void sameToken_isCleared() {
            // Act
            Object[] result = clearAfterStoring("refused-token", "refused-token", organization.getId());

            // Assert
            assertEquals(1, result[1]);
            assertEquals(null, storedToken(result[0]));
        }

        @Test
        @DisplayName("A newer token stored since the push is kept")
        void newerToken_isKept() {
            // Act: Apple refused the old token, but the Mac already sent a new one.
            Object[] result = clearAfterStoring("newer-token", "refused-token", organization.getId());

            // Assert
            assertEquals(0, result[1]);
            assertEquals("newer-token", storedToken(result[0]));
        }

        @Test
        @DisplayName("Another organization cannot clear the token")
        void otherOrganization_clearsNothing() {
            // Act
            Object[] result = clearAfterStoring("refused-token", "refused-token", otherOrganization.getId());

            // Assert
            assertEquals(0, result[1]);
            assertEquals("refused-token", storedToken(result[0]));
        }
    }

    /**
     * Purpose:
     * Listing the ACTIVE enrollments whose certificate ends in a window while no renewal replaces them.
     *
     * Bigger picture:
     * The query reads every organization, and other tests share the database, so each assertion names
     * the enrollments this test wrote.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     */
    @Nested
    @DisplayName("Listing ACTIVE enrollments that end without a renewal")
    class FindEndingWithoutRenewal {

        private final Instant endsBefore = Instant.parse("2027-01-03T07:15:00Z");
        private final List<DeviceEnrollmentStatus> renewingStatuses =
                List.of(DeviceEnrollmentStatus.PENDING, DeviceEnrollmentStatus.AUTHENTICATED);

        private DeviceEnrollment saveActiveEndingAt(Organization owningOrganization, Instant notAfter) {
            DeviceEnrollment enrollment = anActiveEnrollment(owningOrganization, saveDevice(owningOrganization));
            enrollment.setIdentityCertificateNotAfter(notAfter);
            return deviceEnrollmentRepository.saveAndFlush(enrollment);
        }

        private void saveRenewal(DeviceEnrollment renewed, DeviceEnrollmentStatus status) {
            Device device = deviceRepository.findById(renewed.getDeviceId()).orElseThrow();
            DeviceEnrollment renewal = anEnrollment(organization, device);
            renewal.setRenewsEnrollmentId(renewed.getId());
            if (status == DeviceEnrollmentStatus.INACTIVE) {
                renewal.setStatus(DeviceEnrollmentStatus.INACTIVE);
                renewal.setDeactivatedAt(DEACTIVATED_AT);
                renewal.setDeactivationReason(DeviceDeactivationReason.EXPIRED);
            } else {
                renewal.setStatus(status);
            }
            deviceEnrollmentRepository.saveAndFlush(renewal);
        }

        private List<UUID> listIds(List<DeviceEnrollment> enrollments) {
            List<UUID> ids = new ArrayList<>();
            for (DeviceEnrollment enrollment : enrollments) {
                ids.add(enrollment.getId());
            }
            return ids;
        }

        @Test
        @DisplayName("An ending ACTIVE enrollment with no renewal, or only an ended one, is listed in every organization")
        void endingWithoutLiveRenewal_isListed() {
            // Arrange
            // An ending enrollment with no renewal, one whose renewal expired, and one of another organization.
            DeviceEnrollment unrenewed = saveActiveEndingAt(organization, Instant.parse("2027-01-02T10:00:00Z"));
            DeviceEnrollment expiredRenewal = saveActiveEndingAt(organization, Instant.parse("2027-01-01T10:00:00Z"));
            saveRenewal(expiredRenewal, DeviceEnrollmentStatus.INACTIVE);
            DeviceEnrollment otherTenant = saveActiveEndingAt(otherOrganization, Instant.parse("2027-01-02T11:00:00Z"));

            // Act
            List<DeviceEnrollment> ending = deviceEnrollmentRepository.findEndingWithoutRenewal(
                    DeviceEnrollmentStatus.ACTIVE, renewingStatuses, endsBefore);

            // Assert: all three are listed, the soonest end first.
            List<UUID> listed = listIds(ending);
            assertTrue(listed.containsAll(List.of(unrenewed.getId(), expiredRenewal.getId(), otherTenant.getId())));
            assertTrue(listed.indexOf(expiredRenewal.getId()) < listed.indexOf(unrenewed.getId()));
        }

        @Test
        @DisplayName("A renewal under way, a later end or an enrollment that is not ACTIVE keeps it off the list")
        void renewingLaterOrNotActive_isNotListed() {
            // Arrange
            // Ending enrollments renewed by a PENDING and an AUTHENTICATED row, one ending after the window,
            // and a PENDING enrollment ending in it.
            DeviceEnrollment pendingRenewal = saveActiveEndingAt(organization, Instant.parse("2027-01-02T10:00:00Z"));
            saveRenewal(pendingRenewal, DeviceEnrollmentStatus.PENDING);
            DeviceEnrollment authenticatedRenewal =
                    saveActiveEndingAt(organization, Instant.parse("2027-01-02T10:00:00Z"));
            saveRenewal(authenticatedRenewal, DeviceEnrollmentStatus.AUTHENTICATED);
            DeviceEnrollment later = saveActiveEndingAt(organization, endsBefore);
            DeviceEnrollment pending = anEnrollment(organization, saveDevice(organization));
            pending.setIdentityCertificateNotAfter(Instant.parse("2027-01-02T10:00:00Z"));
            deviceEnrollmentRepository.saveAndFlush(pending);

            // Act
            List<DeviceEnrollment> ending = deviceEnrollmentRepository.findEndingWithoutRenewal(
                    DeviceEnrollmentStatus.ACTIVE, renewingStatuses, endsBefore);

            // Assert: none of them is listed.
            List<UUID> listed = listIds(ending);
            assertFalse(listed.contains(pendingRenewal.getId()));
            assertFalse(listed.contains(authenticatedRenewal.getId()));
            assertFalse(listed.contains(later.getId()));
            assertFalse(listed.contains(pending.getId()));
        }
    }

    /**
     * Purpose:
     * Deleting an organization, the only path that removes enrollment rows.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     */
    @Nested
    @DisplayName("Deleting the organization")
    class OrganizationDeleted {

        /**
         * Purpose:
         * The delete rules never block the deletion of an organization, and its devices and their
         * enrollments, renewals included, go with it.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-20
         * @updated 2026-12-20
         */
        @Test
        @DisplayName("Deleting the organization deletes its enrollments and renewals")
        void organizationDeleted_deletesEnrollments() {
            // Arrange
            // The Mac has an ACTIVE enrollment and a pending renewal of it.
            DeviceEnrollment renewed = deviceEnrollmentRepository.saveAndFlush(anActiveEnrollment(organization, device));
            DeviceEnrollment renewal = anEnrollment(organization, device);
            renewal.setRenewsEnrollmentId(renewed.getId());
            deviceEnrollmentRepository.saveAndFlush(renewal);

            // Act: the organization is deleted.
            jdbcTemplate.update("DELETE FROM shrine.organizations WHERE id = ?", organization.getId());

            // Assert: no enrollment and no device of it is left.
            assertEquals(0L, count("SELECT count(*) FROM shrine.device_enrollments WHERE organization_id = ?",
                    organization.getId()));
            assertEquals(0L, count("SELECT count(*) FROM shrine.devices WHERE organization_id = ?",
                    organization.getId()));
        }
    }

    /**
     * Purpose:
     * Finding the enrollments of a device in a set of statuses, the read a check-out uses to void the
     * enrollments that never became ACTIVE.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-21
     */
    @Nested
    @DisplayName("Finding the enrollments of a device in a set of statuses")
    class FindByDeviceIdAndOrganizationIdAndStatusIn {

        private final List<DeviceEnrollmentStatus> unpromoted =
                List.of(DeviceEnrollmentStatus.PENDING, DeviceEnrollmentStatus.AUTHENTICATED);

        @Test
        @DisplayName("Finds the device's enrollments in the statuses, never an ACTIVE or ended one")
        void enrollmentsInStatuses_areFound() {
            // Arrange
            // The Mac has a PENDING, an AUTHENTICATED, an ACTIVE and an ended enrollment.
            DeviceEnrollment pending = deviceEnrollmentRepository.saveAndFlush(anEnrollment(organization, device));
            DeviceEnrollment authenticated = anEnrollment(organization, device);
            authenticated.setStatus(DeviceEnrollmentStatus.AUTHENTICATED);
            authenticated = deviceEnrollmentRepository.saveAndFlush(authenticated);
            deviceEnrollmentRepository.saveAndFlush(anActiveEnrollment(organization, device));
            deviceEnrollmentRepository.saveAndFlush(anInactiveEnrollment(organization, device));

            // Act: the unpromoted enrollments of the device are looked up.
            List<DeviceEnrollment> found = deviceEnrollmentRepository.findByDeviceIdAndOrganizationIdAndStatusIn(
                    device.getId(), organization.getId(), unpromoted);

            // Assert: exactly the PENDING and the AUTHENTICATED one are found.
            assertEquals(2, found.size());
            List<UUID> foundIds = List.of(found.get(0).getId(), found.get(1).getId());
            assertTrue(foundIds.contains(pending.getId()));
            assertTrue(foundIds.contains(authenticated.getId()));
        }

        @Test
        @DisplayName("Another organization finds none of the device's enrollments")
        void enrollmentsForOtherOrganization_areNotFound() {
            // Arrange
            // The organization's Mac has a PENDING enrollment.
            deviceEnrollmentRepository.saveAndFlush(anEnrollment(organization, device));

            // Act: another organization looks them up.
            List<DeviceEnrollment> found = deviceEnrollmentRepository.findByDeviceIdAndOrganizationIdAndStatusIn(
                    device.getId(), otherOrganization.getId(), unpromoted);

            // Assert: nothing is found.
            assertTrue(found.isEmpty());
        }
    }

    @Nested
    @DisplayName("Counting forced deactivations for the retirement budget")
    class CountByOrganizationIdAndDeactivationReasonAndDeactivatedAtGreaterThanEqual {

        /**
         * Builds an INACTIVE enrollment ended with the reason at the time.
         */
        private DeviceEnrollment anEndedEnrollment(Organization owningOrganization, DeviceDeactivationReason reason,
                Instant deactivatedAt) {
            DeviceEnrollment enrollment = anInactiveEnrollment(owningOrganization, saveDevice(owningOrganization));
            enrollment.setDeactivationReason(reason);
            enrollment.setDeactivatedAt(deactivatedAt);
            return enrollment;
        }

        @Test
        @DisplayName("Only the organization's forced deactivations in the window count")
        void forcedCount_countsOnlyRecentForcedOfTheOrganization() {
            // Arrange: a forced deactivation at the window's start, an older one, a recent voided one, and
            // another organization's recent forced one.
            Instant now = Instant.parse("2026-12-22T12:00:00Z");
            Instant windowStart = now.minusSeconds(3600);
            deviceEnrollmentRepository.saveAndFlush(anEndedEnrollment(organization, DeviceDeactivationReason.FORCED,
                    windowStart));
            deviceEnrollmentRepository.saveAndFlush(anEndedEnrollment(organization, DeviceDeactivationReason.FORCED,
                    windowStart.minusSeconds(1)));
            deviceEnrollmentRepository.saveAndFlush(anEndedEnrollment(organization, DeviceDeactivationReason.VOIDED,
                    now.minusSeconds(60)));
            deviceEnrollmentRepository.saveAndFlush(anEndedEnrollment(otherOrganization,
                    DeviceDeactivationReason.FORCED, now.minusSeconds(60)));

            // Act
            long forced = deviceEnrollmentRepository.countByOrganizationIdAndDeactivationReasonAndDeactivatedAtGreaterThanEqual(
                    organization.getId(), DeviceDeactivationReason.FORCED, windowStart);

            // Assert: only the forced deactivation at the window's start.
            assertEquals(1L, forced);
        }
    }
}
