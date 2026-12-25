package com.korur.oba.shrine.device.repository.integration;

// 1. Framework-level
import org.springframework.beans.factory.annotation.Autowired;

// 2. Third-party
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

// 3. Java SDK
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.shrine.device.dto.projection.DeviceAppListTargetProjection;
import com.korur.oba.shrine.device.dto.projection.DeviceLoginProfileTargetProjection;
import com.korur.oba.shrine.device.entity.Device;
import com.korur.oba.shrine.device.entity.DeviceCommand;
import com.korur.oba.shrine.device.entity.DeviceEnrollment;
import com.korur.oba.shrine.device.entity.DeviceInstalledApp;
import com.korur.oba.shrine.device.entity.DeviceLoginProfile;
import com.korur.oba.shrine.device.entity.DeviceLoginSettings;
import com.korur.oba.shrine.device.entity.DevicePackage;
import com.korur.oba.shrine.device.entity.DevicePackageInstall;
import com.korur.oba.shrine.device.enums.DeviceCommandRequestType;
import com.korur.oba.shrine.device.enums.DeviceCommandStatus;
import com.korur.oba.shrine.device.enums.DeviceDeactivationReason;
import com.korur.oba.shrine.device.enums.DeviceEnrollmentStatus;
import com.korur.oba.shrine.device.enums.DeviceStatus;
import com.korur.oba.shrine.device.repository.DeviceCommandRepository;
import com.korur.oba.shrine.device.repository.DeviceEnrollmentRepository;
import com.korur.oba.shrine.device.repository.DeviceInstalledAppRepository;
import com.korur.oba.shrine.device.repository.DeviceLoginProfileRepository;
import com.korur.oba.shrine.device.repository.DeviceLoginSettingsRepository;
import com.korur.oba.shrine.device.repository.DevicePackageInstallRepository;
import com.korur.oba.shrine.device.repository.DevicePackageRepository;
import com.korur.oba.shrine.device.repository.DeviceRepository;
import com.korur.oba.shrine.organization.entity.Organization;
import com.korur.oba.support.ObaIntegrationTest;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Purpose:
 * Runs the rules for which Macs need a login profile, and which to ask for their apps first, against the
 * Flyway-migrated PostgreSQL schema.
 *
 * Bigger picture:
 * The rule is native SQL over enrollments, app lists, settings, commands and the profile rows, so only a real
 * database proves it. Each test sets up one fact the rule depends on.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-22
 * @updated 2026-12-25
 */
@DisplayName("Finding the Macs that need a login profile")
class DeviceLoginProfileRepositoryIT extends ObaIntegrationTest {

    private static final Instant NOW = Instant.parse("2026-12-22T10:00:00Z");
    private static final Instant REQUESTED_AFTER = Instant.parse("2026-12-22T09:30:00Z");
    private static final Instant RETRY_BEFORE = Instant.parse("2026-12-21T10:00:00Z");
    // The claim and retry bounds of the run ten minutes after NOW.
    private static final Instant NEXT_RUN_REQUESTED_AFTER = Instant.parse("2026-12-22T09:40:00Z");
    private static final Instant NEXT_RUN_RETRY_BEFORE = Instant.parse("2026-12-21T10:10:00Z");
    private static final Instant FIRST_ENROLLED_AT = Instant.parse("2026-12-20T08:00:00Z");
    private static final String ISSUER = "https://auth.example.com/realms/staff";
    private static final String TEAM_ID = "TEAMID0000";
    private static final String LOGIN_APP_IDENTIFIER = "com.korur.login";
    private static final String LOGIN_APP_NAME = "Korur Login";
    private static final String OTHER_APP_IDENTIFIER = "com.korur.other";
    private static final String APP_VERSION = "1.0";
    private static final String ENCRYPTED_PAYLOAD = "encrypted-payload";
    private static final String PACKAGE_URL = "https://downloads.example.com/login.pkg";
    private static final String PACKAGE_SHA256 = "a".repeat(64);
    private static final long PACKAGE_SIZE_BYTES = 1000L;
    private static final String MANIFEST_PLIST = "<plist/>";
    // Other tests' Macs may share the database, so lists are read with a wide limit.
    private static final int WIDE_LIMIT = 10_000;
    // The intervals of the rollout's app list question: five minutes to download, an hour, a day.
    private static final Duration APP_DOWNLOAD_TIME = Duration.ofMinutes(5);
    private static final Duration APP_LIST_INTERVAL = Duration.ofHours(1);
    private static final Duration APP_LIST_PERIOD = Duration.ofHours(24);
    // How long before or after a listing the Macs did something, against those intervals.
    private static final Duration A_MINUTE = Duration.ofMinutes(1);
    private static final Duration DURING_DOWNLOAD = Duration.ofMinutes(2);
    private static final Duration SHORTLY_BEFORE = Duration.ofMinutes(5);
    private static final Duration AFTER_DOWNLOAD = Duration.ofMinutes(10);
    private static final Duration AN_HOUR = Duration.ofHours(1);
    private static final Duration PAST_ASK_INTERVAL = Duration.ofMinutes(70);
    private static final Duration MOST_OF_A_DAY = Duration.ofHours(20);
    private static final Duration PAST_LIST_PERIOD = Duration.ofDays(2);

    @Autowired
    private DeviceRepository deviceRepository;

    @Autowired
    private DeviceEnrollmentRepository deviceEnrollmentRepository;

    @Autowired
    private DeviceCommandRepository deviceCommandRepository;

    @Autowired
    private DeviceInstalledAppRepository deviceInstalledAppRepository;

    @Autowired
    private DevicePackageRepository devicePackageRepository;

    @Autowired
    private DevicePackageInstallRepository devicePackageInstallRepository;

    @Autowired
    private DeviceLoginSettingsRepository deviceLoginSettingsRepository;

    @Autowired
    private DeviceLoginProfileRepository deviceLoginProfileRepository;

    private Organization organization;
    private Device device;
    private DeviceEnrollment enrollment;
    private DeviceLoginSettings settings;

    @BeforeEach
    void setUp() {
        // An organization with login settings and one Mac, enrolled two days ago and seen just now.
        organization = createOrganization();
        device = aMac(organization);
        enrollment = anActiveEnrollment(device, null, FIRST_ENROLLED_AT);
        settings = deviceLoginSettingsRepository.saveAndFlush(DeviceLoginSettings.builder()
                .organizationId(organization.getId()).issuer(ISSUER).teamId(TEAM_ID).build());
    }

