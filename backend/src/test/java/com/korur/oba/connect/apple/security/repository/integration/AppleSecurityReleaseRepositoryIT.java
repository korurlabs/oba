package com.korur.oba.connect.apple.security.repository.integration;

// 1. Framework-level
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Limit;

// 2. Third-party
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

// 3. Java SDK
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

// 4. Internal
import com.korur.oba.connect.apple.security.entity.AppleSecurityRelease;
import com.korur.oba.connect.apple.security.entity.AppleSecurityReleaseCve;
import com.korur.oba.connect.apple.security.repository.AppleSecurityReleaseCveRepository;
import com.korur.oba.connect.apple.security.repository.AppleSecurityReleaseRepository;
import com.korur.oba.support.ObaIntegrationTest;

/**
 * Runs the Apple security release tables against the Flyway-migrated PostgreSQL schema. Idempotency
 * of the import rests on the two unique constraints and the waiting-release query, which a mock
 * cannot show. The tables are global, so each test makes versions no other test uses.
 */
@DisplayName("Storing Apple's security releases in PostgreSQL")
class AppleSecurityReleaseRepositoryIT extends ObaIntegrationTest {

    @Autowired
    private AppleSecurityReleaseRepository releaseRepository;

    @Autowired
    private AppleSecurityReleaseCveRepository cveRepository;

    private static String aVersion() {
        ThreadLocalRandom random = ThreadLocalRandom.current();
        return random.nextInt(100, 1000) + "." + random.nextInt(0, 1000) + "." + random.nextInt(0, 1000);
    }

    private static AppleSecurityRelease aRelease(String productVersion, LocalDate releaseDate, String advisoryUrl) {
        return AppleSecurityRelease.builder()
                .productVersion(productVersion)
                .majorVersion(Integer.parseInt(productVersion.substring(0, productVersion.indexOf('.'))))
                .releaseDate(releaseDate)
                .advisoryUrl(advisoryUrl)
                .build();
    }

    @Nested
    @DisplayName("Saving a release")
    class SaveAndFlush {

        @Test
        @DisplayName("A version stored twice is refused")
        void sameVersionTwice_isRefused() {
            // Arrange: a release is stored.
            String version = aVersion();
            releaseRepository.saveAndFlush(aRelease(version, LocalDate.of(2026, 12, 14), null));

            // Act and Assert: the same version again is refused by the unique constraint.
            assertThatThrownBy(() -> releaseRepository.saveAndFlush(aRelease(version, LocalDate.of(2026, 12, 15), null)))
                    .isInstanceOf(DataIntegrityViolationException.class)
                    .hasMessageContaining("apple_security_releases_product_version_uk");
        }

        @Test
        @DisplayName("A CVE stored twice for one release is refused")
        void sameCveTwice_isRefused() {
            // Arrange: a release with one CVE.
            AppleSecurityRelease release = releaseRepository.saveAndFlush(
                    aRelease(aVersion(), LocalDate.of(2026, 12, 14), "https://support.apple.com/en-us/150144"));
            cveRepository.saveAndFlush(AppleSecurityReleaseCve.builder().releaseId(release.getId())
                    .cveId("CVE-2026-145419").build());

            // Act and Assert: the same CVE again is refused by the unique constraint.
            assertThatThrownBy(() -> cveRepository.saveAndFlush(AppleSecurityReleaseCve.builder()
                    .releaseId(release.getId()).cveId("CVE-2026-145419").build()))
                    .isInstanceOf(DataIntegrityViolationException.class)
                    .hasMessageContaining("apple_security_release_cves_release_id_cve_id_uk");
        }

