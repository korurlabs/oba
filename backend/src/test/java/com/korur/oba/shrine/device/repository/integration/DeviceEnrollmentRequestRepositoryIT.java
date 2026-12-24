package com.korur.oba.shrine.device.repository.integration;

// 1. Framework-level
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.transaction.support.TransactionTemplate;

// 2. Third-party
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

// 3. Java SDK
import java.sql.Timestamp;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.shrine.device.entity.Device;
import com.korur.oba.shrine.device.entity.DeviceEnrollment;
import com.korur.oba.shrine.device.entity.DeviceEnrollmentRequest;
import com.korur.oba.shrine.device.repository.DeviceEnrollmentRepository;
import com.korur.oba.shrine.device.repository.DeviceEnrollmentRequestRepository;
import com.korur.oba.shrine.device.repository.DeviceRepository;
import com.korur.oba.shrine.organization.entity.Organization;
import com.korur.oba.support.ObaIntegrationTest;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Purpose:
 * Runs the device enrollment request table and its repository against the Flyway-migrated PostgreSQL
 * schema.
 *
 * Bigger picture:
 * A Mac presents its ClientIdentifier before the organization is known, so the hash of the value must
 * name exactly one request across all organizations. That rule lives in a unique constraint, which a
 * mock cannot show. Each test makes its own organizations and hashes, so a database shared with other
 * tests is not disturbed.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-20
 * @updated 2026-12-20
 */
class DeviceEnrollmentRequestRepositoryIT extends ObaIntegrationTest {

    private static final String CLIENT_IDENTIFIER_UNIQUE = "device_enrollment_requests_client_identifier_sha256_uk";

    @Autowired
    private DeviceEnrollmentRequestRepository deviceEnrollmentRequestRepository;

    @Autowired
    private DeviceRepository deviceRepository;

    @Autowired
    private DeviceEnrollmentRepository deviceEnrollmentRepository;

    @Autowired
    private TransactionTemplate transactionTemplate;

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
     * A SHA-256 hash no other test uses, as 64 lowercase hex characters.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     * @return a fresh hash
     */
    private static String aClientIdentifierHash() {
        return UUID.randomUUID().toString().replace("-", "") + UUID.randomUUID().toString().replace("-", "");
    }

    /**
     * Purpose:
     * A new unused request of the organization for a Mac serial, valid for a day.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param owningOrganization     the organization the Mac enrolls into
     * @param clientIdentifierSha256 the hash of the ClientIdentifier
     * @return the unsaved request
     */
    private static DeviceEnrollmentRequest aRequest(Organization owningOrganization, String clientIdentifierSha256) {
        return DeviceEnrollmentRequest.builder()
                .organizationId(owningOrganization.getId())
                .clientIdentifierSha256(clientIdentifierSha256)
                .serialNumber("C02" + uniqueSuffix().toUpperCase())
                .expiresAt(Instant.parse("2026-12-21T08:00:00Z"))
                .build();
    }

    /**
     * Purpose:
     * Saves a device of the organization with the serial and a PENDING enrollment of it, for a renewal
     * request to name.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param serialNumber the Mac's serial number
     * @return the saved enrollment
     */
    private DeviceEnrollment saveEnrollment(String serialNumber) {
        Device device = deviceRepository.saveAndFlush(Device.builder()
                .organizationId(organization.getId())
                .serialNumber(serialNumber)
                .build());
        return deviceEnrollmentRepository.saveAndFlush(DeviceEnrollment.builder()
                .organizationId(organization.getId())
                .deviceId(device.getId())
                .identityCertificateSha256(aClientIdentifierHash())
                .identityCertificateNotAfter(Instant.parse("2027-12-20T00:00:00Z"))
                .attestedSerialNumber(serialNumber)
                .attestedUdid(UUID.randomUUID().toString().toUpperCase())
                .build());
    }

    /**
     * Purpose:
     * Saving a request, where the uniqueness of the ClientIdentifier hash holds.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     */
    @Nested
    @DisplayName("Saving an enrollment request")
    class SaveAndFlush {

        /**
         * Purpose:
         * A ClientIdentifier hash names one request across all organizations.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-20
         * @updated 2026-12-20
         */
        @Test
        @DisplayName("The same ClientIdentifier hash in two organizations is refused")
        void sameHashInTwoOrganizations_isRefused() {
            // Arrange
            // The organization handed out a ClientIdentifier.
            String hash = aClientIdentifierHash();
            deviceEnrollmentRequestRepository.saveAndFlush(aRequest(organization, hash));

            // Act: another organization saves a request with the same hash.
            DataIntegrityViolationException refusal = assertThrows(DataIntegrityViolationException.class,
                    () -> deviceEnrollmentRequestRepository.saveAndFlush(aRequest(otherOrganization, hash)));

            // Assert: the unique constraint on the hash refused it.
            assertTrue(refusal.getMostSpecificCause().getMessage().contains(CLIENT_IDENTIFIER_UNIQUE));
        }
    }