    @Nested
    @DisplayName("Checking whether one Mac needs a login profile")
    class FindMacMissingLoginProfile {

        @Test
        @DisplayName("A Mac that reports the app and never got a profile is found, with what its profile is built from")
        void macWithTheApp_isFoundWithItsSettings() {
            // Arrange: the Mac listed the login app an hour ago.
            theLoginAppListedAt(device, Instant.parse("2026-12-22T09:00:00Z"));

            // Act: the Mac is checked.
            DeviceLoginProfileTargetProjection target = findMac().orElseThrow();

            // Assert: it carries the Mac's identity and the organization's stored settings.
            assertThat(target.getOrganizationId()).isEqualTo(organization.getId());
            assertThat(target.getDeviceId()).isEqualTo(device.getId());
            assertThat(target.getSerialNumber()).isEqualTo(device.getSerialNumber());
            assertThat(target.getHardwareUuid()).isEqualTo(device.getUdid());
            assertThat(target.getIssuer()).isEqualTo(ISSUER);
            assertThat(target.getTeamId()).isEqualTo(TEAM_ID);
        }

        @Test
        @DisplayName("A Mac that has not reported the app waits")
        void macWithoutTheApp_waits() {
            // Arrange: the Mac listed no apps.

            // Act: the Mac is checked.
            Optional<DeviceLoginProfileTargetProjection> target = findMac();

            // Assert: it needs nothing yet.
            assertThat(target).isEmpty();
        }

        @Test
        @DisplayName("An app list from before the Mac was set up does not count")
        void appListedBeforeEnrollment_doesNotCount() {
            // Arrange: the app was listed a day before the enrollment.
            theLoginAppListedAt(device, Instant.parse("2026-12-19T09:00:00Z"));

            // Act: the Mac is checked.
            Optional<DeviceLoginProfileTargetProjection> target = findMac();

            // Assert: it needs nothing yet.
            assertThat(target).isEmpty();
        }

        @Test
        @DisplayName("An organization without login settings gets no profile")
        void noSettings_getsNothing() {
            // Arrange: the app is there, the settings were removed.
            theLoginAppListedAt(device, Instant.parse("2026-12-22T09:00:00Z"));
            deviceLoginSettingsRepository.delete(settings);
            deviceLoginSettingsRepository.flush();

            // Act: the Mac is checked.
            Optional<DeviceLoginProfileTargetProjection> target = findMac();

            // Assert: it needs nothing.
            assertThat(target).isEmpty();
        }

        @Test
        @DisplayName("A Mac of another organization is never found")
        void macOfAnotherOrganization_isNotFound() {
            // Arrange: the Mac needs a profile in its own organization.
            theLoginAppListedAt(device, Instant.parse("2026-12-22T09:00:00Z"));
            Organization otherOrganization = createOrganization();

            // Act: the Mac is checked under the other organization.
            Optional<DeviceLoginProfileTargetProjection> target = deviceLoginProfileRepository
                    .findMacMissingLoginProfile(otherOrganization.getId(), device.getId(), LOGIN_APP_IDENTIFIER,
                            REQUESTED_AFTER, RETRY_BEFORE);

            // Assert: nothing is found.
            assertThat(target).isEmpty();
        }

        @Test
        @DisplayName("A Mac that took its profile before the token expired needs none")
        void profileTakenInTime_needsNone() {
            // Arrange: the Mac acknowledged the profile five minutes after it was sent, long before expiry.
            theLoginAppListedAt(device, Instant.parse("2026-12-20T09:00:00Z"));
            aProfileSent(DeviceCommandStatus.ACKNOWLEDGED, Instant.parse("2026-12-20T09:05:00Z"),
                    Instant.parse("2026-12-21T09:00:00Z"));

            // Act: the Mac is checked.
            Optional<DeviceLoginProfileTargetProjection> target = findMac();

            // Assert: it needs nothing.
            assertThat(target).isEmpty();
        }

        @Test
        @DisplayName("A Mac whose profile names an issuer the settings no longer hold needs a new one")
        void changedIssuer_needsANewProfile() {
            // Arrange: the Mac took its profile in time, then the OWNER changed the issuer.
            theLoginAppListedAt(device, Instant.parse("2026-12-20T09:00:00Z"));
            aProfileSent(DeviceCommandStatus.ACKNOWLEDGED, Instant.parse("2026-12-20T09:05:00Z"),
                    Instant.parse("2026-12-21T09:00:00Z"));
            settings.setIssuer("https://new.example.com/realms/staff");
            deviceLoginSettingsRepository.saveAndFlush(settings);

            // Act: the Mac is checked.
            DeviceLoginProfileTargetProjection target = findMac().orElseThrow();

            // Assert: it is found with the new issuer.
            assertThat(target.getIssuer()).isEqualTo("https://new.example.com/realms/staff");
        }

        @Test
        @DisplayName("A Mac whose profile names a team id the settings no longer hold needs a new one")
        void changedTeamId_needsANewProfile() {
            // Arrange: the Mac took its profile in time, then the OWNER changed the team id.
            theLoginAppListedAt(device, Instant.parse("2026-12-20T09:00:00Z"));
            aProfileSent(DeviceCommandStatus.ACKNOWLEDGED, Instant.parse("2026-12-20T09:05:00Z"),
                    Instant.parse("2026-12-21T09:00:00Z"));
            settings.setTeamId("NEWTEAM000");
            deviceLoginSettingsRepository.saveAndFlush(settings);

            // Act: the Mac is checked.
            DeviceLoginProfileTargetProjection target = findMac().orElseThrow();

            // Assert: it is found with the new team id.
            assertThat(target.getTeamId()).isEqualTo("NEWTEAM000");
        }

        @Test
        @DisplayName("A Mac that took its profile only after the token expired, and was seen since, needs a new one")
        void profileTakenAfterExpiry_needsANewProfile() {
            // Arrange: the Mac acknowledged the profile an hour after its token expired, and checked in now.
            theLoginAppListedAt(device, Instant.parse("2026-12-20T09:00:00Z"));
            aProfileSent(DeviceCommandStatus.ACKNOWLEDGED, Instant.parse("2026-12-21T10:00:00Z"),
                    Instant.parse("2026-12-21T09:00:00Z"));

            // Act: the Mac is checked.
            Optional<DeviceLoginProfileTargetProjection> target = findMac();

            // Assert: the expired token cannot be used, so it needs a new profile.
            assertThat(target).isPresent();
        }