        @Test
        @DisplayName("Deleting a release deletes its CVEs")
        void deletedRelease_takesItsCves() {
            // Arrange: a release with one CVE.
            AppleSecurityRelease release = releaseRepository.saveAndFlush(
                    aRelease(aVersion(), LocalDate.of(2026, 12, 14), "https://support.apple.com/en-us/150144"));
            cveRepository.saveAndFlush(AppleSecurityReleaseCve.builder().releaseId(release.getId())
                    .cveId("CVE-2026-145419").build());

            // Act: delete the release.
            releaseRepository.deleteById(release.getId());
            releaseRepository.flush();

            // Assert: its CVEs are gone.
            assertThat(cveRepository.findAllByReleaseId(release.getId())).isEmpty();
        }
    }

    @Nested
    @DisplayName("Finding releases by version")
    class FindAllByProductVersionIn {

        @Test
        @DisplayName("Only the stored versions asked for are found")
        void storedVersions_areFound() {
            // Arrange: two releases are stored.
            String first = aVersion();
            String second = aVersion();
            releaseRepository.saveAndFlush(aRelease(first, LocalDate.of(2026, 12, 14), null));
            releaseRepository.saveAndFlush(aRelease(second, LocalDate.of(2026, 12, 14), null));

            // Act: look up the first and a version never stored.
            List<AppleSecurityRelease> found = releaseRepository.findAllByProductVersionIn(List.of(first, "0.0.0"));

            // Assert: only the first.
            assertThat(found).singleElement().extracting(AppleSecurityRelease::getProductVersion).isEqualTo(first);
        }
    }

    @Nested
    @DisplayName("Finding the releases whose notes are to be read")
    class FindAllWithNotesToRead {

        private static final LocalDate RELEASED_SINCE = LocalDate.of(2989, 1, 1);
        private static final Instant READ_BEFORE = Instant.parse("2026-12-13T06:00:00Z");

        private static AppleSecurityRelease aReadRelease(LocalDate releaseDate, Instant readAt) {
            AppleSecurityRelease release = aRelease(aVersion(), releaseDate, "https://support.apple.com/en-us/150144");
            release.setCvesImportedAt(readAt);
            return release;
        }

        @Test
        @DisplayName("Releases never read come first, then recent ones read long ago; fresh, old and noteless ones are not found")
        void releasesToRead_areFoundNeverReadFirst() {
            // Arrange: two never read, one recent read long ago, one recent read lately, one old read long
            // ago, one old never read and one without notes.
            String notes = "https://support.apple.com/en-us/150144";
            AppleSecurityRelease olderNeverRead = releaseRepository.saveAndFlush(aRelease(aVersion(), LocalDate.of(2990, 1, 1), notes));
            AppleSecurityRelease newerNeverRead = releaseRepository.saveAndFlush(aRelease(aVersion(), LocalDate.of(2990, 1, 2), notes));
            AppleSecurityRelease readLongAgo = releaseRepository.saveAndFlush(
                    aReadRelease(LocalDate.of(2990, 1, 3), READ_BEFORE.minusSeconds(60)));
            AppleSecurityRelease readLately = releaseRepository.saveAndFlush(
                    aReadRelease(LocalDate.of(2990, 1, 4), READ_BEFORE.plusSeconds(60)));
            AppleSecurityRelease oldRelease = releaseRepository.saveAndFlush(
                    aReadRelease(LocalDate.of(2988, 1, 1), READ_BEFORE.minusSeconds(60)));
            AppleSecurityRelease oldNeverRead = releaseRepository.saveAndFlush(aRelease(aVersion(), LocalDate.of(2988, 1, 2), notes));
            AppleSecurityRelease withoutNotes = releaseRepository.saveAndFlush(
                    aRelease(aVersion(), LocalDate.of(2990, 1, 5), null));

            // Act: find the releases to read.
            List<AppleSecurityRelease> toRead = releaseRepository.findAllWithNotesToRead(RELEASED_SINCE, READ_BEFORE,
                    Limit.of(1000));

            // Assert: the never read ones newest first, then the recent one read long ago; no others.
            List<UUID> ids = new ArrayList<>();
            for (AppleSecurityRelease release : toRead) {
                ids.add(release.getId());
            }
            assertThat(ids).containsSubsequence(newerNeverRead.getId(), olderNeverRead.getId(), readLongAgo.getId())
                    .contains(oldNeverRead.getId())
                    .doesNotContain(readLately.getId(), oldRelease.getId(), withoutNotes.getId());
        }

