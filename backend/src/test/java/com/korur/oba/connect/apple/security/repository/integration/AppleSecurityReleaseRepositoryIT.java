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
    @DisplayName("Finding the releases waiting for their CVEs")
    class FindAwaitingCves {

        @Test
        @DisplayName("Releases with notes and no import are found newest first; imported ones and ones without notes are not")
        void waitingReleases_areFoundNewestFirst() {
            // Arrange: two waiting releases, one imported and one without notes.
            String notes = "https://support.apple.com/en-us/150144";
            AppleSecurityRelease older = releaseRepository.saveAndFlush(aRelease(aVersion(), LocalDate.of(2990, 1, 1), notes));
            AppleSecurityRelease newer = releaseRepository.saveAndFlush(aRelease(aVersion(), LocalDate.of(2990, 1, 2), notes));
            AppleSecurityRelease imported = aRelease(aVersion(), LocalDate.of(2990, 1, 3), notes);
            imported.setCvesImportedAt(Instant.parse("2026-12-20T06:00:00Z"));
            releaseRepository.saveAndFlush(imported);
            AppleSecurityRelease withoutNotes = releaseRepository.saveAndFlush(
                    aRelease(aVersion(), LocalDate.of(2990, 1, 4), null));

            // Act: find the waiting releases.
            List<AppleSecurityRelease> waiting = releaseRepository
                    .findAllByAdvisoryUrlIsNotNullAndCvesImportedAtIsNullOrderByReleaseDateDescProductVersionDesc(
                            Limit.of(1000));

            // Assert: the two waiting releases, newer first, and neither of the others.
            List<UUID> ids = new ArrayList<>();
            for (AppleSecurityRelease release : waiting) {
                ids.add(release.getId());
            }
            assertThat(ids).containsSubsequence(newer.getId(), older.getId())
                    .doesNotContain(imported.getId(), withoutNotes.getId());
        }

        @Test
        @DisplayName("No more releases are found than the limit allows")
        void limit_boundsTheResult() {
            // Arrange: two waiting releases.
            String notes = "https://support.apple.com/en-us/150144";
            releaseRepository.saveAndFlush(aRelease(aVersion(), LocalDate.of(2026, 12, 14), notes));
            releaseRepository.saveAndFlush(aRelease(aVersion(), LocalDate.of(2026, 12, 14), notes));

            // Act: find one.
            List<AppleSecurityRelease> waiting = releaseRepository
                    .findAllByAdvisoryUrlIsNotNullAndCvesImportedAtIsNullOrderByReleaseDateDescProductVersionDesc(
                            Limit.of(1));

            // Assert: exactly one.
            assertThat(waiting).hasSize(1);
        }
    }
}