        @Test
        @DisplayName("A deleted Mac gets no profile")
        void deletedMac_getsNothing() {
            // Arrange: the Mac lists the app, then the organization deleted it.
            theLoginAppListedAt(device, Instant.parse("2026-12-22T09:00:00Z"));
            deviceRepository.delete(device);
            deviceRepository.flush();

            // Act: the Mac is checked.
            Optional<DeviceLoginProfileTargetProjection> target = findMac();

            // Assert: it needs nothing.
            assertThat(target).isEmpty();
        }

        @Test
        @DisplayName("A Mac whose enrollment ended gets no profile")
        void endedEnrollment_getsNothing() {
            // Arrange: the Mac lists the app, then its only enrollment ended.
            theLoginAppListedAt(device, Instant.parse("2026-12-20T09:00:00Z"));
            endEnrollment(DeviceDeactivationReason.REMOVED);

            // Act: the Mac is checked.
            Optional<DeviceLoginProfileTargetProjection> target = findMac();

            // Assert: it needs nothing.
            assertThat(target).isEmpty();
        }

        @Test
        @DisplayName("A Mac that has not finished enrolling gets no profile, because it takes no commands yet")
        void pendingMac_getsNothing() {
            // Arrange: the Mac lists the app but is still PENDING.
            theLoginAppListedAt(device, Instant.parse("2026-12-22T09:00:00Z"));
            device.setStatus(DeviceStatus.PENDING);
            device = deviceRepository.saveAndFlush(device);

            // Act: the Mac is checked.
            Optional<DeviceLoginProfileTargetProjection> target = findMac();

            // Assert: it needs nothing.
            assertThat(target).isEmpty();
        }

        @Test
        @DisplayName("A Mac that has not reported its hardware UUID gets no profile, because the profile names it")
        void macWithoutUdid_getsNothing() {
            // Arrange: the Mac lists the app but has no udid yet.
            theLoginAppListedAt(device, Instant.parse("2026-12-22T09:00:00Z"));
            device.setUdid(null);
            device = deviceRepository.saveAndFlush(device);

            // Act: the Mac is checked.
            Optional<DeviceLoginProfileTargetProjection> target = findMac();

            // Assert: it needs nothing.
            assertThat(target).isEmpty();
        }

        @Test
        @DisplayName("A Mac that has been offline since its token expired unused is left alone")
        void expiredTokenOfflineMac_isLeftAlone() {
            // Arrange: the command was never taken, and the Mac was last seen before the token expired.
            theLoginAppListedAt(device, Instant.parse("2026-12-20T09:00:00Z"));
            aProfileSent(DeviceCommandStatus.QUEUED, null, Instant.parse("2026-12-21T09:00:00Z"));
            device.setLastCheckInAt(Instant.parse("2026-12-20T10:00:00Z"));
            device = deviceRepository.saveAndFlush(device);

            // Act: the Mac is checked.
            Optional<DeviceLoginProfileTargetProjection> target = findMac();

            // Assert: it gets no new profile while it is away.
            assertThat(target).isEmpty();
        }

        @Test
        @DisplayName("A Mac seen again after its token expired unused needs a new profile")
        void expiredTokenMacBackOnline_needsANewProfile() {
            // Arrange: the command was never taken, and the Mac checked in after the token expired.
            theLoginAppListedAt(device, Instant.parse("2026-12-20T09:00:00Z"));
            aProfileSent(DeviceCommandStatus.QUEUED, null, Instant.parse("2026-12-21T09:00:00Z"));

            // Act: the Mac is checked.
            Optional<DeviceLoginProfileTargetProjection> target = findMac();

            // Assert: it needs a new profile.
            assertThat(target).isPresent();
        }

        @Test
        @DisplayName("A failed profile is sent again once a day has passed")
        void failedProfileADayOld_isSentAgain() {
            // Arrange: the profile failed two days ago.
            theLoginAppListedAt(device, Instant.parse("2026-12-20T09:00:00Z"));
            aProfileSent(DeviceCommandStatus.ERROR, Instant.parse("2026-12-20T09:05:00Z"),
                    Instant.parse("2026-12-23T09:00:00Z"));

            // Act: the Mac is checked.
            Optional<DeviceLoginProfileTargetProjection> target = findMac();

            // Assert: it needs a new profile.
            assertThat(target).isPresent();
        }

        @Test
        @DisplayName("A failed profile is not sent again within a day, so a refusing Mac is never sent one in a loop")
        void failedProfileWithinADay_isNotSentAgain() {
            // Arrange: the profile failed an hour ago.
            theLoginAppListedAt(device, Instant.parse("2026-12-20T09:00:00Z"));
            aProfileSent(DeviceCommandStatus.ERROR, Instant.parse("2026-12-22T09:00:00Z"),
                    Instant.parse("2026-12-23T09:00:00Z"));

            // Act: the Mac is checked.
            Optional<DeviceLoginProfileTargetProjection> target = findMac();

            // Assert: it waits.
            assertThat(target).isEmpty();
        }

        @Test
        @DisplayName("A Mac claimed within the last half hour is left alone, whatever came of the claim")
        void macJustClaimed_isLeftAlone() {
            // Arrange: the Mac needs a profile, and another run claimed it five minutes ago.
            theLoginAppListedAt(device, Instant.parse("2026-12-22T09:00:00Z"));
            deviceLoginProfileRepository.saveAndFlush(DeviceLoginProfile.builder()
                    .organizationId(organization.getId()).deviceId(device.getId())
                    .requestedAt(Instant.parse("2026-12-22T09:55:00Z")).build());

            // Act: the Mac is checked.
            Optional<DeviceLoginProfileTargetProjection> target = findMac();

            // Assert: it is left to the run that claimed it.
            assertThat(target).isEmpty();
        }

        @Test
        @DisplayName("A Mac whose identity was renewed keeps its profile")
        void renewedIdentity_keepsItsProfile() {
            // Arrange: app and profile arrived under the first enrollment, which was then renewed.
            theLoginAppListedAt(device, Instant.parse("2026-12-20T09:00:00Z"));
            aProfileSent(DeviceCommandStatus.ACKNOWLEDGED, Instant.parse("2026-12-20T09:05:00Z"),
                    Instant.parse("2026-12-21T09:00:00Z"));
            endEnrollment(DeviceDeactivationReason.RENEWED);
            enrollment = anActiveEnrollment(device, enrollment.getId(), Instant.parse("2026-12-21T08:00:00Z"));

            // Act: the Mac is checked.
            Optional<DeviceLoginProfileTargetProjection> target = findMac();

            // Assert: it needs nothing.
            assertThat(target).isEmpty();
        }