        @Test
        @DisplayName("No more releases are found than the limit allows")
        void limit_boundsTheResult() {
            // Arrange: two releases never read.
            String notes = "https://support.apple.com/en-us/150144";
            releaseRepository.saveAndFlush(aRelease(aVersion(), LocalDate.of(2026, 12, 14), notes));
            releaseRepository.saveAndFlush(aRelease(aVersion(), LocalDate.of(2026, 12, 14), notes));

            // Act: find one.
            List<AppleSecurityRelease> toRead = releaseRepository.findAllWithNotesToRead(RELEASED_SINCE, READ_BEFORE,
                    Limit.of(1));

            // Assert: exactly one.
            assertThat(toRead).hasSize(1);
        }
    }

    @Nested
    @DisplayName("Finding the releases of major versions")
    class FindAllByMajorVersionIn {

        @Test
        @DisplayName("Answers every release of the asked major versions and none of another")
        void releasesOfTheMajors_areAllFound() {
            // Arrange: two releases of one major version and one of another; five-digit majors, which the
            // three-digit versions of the other tests never take.
            int major = ThreadLocalRandom.current().nextInt(10000, 50000);
            int otherMajor = major + 50000;
            AppleSecurityRelease older = releaseRepository.saveAndFlush(
                    aRelease(major + ".1", LocalDate.of(2026, 11, 1), null));
            AppleSecurityRelease newer = releaseRepository.saveAndFlush(
                    aRelease(major + ".2", LocalDate.of(2026, 12, 1), null));
            releaseRepository.saveAndFlush(aRelease(otherMajor + ".1", LocalDate.of(2026, 12, 1), null));

            // Act
            List<AppleSecurityRelease> found = releaseRepository.findAllByMajorVersionIn(List.of(major));

            // Assert: both releases of the major version, not only the latest.
            assertThat(found).extracting(AppleSecurityRelease::getId)
                    .containsExactlyInAnyOrder(older.getId(), newer.getId());
        }
    }

    @Nested
    @DisplayName("Finding the CVEs of several releases")
    class FindAllByReleaseIdIn {

        @Test
        @DisplayName("Answers every CVE of the asked releases and none of another")
        void cvesOfTheReleases_areAllFound() {
            // Arrange: two releases with CVEs and a third whose CVE is not asked for.
            AppleSecurityRelease first = releaseRepository.saveAndFlush(
                    aRelease(aVersion(), LocalDate.of(2026, 12, 14), "https://support.apple.com/en-us/150144"));
            AppleSecurityRelease second = releaseRepository.saveAndFlush(
                    aRelease(aVersion(), LocalDate.of(2026, 12, 14), "https://support.apple.com/en-us/150145"));
            AppleSecurityRelease other = releaseRepository.saveAndFlush(
                    aRelease(aVersion(), LocalDate.of(2026, 12, 14), "https://support.apple.com/en-us/150146"));
            cveRepository.saveAndFlush(AppleSecurityReleaseCve.builder().releaseId(first.getId())
                    .cveId("CVE-2026-145419").build());
            cveRepository.saveAndFlush(AppleSecurityReleaseCve.builder().releaseId(second.getId())
                    .cveId("CVE-2026-145420").build());
            cveRepository.saveAndFlush(AppleSecurityReleaseCve.builder().releaseId(other.getId())
                    .cveId("CVE-2026-145421").build());

            // Act
            List<AppleSecurityReleaseCve> found = cveRepository.findAllByReleaseIdIn(
                    List.of(first.getId(), second.getId()));

            // Assert: the CVEs of the two asked releases only.
            assertThat(found).extracting(AppleSecurityReleaseCve::getCveId)
                    .containsExactlyInAnyOrder("CVE-2026-145419", "CVE-2026-145420");
        }
    }
}