    /**
     * Purpose:
     * Finding a request by the hash of its ClientIdentifier.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     */
    @Nested
    @DisplayName("Finding an enrollment request by its ClientIdentifier hash")
    class FindByClientIdentifierSha256 {

        /**
         * Purpose:
         * The hash of a ClientIdentifier finds its request, with the serial it is bound to.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-20
         * @updated 2026-12-20
         */
        @Test
        @DisplayName("A handed-out ClientIdentifier finds its request")
        void handedOutClientIdentifier_findsItsRequest() {
            // Arrange
            // The organization handed out a ClientIdentifier for a Mac.
            String hash = aClientIdentifierHash();
            DeviceEnrollmentRequest saved = deviceEnrollmentRequestRepository.saveAndFlush(aRequest(organization, hash));

            // Act: the request is looked up by the hash.
            Optional<DeviceEnrollmentRequest> found = deviceEnrollmentRequestRepository.findByClientIdentifierSha256(hash);

            // Assert: the request of the organization and serial is found, unused.
            DeviceEnrollmentRequest request = found.orElseThrow();
            assertEquals(saved.getId(), request.getId());
            assertEquals(organization.getId(), request.getOrganizationId());
            assertEquals(saved.getSerialNumber(), request.getSerialNumber());
            assertNull(request.getUsedAt());
        }

        /**
         * Purpose:
         * A ClientIdentifier never handed out finds nothing.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-20
         * @updated 2026-12-20
         */
        @Test
        @DisplayName("An unknown ClientIdentifier finds nothing")
        void unknownClientIdentifier_findsNothing() {
            // Arrange
            // A hash no request has.
            String hash = aClientIdentifierHash();

            // Act: the request is looked up by it.
            Optional<DeviceEnrollmentRequest> found = deviceEnrollmentRequestRepository.findByClientIdentifierSha256(hash);

            // Assert: nothing is found.
            assertTrue(found.isEmpty());
        }
    }

    /**
     * Purpose:
     * Ending the open requests of a Mac serial once the Mac checks in, so a request cannot be used twice.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-21
     */
    @Nested
    @DisplayName("Ending the open requests of a serial")
    class ExpireOpenRequests {

        private final Instant checkedInAt = Instant.parse("2026-12-20T09:00:00Z");

        private DeviceEnrollmentRequest saveRequest(Organization owningOrganization, String serialNumber,
                Instant usedAt) {
            DeviceEnrollmentRequest request = aRequest(owningOrganization, aClientIdentifierHash());
            request.setSerialNumber(serialNumber);
            request.setExpiresAt(checkedInAt.plus(1, ChronoUnit.HOURS));
            request.setUsedAt(usedAt);
            return deviceEnrollmentRequestRepository.saveAndFlush(request);
        }

        @Test
        @DisplayName("Ends the open requests of the serial in the organization only")
        void openRequestsOfSerial_expireInOrganizationOnly() {
            // Arrange
            // The serial has an open and a used request here, and an open one in another organization.
            String serialNumber = "C02" + uniqueSuffix().toUpperCase();
            DeviceEnrollmentRequest open = saveRequest(organization, serialNumber, null);
            DeviceEnrollmentRequest used = saveRequest(organization, serialNumber, checkedInAt);
            DeviceEnrollmentRequest foreign = saveRequest(otherOrganization, serialNumber, null);

            // Act: the open requests of the serial are ended.
            Integer expired = transactionTemplate.execute(status -> deviceEnrollmentRequestRepository
                    .expireOpenRequests(organization.getId(), serialNumber, checkedInAt));

            // Assert: only the open request of this organization now expires at the check-in, still unused.
            assertEquals(1, expired);
            Timestamp openExpiry = jdbcTemplate.queryForObject(
                    "SELECT expires_at FROM shrine.device_enrollment_requests WHERE id = ?", Timestamp.class,
                    open.getId());
            assertEquals(checkedInAt, openExpiry.toInstant());
            assertEquals(checkedInAt.plus(1, ChronoUnit.HOURS),
                    deviceEnrollmentRequestRepository.findById(used.getId()).orElseThrow().getExpiresAt());
            assertEquals(checkedInAt.plus(1, ChronoUnit.HOURS),
                    deviceEnrollmentRequestRepository.findById(foreign.getId()).orElseThrow().getExpiresAt());
            assertNull(deviceEnrollmentRequestRepository.findById(open.getId()).orElseThrow().getUsedAt());
        }
    }

    /**
     * Purpose:
     * Closing the requests of a serial at issuance.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     */
    @Nested
    @DisplayName("Closing the requests of a serial")
    class MarkUsedBySerial {