        @Test
        @DisplayName("A Mac whose identity was renewed before it got a profile is found through its earlier app list")
        void appListBeforeRenewal_isFound() {
            // Arrange: the app was listed under the first enrollment, no profile was sent, then it was renewed.
            theLoginAppListedAt(device, Instant.parse("2026-12-20T09:00:00Z"));
            endEnrollment(DeviceDeactivationReason.RENEWED);
            enrollment = anActiveEnrollment(device, enrollment.getId(), Instant.parse("2026-12-21T08:00:00Z"));

            // Act: the Mac is checked.
            Optional<DeviceLoginProfileTargetProjection> target = findMac();

            // Assert: the app list from before the renewal still counts.
            assertThat(target).isPresent();
        }

        @Test
        @DisplayName("A Mac set up again needs a new profile once it reports the app again")
        void macSetUpAgain_needsANewProfile() {
            // Arrange: app and profile arrived under the first enrollment.
            theLoginAppListedAt(device, Instant.parse("2026-12-20T09:00:00Z"));
            aProfileSent(DeviceCommandStatus.ACKNOWLEDGED, Instant.parse("2026-12-20T09:05:00Z"),
                    Instant.parse("2026-12-21T09:00:00Z"));
            // The Mac is wiped, enrolls anew and lists the app again.
            endEnrollment(DeviceDeactivationReason.REPLACED);
            enrollment = anActiveEnrollment(device, null, Instant.parse("2026-12-21T08:00:00Z"));
            theLoginAppListedAt(device, Instant.parse("2026-12-21T09:00:00Z"));

            // Act: the Mac is checked.
            Optional<DeviceLoginProfileTargetProjection> target = findMac();

            // Assert: the profile of the old enrollment no longer counts.
            assertThat(target).isPresent();
        }
    }

    @Nested
    @DisplayName("Listing the Macs that need a login profile")
    class FindMacsMissingLoginProfile {

        @Test
        @DisplayName("The Macs in need are listed oldest enrollment first, and a Mac without the app is left out")
        void macsInNeed_areListedOldestEnrollmentFirst() {
            // Arrange
            // The first Mac lists the app.
            theLoginAppListedAt(device, Instant.parse("2026-12-22T09:00:00Z"));
            // A second Mac, enrolled later, lists the app too.
            Device laterMac = aMac(organization);
            anActiveEnrollment(laterMac, null, Instant.parse("2026-12-21T08:00:00Z"));
            theLoginAppListedAt(laterMac, Instant.parse("2026-12-22T09:00:00Z"));
            // A third Mac has not listed the app.
            Device macWithoutTheApp = aMac(organization);
            anActiveEnrollment(macWithoutTheApp, null, FIRST_ENROLLED_AT);

            // Act: the Macs are listed; other tests' Macs may share the database, so a wide limit is used.
            List<DeviceLoginProfileTargetProjection> macsInNeed = deviceLoginProfileRepository
                    .findMacsMissingLoginProfile(LOGIN_APP_IDENTIFIER, REQUESTED_AFTER, RETRY_BEFORE, WIDE_LIMIT);

            // Assert: of this organization's Macs, the two in need come in enrollment order.
            List<UUID> organizationMacs = new ArrayList<>();
            for (DeviceLoginProfileTargetProjection mac : macsInNeed) {
                // Keep only the Macs of this test's organization.
                if (mac.getOrganizationId().equals(organization.getId())) {
                    organizationMacs.add(mac.getDeviceId());
                }
            }
            assertThat(organizationMacs).containsExactly(device.getId(), laterMac.getId());
        }

        @Test
        @DisplayName("Older Macs claimed by a run whose login server refused them leave room for a newer Mac next run")
        void claimedOlderMacs_newerMacReachedNextRun() {
            // Arrange
            // Three Macs of a refused organization, enrolled before every other Mac in the database.
            Organization refusedOrganization = createOrganization();
            deviceLoginSettingsRepository.saveAndFlush(DeviceLoginSettings.builder()
                    .organizationId(refusedOrganization.getId()).issuer(ISSUER).teamId(TEAM_ID).build());
            List<UUID> refusedMacs = new ArrayList<>();
            for (int day = 1; day <= 3; day++) {
                Device refusedMac = aMac(refusedOrganization);
                anActiveEnrollment(refusedMac, null, Instant.parse("2000-01-0" + day + "T08:00:00Z"));
                theLoginAppListedAt(refusedMac, Instant.parse("2026-12-22T09:00:00Z"));
                refusedMacs.add(refusedMac.getId());
            }
            // A newer Mac of this test's organization, still older than every other Mac in the database.
            Device newerMac = aMac(organization);
            anActiveEnrollment(newerMac, null, Instant.parse("2000-02-01T08:00:00Z"));
            theLoginAppListedAt(newerMac, Instant.parse("2026-12-22T09:00:00Z"));
            // The first run, with room for three Macs, lists and claims the refused ones before asking for tokens.
            List<DeviceLoginProfileTargetProjection> firstRun = deviceLoginProfileRepository
                    .findMacsMissingLoginProfile(LOGIN_APP_IDENTIFIER, REQUESTED_AFTER, RETRY_BEFORE, 3);
            for (DeviceLoginProfileTargetProjection mac : firstRun) {
                deviceLoginProfileRepository.saveAndFlush(DeviceLoginProfile.builder()
                        .organizationId(mac.getOrganizationId()).deviceId(mac.getDeviceId()).requestedAt(NOW)
                        .build());
            }

            // Act: the next run, ten minutes later, lists three Macs again.
            List<DeviceLoginProfileTargetProjection> secondRun = deviceLoginProfileRepository
                    .findMacsMissingLoginProfile(LOGIN_APP_IDENTIFIER, NEXT_RUN_REQUESTED_AFTER, NEXT_RUN_RETRY_BEFORE,
                            3);

            // Assert: the newer Mac is reached, and none of the claimed Macs is listed again.
            List<UUID> secondRunMacs = new ArrayList<>();
            for (DeviceLoginProfileTargetProjection mac : secondRun) {
                secondRunMacs.add(mac.getDeviceId());
            }
            assertThat(secondRunMacs).contains(newerMac.getId()).doesNotContainAnyElementsOf(refusedMacs);
        }
    }

