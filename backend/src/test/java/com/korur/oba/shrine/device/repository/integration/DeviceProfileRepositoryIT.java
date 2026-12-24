package com.korur.oba.shrine.device.repository.integration;

// 1. Framework-level
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.transaction.support.TransactionTemplate;

// 2. Third-party
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

// 3. Java SDK
import java.util.List;
import java.util.Optional;

// 4. Internal
import com.korur.oba.shrine.device.entity.DeviceProfile;
import com.korur.oba.shrine.device.repository.DeviceProfileRepository;
import com.korur.oba.shrine.organization.entity.Organization;
import com.korur.oba.support.ObaIntegrationTest;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Purpose:
 * Runs the device profile table and its repository against the Flyway-migrated PostgreSQL schema.
 *
 * Bigger picture:
 * The database holds one profile per identifier in an organization, versions from 1 and a hex SHA-256;
 * reads are scoped by the organization. Each test makes its own organizations.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-21
 * @updated 2026-12-24
 */
class DeviceProfileRepositoryIT extends ObaIntegrationTest {

    private static final String IDENTIFIER_UNIQUE = "device_profiles_organization_id_identifier_uk";
    private static final String VERSION_CHECK = "device_profiles_version_ck";
    private static final String SHA256_CHECK = "device_profiles_payload_sha256_ck";
    private static final String SHA256 = "a".repeat(64);

    @Autowired
    private DeviceProfileRepository deviceProfileRepository;

    @Autowired
    private TransactionTemplate transactionTemplate;

    private Organization organization;
    private Organization otherOrganization;

    @BeforeEach
    void setUp() {
        organization = createOrganization();
        otherOrganization = createOrganization();
    }

    private static DeviceProfile aProfile(Organization owningOrganization, String identifier) {
        return DeviceProfile.builder()
                .organizationId(owningOrganization.getId())
                .identifier(identifier)
                .displayName("Passcode")
                .version(1)
                .payloadPlist("<plist/>")
                .payloadSha256(SHA256)
                .signedProfileBase64("c2lnbmVk")
                .build();
    }

    private static String refusalReason(DataIntegrityViolationException refusal) {
        return refusal.getMostSpecificCause().getMessage();
    }

    @Test
    @DisplayName("A second profile with the same identifier in one organization is refused")
    void sameIdentifierInOneOrganization_isRefused() {
        String identifier = "com.korur.ulak." + uniqueSuffix();
        deviceProfileRepository.saveAndFlush(aProfile(organization, identifier));

        DataIntegrityViolationException refusal = assertThrows(DataIntegrityViolationException.class,
                () -> deviceProfileRepository.saveAndFlush(aProfile(organization, identifier)));

        assertTrue(refusalReason(refusal).contains(IDENTIFIER_UNIQUE));
    }

    @Test
    @DisplayName("The same identifier in another organization is its own profile and lookups stay scoped")
    void sameIdentifierInAnotherOrganization_isStoredAndScoped() {
        String identifier = "com.korur.ulak." + uniqueSuffix();
        DeviceProfile own = deviceProfileRepository.saveAndFlush(aProfile(organization, identifier));
        DeviceProfile other = deviceProfileRepository.saveAndFlush(aProfile(otherOrganization, identifier));

        Optional<DeviceProfile> byIdentifier =
                deviceProfileRepository.findByOrganizationIdAndIdentifier(organization.getId(), identifier);
        Optional<DeviceProfile> otherByOwnOrganization =
                deviceProfileRepository.findByIdAndOrganizationId(other.getId(), organization.getId());

        assertEquals(own.getId(), byIdentifier.orElseThrow().getId());
        assertTrue(otherByOwnOrganization.isEmpty());
    }

    @Test
    @DisplayName("Version 0 is refused")
    void versionZero_isRefused() {
        DeviceProfile profile = aProfile(organization, "com.korur.ulak." + uniqueSuffix());
        profile.setVersion(0);

        DataIntegrityViolationException refusal = assertThrows(DataIntegrityViolationException.class,
                () -> deviceProfileRepository.saveAndFlush(profile));

        assertTrue(refusalReason(refusal).contains(VERSION_CHECK));
    }

    @Test
    @DisplayName("A hash that is not lowercase hex SHA-256 is refused")
    void malformedHash_isRefused() {
        DeviceProfile profile = aProfile(organization, "com.korur.ulak." + uniqueSuffix());
        profile.setPayloadSha256("A".repeat(64));

        DataIntegrityViolationException refusal = assertThrows(DataIntegrityViolationException.class,
                () -> deviceProfileRepository.saveAndFlush(profile));

        assertTrue(refusalReason(refusal).contains(SHA256_CHECK));
    }

    @Test
    @DisplayName("The organization's profiles are listed by display name, without another organization's")
    void organizationProfiles_areListedByDisplayNameInTheirOrganizationOnly() {
        // Arrange: two profiles of the organization, saved out of name order, and one of another organization.
        DeviceProfile passcode = aProfile(organization, "com.korur.ulak." + uniqueSuffix());
        deviceProfileRepository.saveAndFlush(passcode);
        DeviceProfile firewall = aProfile(organization, "com.korur.ulak." + uniqueSuffix());
        firewall.setDisplayName("Firewall");
        deviceProfileRepository.saveAndFlush(firewall);
        deviceProfileRepository.saveAndFlush(aProfile(otherOrganization, "com.korur.ulak." + uniqueSuffix()));

        // Act: the organization's profiles are read.
        List<DeviceProfile> organizationProfiles =
                deviceProfileRepository.findByOrganizationIdOrderByDisplayNameAscIdAsc(organization.getId());

        // Assert: both of its profiles come back, the firewall first.
        assertEquals(List.of(firewall.getId(), passcode.getId()),
                List.of(organizationProfiles.get(0).getId(), organizationProfiles.get(1).getId()));
        assertEquals(2, organizationProfiles.size());
    }

    @Test
    @DisplayName("The profile lock is taken before the organization has a row for the profile")
    void noProfileRow_lockIsTaken() {
        // Act: take the advisory lock inside a transaction, as a caller does.
        Long taken = transactionTemplate.execute(status ->
                deviceProfileRepository.lockProfile("ulak-profile:" + organization.getId() + ":com.korur.ulak.warp"));

        // Assert: the lock answers once.
        assertEquals(1L, taken);
    }
}