        @Test
        @DisplayName("Only the unused requests of that serial in that organization are closed")
        void closesOnlyTheSerialsOpenRequests() {
            // Arrange
            // Two open requests of one serial, a used one, one of another serial and one of another organization.
            DeviceEnrollmentRequest first = deviceEnrollmentRequestRepository.saveAndFlush(
                    aRequest(organization, aClientIdentifierHash()));
            String serial = first.getSerialNumber();
            DeviceEnrollmentRequest second = aRequest(organization, aClientIdentifierHash());
            second.setSerialNumber(serial);
            deviceEnrollmentRequestRepository.saveAndFlush(second);
            Instant earlier = Instant.parse("2026-12-19T08:00:00Z");
            DeviceEnrollmentRequest used = aRequest(organization, aClientIdentifierHash());
            used.setSerialNumber(serial);
            used.setUsedAt(earlier);
            deviceEnrollmentRequestRepository.saveAndFlush(used);
            DeviceEnrollmentRequest otherSerial = deviceEnrollmentRequestRepository.saveAndFlush(
                    aRequest(organization, aClientIdentifierHash()));
            DeviceEnrollmentRequest otherTenant = aRequest(otherOrganization, aClientIdentifierHash());
            otherTenant.setSerialNumber(serial);
            deviceEnrollmentRequestRepository.saveAndFlush(otherTenant);
            Instant issuedAt = Instant.parse("2026-12-20T09:00:00Z");

            // Act
            Integer closed = transactionTemplate.execute(status ->
                    deviceEnrollmentRequestRepository.markUsedBySerial(organization.getId(), serial, issuedAt));

            // Assert
            assertEquals(2, closed);
            assertEquals(issuedAt, deviceEnrollmentRequestRepository.findById(first.getId()).orElseThrow().getUsedAt());
            assertEquals(earlier, deviceEnrollmentRequestRepository.findById(used.getId()).orElseThrow().getUsedAt());
            assertNull(deviceEnrollmentRequestRepository.findById(otherSerial.getId()).orElseThrow().getUsedAt());
            assertNull(deviceEnrollmentRequestRepository.findById(otherTenant.getId()).orElseThrow().getUsedAt());
        }
    }

    /**
     * Purpose:
     * Listing the live first-enrollment requests of a serial, which a repeated enroll hands out again.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     */
    @Nested
    @DisplayName("Listing the live enroll requests of a serial")
    class FindLiveEnrollRequests {

        @Test
        @DisplayName("Only unused, unexpired, non-renewal requests of that serial in that organization are listed")
        void listsOnlyLiveEnrollRequests() {
            // Arrange
            // Two live requests of one serial, latest expiry second.
            Instant now = Instant.parse("2026-12-20T09:00:00Z");
            DeviceEnrollmentRequest earlier = aRequest(organization, aClientIdentifierHash());
            String serial = earlier.getSerialNumber();
            earlier.setExpiresAt(Instant.parse("2026-12-20T12:00:00Z"));
            deviceEnrollmentRequestRepository.saveAndFlush(earlier);
            DeviceEnrollmentRequest later = aRequest(organization, aClientIdentifierHash());
            later.setSerialNumber(serial);
            later.setExpiresAt(Instant.parse("2026-12-21T08:00:00Z"));
            deviceEnrollmentRequestRepository.saveAndFlush(later);
            // A used one, an expired one, one of another serial and one of another organization.
            DeviceEnrollmentRequest used = aRequest(organization, aClientIdentifierHash());
            used.setSerialNumber(serial);
            used.setUsedAt(Instant.parse("2026-12-20T08:00:00Z"));
            deviceEnrollmentRequestRepository.saveAndFlush(used);
            DeviceEnrollmentRequest expired = aRequest(organization, aClientIdentifierHash());
            expired.setSerialNumber(serial);
            expired.setExpiresAt(now);
            deviceEnrollmentRequestRepository.saveAndFlush(expired);
            deviceEnrollmentRequestRepository.saveAndFlush(aRequest(organization, aClientIdentifierHash()));
            DeviceEnrollmentRequest otherTenant = aRequest(otherOrganization, aClientIdentifierHash());
            otherTenant.setSerialNumber(serial);
            deviceEnrollmentRequestRepository.saveAndFlush(otherTenant);
            // A live renewal request of the serial, which only the renewal profile hands out.
            DeviceEnrollmentRequest renewal = aRequest(organization, aClientIdentifierHash());
            renewal.setSerialNumber(serial);
            renewal.setRenewsEnrollmentId(saveEnrollment(serial).getId());
            deviceEnrollmentRequestRepository.saveAndFlush(renewal);

            // Act
            List<DeviceEnrollmentRequest> live =
                    deviceEnrollmentRequestRepository.findLiveEnrollRequests(organization.getId(), serial, now);

            // Assert: the two live requests, latest expiry first.
            assertEquals(2, live.size());
            assertEquals(later.getId(), live.get(0).getId());
            assertEquals(earlier.getId(), live.get(1).getId());
        }
    }
}