    @Nested
    @DisplayName("Finding the login profile row of a Mac")
    class FindByDeviceIdAndOrganizationId {

        @Test
        @DisplayName("The row of a Mac is not found under another organization")
        void rowOfAnotherOrganization_isNotFound() {
            // Arrange: the Mac was claimed in its own organization.
            deviceLoginProfileRepository.saveAndFlush(DeviceLoginProfile.builder()
                    .organizationId(organization.getId()).deviceId(device.getId()).requestedAt(NOW).build());
            Organization otherOrganization = createOrganization();

            // Act: the row is looked up under both organizations.
            Optional<DeviceLoginProfile> ownRow = deviceLoginProfileRepository
                    .findByDeviceIdAndOrganizationId(device.getId(), organization.getId());
            Optional<DeviceLoginProfile> otherRow = deviceLoginProfileRepository
                    .findByDeviceIdAndOrganizationId(device.getId(), otherOrganization.getId());

            // Assert: only the own organization finds it.
            assertThat(ownRow).isPresent();
            assertThat(otherRow).isEmpty();
        }
    }

    @Nested
    @DisplayName("Listing the Macs to ask for their apps")
    class FindMacsToAskForTheirApps {

        @Test
        @DisplayName("A Mac that accepted the login app ten minutes ago and has not listed it is found under its organization")
        void macThatAcceptedTheApp_isFoundUnderItsOrganization() {
            // Arrange: the Mac accepted the login app ten minutes ago.
            Instant now = Instant.now();
            theLoginAppAccepted(device, enrollment, DeviceCommandStatus.ACKNOWLEDGED, now.minus(AFTER_DOWNLOAD));

            // Act: the Macs to ask are listed.
            List<DeviceAppListTargetProjection> macsToAsk = findMacsToAsk(now);

            // Assert: the Mac is listed with its own organization.
            DeviceAppListTargetProjection macToAsk = theTestMacIn(macsToAsk).orElseThrow();
            assertThat(macToAsk.getOrganizationId()).isEqualTo(organization.getId());
        }

        @Test
        @DisplayName("A Mac that accepted the login app two minutes ago is left alone while the app downloads")
        void macStillDownloading_isLeftOut() {
            // Arrange: the Mac accepted the login app two minutes ago.
            Instant now = Instant.now();
            theLoginAppAccepted(device, enrollment, DeviceCommandStatus.ACKNOWLEDGED, now.minus(DURING_DOWNLOAD));

            // Act: the Macs to ask are listed.
            List<DeviceAppListTargetProjection> macsToAsk = findMacsToAsk(now);

            // Assert: the Mac is not listed yet.
            assertThat(theTestMacIn(macsToAsk)).isEmpty();
        }

        @Test
        @DisplayName("A Mac that accepted the login app two days ago is left to its daily app list")
        void macThatAcceptedLongAgo_isLeftOut() {
            // Arrange: the Mac accepted the login app two days ago.
            Instant now = Instant.now();
            theLoginAppAccepted(device, enrollment, DeviceCommandStatus.ACKNOWLEDGED, now.minus(PAST_LIST_PERIOD));

            // Act: the Macs to ask are listed.
            List<DeviceAppListTargetProjection> macsToAsk = findMacsToAsk(now);

            // Assert: the Mac is not listed.
            assertThat(theTestMacIn(macsToAsk)).isEmpty();
        }

        @Test
        @DisplayName("A Mac that refused the login app is not asked for its apps")
        void macThatRefusedTheApp_isLeftOut() {
            // Arrange: the Mac answered the install with an error ten minutes ago.
            Instant now = Instant.now();
            theLoginAppAccepted(device, enrollment, DeviceCommandStatus.ERROR, now.minus(AFTER_DOWNLOAD));

            // Act: the Macs to ask are listed.
            List<DeviceAppListTargetProjection> macsToAsk = findMacsToAsk(now);

            // Assert: the Mac is not listed.
            assertThat(theTestMacIn(macsToAsk)).isEmpty();
        }

        @Test
        @DisplayName("A Mac already asked for its apps since it accepted the login app is left alone")
        void macAskedSinceAccepting_isLeftOut() {
            // Arrange: the Mac accepted the login app ten minutes ago and was asked for its apps just now.
            Instant now = Instant.now();
            theLoginAppAccepted(device, enrollment, DeviceCommandStatus.ACKNOWLEDGED, now.minus(AFTER_DOWNLOAD));
            aCommand(device, enrollment, DeviceCommandRequestType.INSTALLED_APPLICATION_LIST,
                    DeviceCommandStatus.QUEUED, null);

            // Act: the Macs to ask are listed a moment later.
            List<DeviceAppListTargetProjection> macsToAsk = findMacsToAsk(Instant.now());

            // Assert: the Mac is not listed.
            assertThat(theTestMacIn(macsToAsk)).isEmpty();
        }

        @Test
        @DisplayName("A Mac that listed the login app since it accepted it is left alone")
        void macThatListedTheApp_isLeftOut() {
            // Arrange: the Mac accepted the login app ten minutes ago and listed it five minutes later.
            Instant now = Instant.now();
            theLoginAppAccepted(device, enrollment, DeviceCommandStatus.ACKNOWLEDGED, now.minus(AFTER_DOWNLOAD));
            theLoginAppListedAt(device, now.minus(SHORTLY_BEFORE));

            // Act: the Macs to ask are listed.
            List<DeviceAppListTargetProjection> macsToAsk = findMacsToAsk(now);

            // Assert: the Mac is not listed.
            assertThat(theTestMacIn(macsToAsk)).isEmpty();
        }

        @Test
        @DisplayName("An app list from before the Mac accepted the login app does not count")
        void appListFromBeforeAccepting_macIsFound() {
            // Arrange: the Mac listed an older copy of the app an hour ago and accepted the app ten minutes ago.
            Instant now = Instant.now();
            theLoginAppListedAt(device, now.minus(AN_HOUR));
            theLoginAppAccepted(device, enrollment, DeviceCommandStatus.ACKNOWLEDGED, now.minus(AFTER_DOWNLOAD));

            // Act: the Macs to ask are listed.
            List<DeviceAppListTargetProjection> macsToAsk = findMacsToAsk(now);

            // Assert: the Mac is listed.
            assertThat(theTestMacIn(macsToAsk)).isPresent();
        }

        @Test
        @DisplayName("A Mac set up again is not asked because of an install its earlier enrollment accepted")
        void installOfAnEarlierEnrollment_macIsLeftOut() {
            // Arrange: the Mac accepted the login app ten minutes ago, then was wiped and enrolled anew.
            Instant now = Instant.now();
            theLoginAppAccepted(device, enrollment, DeviceCommandStatus.ACKNOWLEDGED, now.minus(AFTER_DOWNLOAD));
            endEnrollment(DeviceDeactivationReason.REPLACED);
            anActiveEnrollment(device, null, now.minus(SHORTLY_BEFORE));

            // Act: the Macs to ask are listed.
            List<DeviceAppListTargetProjection> macsToAsk = findMacsToAsk(now);

            // Assert: the Mac is not listed.
            assertThat(theTestMacIn(macsToAsk)).isEmpty();
        }

        @Test
        @DisplayName("A Mac of an organization without login settings is not asked")
        void organizationWithoutLoginSettings_macIsLeftOut() {
            // Arrange: the organization's login settings are gone, and its Mac accepted the app ten minutes ago.
            Instant now = Instant.now();
            deviceLoginSettingsRepository.delete(settings);
            deviceLoginSettingsRepository.flush();
            theLoginAppAccepted(device, enrollment, DeviceCommandStatus.ACKNOWLEDGED, now.minus(AFTER_DOWNLOAD));

            // Act: the Macs to ask are listed.
            List<DeviceAppListTargetProjection> macsToAsk = findMacsToAsk(now);

            // Assert: the Mac is not listed.
            assertThat(theTestMacIn(macsToAsk)).isEmpty();
        }

        @Test
        @DisplayName("A deleted Mac is not asked for its apps")
        void deletedMac_isLeftOut() {
            // Arrange: the Mac accepted the login app ten minutes ago, then the organization deleted it.
            Instant now = Instant.now();
            theLoginAppAccepted(device, enrollment, DeviceCommandStatus.ACKNOWLEDGED, now.minus(AFTER_DOWNLOAD));
            deviceRepository.delete(device);
            deviceRepository.flush();

            // Act: the Macs to ask are listed.
            List<DeviceAppListTargetProjection> macsToAsk = findMacsToAsk(now);

            // Assert: the Mac is not listed.
            assertThat(theTestMacIn(macsToAsk)).isEmpty();
        }

        @Test
        @DisplayName("A Mac whose enrollment ended without a renewal is not asked for its apps")
        void endedEnrollment_isLeftOut() {
            // Arrange: the Mac accepted the login app ten minutes ago, then its only enrollment ended.
            Instant now = Instant.now();
            theLoginAppAccepted(device, enrollment, DeviceCommandStatus.ACKNOWLEDGED, now.minus(AFTER_DOWNLOAD));
            endEnrollment(DeviceDeactivationReason.REMOVED);

            // Act: the Macs to ask are listed.
            List<DeviceAppListTargetProjection> macsToAsk = findMacsToAsk(now);

            // Assert: the Mac is not listed.
            assertThat(theTestMacIn(macsToAsk)).isEmpty();
        }

        @Test
        @DisplayName("A Mac that has not finished enrolling is not asked, because it takes no commands yet")
        void pendingMac_isLeftOut() {
            // Arrange: the Mac accepted the login app ten minutes ago but is still PENDING.
            Instant now = Instant.now();
            theLoginAppAccepted(device, enrollment, DeviceCommandStatus.ACKNOWLEDGED, now.minus(AFTER_DOWNLOAD));
            device.setStatus(DeviceStatus.PENDING);
            device = deviceRepository.saveAndFlush(device);

            // Act: the Macs to ask are listed.
            List<DeviceAppListTargetProjection> macsToAsk = findMacsToAsk(now);

            // Assert: the Mac is not listed.
            assertThat(theTestMacIn(macsToAsk)).isEmpty();
        }

        @Test
        @DisplayName("A Mac asked for its apps more than an hour ago, with no list since, is asked again")
        void macAskedOverAnHourAgo_isAskedAgain() {
            // Arrange: the Mac accepted the login app ten minutes ago and was asked for its apps just now.
            Instant now = Instant.now();
            theLoginAppAccepted(device, enrollment, DeviceCommandStatus.ACKNOWLEDGED, now.minus(AFTER_DOWNLOAD));
            aCommand(device, enrollment, DeviceCommandRequestType.INSTALLED_APPLICATION_LIST,
                    DeviceCommandStatus.QUEUED, null);

            // Act: the Macs to ask are listed seventy minutes later.
            List<DeviceAppListTargetProjection> macsToAsk = findMacsToAsk(Instant.now().plus(PAST_ASK_INTERVAL));

            // Assert: the Mac is listed again.
            assertThat(theTestMacIn(macsToAsk)).isPresent();
        }

        @Test
        @DisplayName("An app list request from before the Mac accepted the login app does not count")
        void askedBeforeAccepting_macIsFound() {
            // Arrange: the Mac was asked for its apps just now and accepted the login app a minute later.
            aCommand(device, enrollment, DeviceCommandRequestType.INSTALLED_APPLICATION_LIST,
                    DeviceCommandStatus.ACKNOWLEDGED, Instant.now());
            Instant acceptedAt = Instant.now().plus(A_MINUTE);
            theLoginAppAccepted(device, enrollment, DeviceCommandStatus.ACKNOWLEDGED, acceptedAt);

            // Act: the Macs to ask are listed ten minutes after the Mac accepted the app.
            List<DeviceAppListTargetProjection> macsToAsk = findMacsToAsk(acceptedAt.plus(AFTER_DOWNLOAD));

            // Assert: the Mac is listed.
            assertThat(theTestMacIn(macsToAsk)).isPresent();
        }

        @Test
        @DisplayName("Login settings of another organization do not make a Mac ask")
        void settingsOfAnotherOrganization_macIsLeftOut() {
            // Arrange: the Mac's organization has no login settings, another one has, and the Mac accepted the app.
            Instant now = Instant.now();
            deviceLoginSettingsRepository.delete(settings);
            deviceLoginSettingsRepository.flush();
            Organization otherOrganization = createOrganization();
            deviceLoginSettingsRepository.saveAndFlush(DeviceLoginSettings.builder()
                    .organizationId(otherOrganization.getId()).issuer(ISSUER).teamId(TEAM_ID).build());
            theLoginAppAccepted(device, enrollment, DeviceCommandStatus.ACKNOWLEDGED, now.minus(AFTER_DOWNLOAD));

            // Act: the Macs to ask are listed.
            List<DeviceAppListTargetProjection> macsToAsk = findMacsToAsk(now);

            // Assert: the Mac is not listed.
            assertThat(theTestMacIn(macsToAsk)).isEmpty();
        }

        @Test
        @DisplayName("A Mac that accepted another package is not asked for its apps")
        void otherPackageIdentifier_macIsLeftOut() {
            // Arrange: the Mac accepted another required app ten minutes ago.
            Instant now = Instant.now();
            anAppAccepted(device, enrollment, OTHER_APP_IDENTIFIER,
                    DeviceCommandStatus.ACKNOWLEDGED, now.minus(AFTER_DOWNLOAD));

            // Act: the Macs to ask are listed.
            List<DeviceAppListTargetProjection> macsToAsk = findMacsToAsk(now);

            // Assert: the Mac is not listed.
            assertThat(theTestMacIn(macsToAsk)).isEmpty();
        }

        @Test
        @DisplayName("An app list that names only other apps does not count")
        void otherAppListed_macIsFound() {
            // Arrange: the Mac accepted the login app ten minutes ago and then listed only another app.
            Instant now = Instant.now();
            theLoginAppAccepted(device, enrollment, DeviceCommandStatus.ACKNOWLEDGED, now.minus(AFTER_DOWNLOAD));
            anAppListedAt(device, OTHER_APP_IDENTIFIER, now.minus(SHORTLY_BEFORE));

            // Act: the Macs to ask are listed.
            List<DeviceAppListTargetProjection> macsToAsk = findMacsToAsk(now);

            // Assert: the Mac is listed.
            assertThat(theTestMacIn(macsToAsk)).isPresent();
        }

        @Test
        @DisplayName("A Mac that listed the login app in other letter case is left alone")
        void loginAppListedInOtherCase_macIsLeftOut() {
            // Arrange: the Mac accepted the login app ten minutes ago and listed it in upper case since.
            Instant now = Instant.now();
            theLoginAppAccepted(device, enrollment, DeviceCommandStatus.ACKNOWLEDGED, now.minus(AFTER_DOWNLOAD));
            anAppListedAt(device, LOGIN_APP_IDENTIFIER.toUpperCase(), now.minus(SHORTLY_BEFORE));

            // Act: the Macs to ask are listed.
            List<DeviceAppListTargetProjection> macsToAsk = findMacsToAsk(now);

            // Assert: the Mac is not listed.
            assertThat(theTestMacIn(macsToAsk)).isEmpty();
        }

        @Test
        @DisplayName("Another command since the Mac accepted the login app does not count as asking for its apps")
        void otherCommandSinceAccepting_macIsFound() {
            // Arrange: the Mac accepted the login app ten minutes ago and was asked for its device information since.
            Instant now = Instant.now();
            theLoginAppAccepted(device, enrollment, DeviceCommandStatus.ACKNOWLEDGED, now.minus(AFTER_DOWNLOAD));
            aCommand(device, enrollment, DeviceCommandRequestType.DEVICE_INFORMATION, DeviceCommandStatus.QUEUED,
                    null);

            // Act: the Macs to ask are listed a moment later.
            List<DeviceAppListTargetProjection> macsToAsk = findMacsToAsk(Instant.now());

            // Assert: the Mac is listed.
            assertThat(theTestMacIn(macsToAsk)).isPresent();
        }

        @Test
        @DisplayName("A newer Mac never asked comes ahead of an older Mac asked again every hour")
        void neverAskedNewerMac_comesBeforeReAskedOlderMac() {
            // Arrange
            // The test's Mac accepted the login app twenty hours ago and was asked for its apps just now.
            Instant now = Instant.now();
            theLoginAppAccepted(device, enrollment, DeviceCommandStatus.ACKNOWLEDGED, now.minus(MOST_OF_A_DAY));
            aCommand(device, enrollment, DeviceCommandRequestType.INSTALLED_APPLICATION_LIST,
                    DeviceCommandStatus.QUEUED, null);
            // A newer Mac accepted the login app ten minutes ago and was never asked.
            Device newerMac = aMac(organization);
            DeviceEnrollment newerEnrollment = anActiveEnrollment(newerMac, null, now.minus(AN_HOUR));
            theLoginAppAccepted(newerMac, newerEnrollment, DeviceCommandStatus.ACKNOWLEDGED, now.minus(AFTER_DOWNLOAD));

            // Act: the Macs to ask are listed seventy minutes later, when the older Mac is due again.
            List<DeviceAppListTargetProjection> macsToAsk = findMacsToAsk(Instant.now().plus(PAST_ASK_INTERVAL));

            // Assert: of this organization's Macs, the never asked one comes first.
            List<UUID> organizationMacs = new ArrayList<>();
            for (DeviceAppListTargetProjection mac : macsToAsk) {
                // Keep only the Macs of this test's organization.
                if (mac.getOrganizationId().equals(organization.getId())) {
                    organizationMacs.add(mac.getDeviceId());
                }
            }
            assertThat(organizationMacs).containsExactly(newerMac.getId(), device.getId());
        }
    }

    /** A live, ENROLLED Mac of the organization, last seen now. */
    private Device aMac(Organization owner) {
        return deviceRepository.saveAndFlush(Device.builder()
                .organizationId(owner.getId())
                .status(DeviceStatus.ENROLLED)
                .serialNumber("C02" + uniqueSuffix().toUpperCase())
                .udid(UUID.randomUUID().toString().toUpperCase())
                .lastCheckInAt(NOW)
                .build());
    }

    /** An ACTIVE enrollment of the Mac, renewing the given one or none. */
    private DeviceEnrollment anActiveEnrollment(Device mac, UUID renewsEnrollmentId, Instant enrolledAt) {
        return deviceEnrollmentRepository.saveAndFlush(DeviceEnrollment.builder()
                .organizationId(mac.getOrganizationId())
                .deviceId(mac.getId())
                .status(DeviceEnrollmentStatus.ACTIVE)
                .renewsEnrollmentId(renewsEnrollmentId)
                .identityCertificateSha256(UUID.randomUUID().toString().replace("-", "")
                        + UUID.randomUUID().toString().replace("-", ""))
                .identityCertificateNotAfter(Instant.parse("2027-12-20T00:00:00Z"))
                .attestedSerialNumber(mac.getSerialNumber())
                .attestedUdid(mac.getUdid())
                .enrolledAt(enrolledAt)
                .build());
    }

    /** The Mac's app list, collected at the given time, names the login app. */
    private void theLoginAppListedAt(Device mac, Instant collectedAt) {
        anAppListedAt(mac, LOGIN_APP_IDENTIFIER, collectedAt);
    }

    /** The Mac's app list, collected at the given time, names the app with the bundle identifier. */
    private void anAppListedAt(Device mac, String bundleId, Instant collectedAt) {
        deviceInstalledAppRepository.saveAndFlush(DeviceInstalledApp.builder()
                .organizationId(mac.getOrganizationId())
                .deviceId(mac.getId())
                .bundleId(bundleId)
                .name(LOGIN_APP_NAME)
                .version(APP_VERSION)
                .collectedAt(collectedAt)
                .build());
    }

    /** A profile built from the current settings was sent, long enough ago not to count as just claimed. */
    private void aProfileSent(DeviceCommandStatus status, Instant completedAt, Instant tokenExpiresAt) {
        DeviceCommand command = deviceCommandRepository.saveAndFlush(DeviceCommand.builder()
                .organizationId(organization.getId())
                .deviceId(device.getId())
                .enrollmentId(enrollment.getId())
                .commandUuid(UUID.randomUUID())
                .requestType(DeviceCommandRequestType.INSTALL_PROFILE)
                .payloadPlistEncrypted(ENCRYPTED_PAYLOAD)
                .status(status)
                .completedAt(completedAt)
                .build());
        deviceLoginProfileRepository.saveAndFlush(DeviceLoginProfile.builder()
                .organizationId(organization.getId())
                .deviceId(device.getId())
                .requestedAt(Instant.parse("2026-12-20T09:00:00Z"))
                .issuer(ISSUER)
                .teamId(TEAM_ID)
                .tokenExpiresAt(tokenExpiresAt)
                .lastCommandId(command.getId())
                .build());
    }

    /** Ends the current enrollment for the given reason. */
    private void endEnrollment(DeviceDeactivationReason reason) {
        enrollment.setStatus(DeviceEnrollmentStatus.INACTIVE);
        enrollment.setDeactivatedAt(Instant.parse("2026-12-21T07:00:00Z"));
        enrollment.setDeactivationReason(reason);
        deviceEnrollmentRepository.saveAndFlush(enrollment);
    }

    /** Asks the rule for the test's Mac, half an hour and a day back from now. */
    private Optional<DeviceLoginProfileTargetProjection> findMac() {
        return deviceLoginProfileRepository.findMacMissingLoginProfile(organization.getId(), device.getId(),
                LOGIN_APP_IDENTIFIER, REQUESTED_AFTER, RETRY_BEFORE);
    }

    /** The login app of the Mac's organization, whose install the Mac answered with the status at the time. */
    private void theLoginAppAccepted(Device mac, DeviceEnrollment macEnrollment, DeviceCommandStatus status,
            Instant completedAt) {
        anAppAccepted(mac, macEnrollment, LOGIN_APP_IDENTIFIER, status, completedAt);
    }

    /**
     * A package of the Mac's organization with the identifier, whose install the Mac answered with the status.
     * The organization holds one package per identifier, so a second Mac reuses it.
     */
    private void anAppAccepted(Device mac, DeviceEnrollment macEnrollment, String identifier,
            DeviceCommandStatus status, Instant completedAt) {
        DevicePackage app;
        Optional<DevicePackage> existing = devicePackageRepository
                .findByOrganizationIdAndIdentifier(mac.getOrganizationId(), identifier);
        if (existing.isPresent()) {
            app = existing.get();
        } else {
            app = devicePackageRepository.saveAndFlush(DevicePackage.builder()
                    .organizationId(mac.getOrganizationId())
                    .identifier(identifier)
                    .displayName(LOGIN_APP_NAME)
                    .bundleVersion(APP_VERSION)
                    .packageUrl(PACKAGE_URL)
                    .packageSha256(PACKAGE_SHA256)
                    .packageSizeBytes(PACKAGE_SIZE_BYTES)
                    .manifestPlist(MANIFEST_PLIST)
                    .required(true)
                    .build());
        }
        DeviceCommand install = aCommand(mac, macEnrollment, DeviceCommandRequestType.INSTALL_ENTERPRISE_APPLICATION,
                status, completedAt);
        devicePackageInstallRepository.saveAndFlush(DevicePackageInstall.builder()
                .organizationId(mac.getOrganizationId())
                .deviceId(mac.getId())
                .packageId(app.getId())
                .packageSha256(app.getPackageSha256())
                .lastCommandId(install.getId())
                .build());
    }

    /** A command of the Mac's enrollment with the given type and status, created now. */
    private DeviceCommand aCommand(Device mac, DeviceEnrollment macEnrollment, DeviceCommandRequestType requestType,
            DeviceCommandStatus status, Instant completedAt) {
        return deviceCommandRepository.saveAndFlush(DeviceCommand.builder()
                .organizationId(mac.getOrganizationId())
                .deviceId(mac.getId())
                .enrollmentId(macEnrollment.getId())
                .commandUuid(UUID.randomUUID())
                .requestType(requestType)
                .payloadPlistEncrypted(ENCRYPTED_PAYLOAD)
                .status(status)
                .completedAt(completedAt)
                .build());
    }

    /** Lists the Macs to ask with the intervals of the rollout: five minutes to download, an hour, a day. */
    private List<DeviceAppListTargetProjection> findMacsToAsk(Instant now) {
        // Other tests' Macs may share the database, so a wide limit is used.
        return deviceLoginProfileRepository.findMacsToAskForTheirApps(LOGIN_APP_IDENTIFIER,
                now.minus(APP_LIST_PERIOD), now.minus(APP_DOWNLOAD_TIME), now.minus(APP_LIST_INTERVAL),
                WIDE_LIMIT);
    }

    /** The test's Mac among the listed ones, if it is there. */
    private Optional<DeviceAppListTargetProjection> theTestMacIn(List<DeviceAppListTargetProjection> macs) {
        for (DeviceAppListTargetProjection mac : macs) {
            // Only the test's own Mac counts.
            if (mac.getDeviceId().equals(device.getId())) {
                return Optional.of(mac);
            }
        }
        return Optional.empty();
    }
}
