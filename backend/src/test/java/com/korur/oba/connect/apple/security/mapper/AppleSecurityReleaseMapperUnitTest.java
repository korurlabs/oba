package com.korur.oba.connect.apple.security.mapper;

// 2. Third-party
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

// 3. Java SDK
import java.time.Instant;
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.connect.apple.security.dto.AppleSecurityReleaseFixedCvesEntry;
import com.korur.oba.connect.apple.security.entity.AppleSecurityRelease;
import com.korur.oba.connect.apple.security.entity.AppleSecurityReleaseCve;
import com.korur.oba.dojo.logging.service.LoggingService;

/**
 * Purpose:
 * Pins how stored releases become fixed-CVE entries: every field per release, CVEs sorted once each, and the notes
 * count as read only once the import stored them, never because Apple has not linked notes yet.
 *
 * Bigger picture:
 * Other domains read these entries to list the CVEs a Mac still carries, so an unread release must stay marked
 * unread.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-24
 * @updated 2026-12-24
 */
@DisplayName("Mapping Apple's security releases")
class AppleSecurityReleaseMapperUnitTest {

    private final AppleSecurityReleaseMapper mapper = new AppleSecurityReleaseMapper(mock(LoggingService.class));

    private static AppleSecurityRelease aRelease(String productVersion, String advisoryUrl, Instant cvesImportedAt) {
        AppleSecurityRelease release = AppleSecurityRelease.builder().productVersion(productVersion).majorVersion(15)
                .advisoryUrl(advisoryUrl).cvesImportedAt(cvesImportedAt).build();
        release.setId(UUID.randomUUID());
        return release;
    }

    private static AppleSecurityReleaseCve aCve(AppleSecurityRelease release, String cveId) {
        return AppleSecurityReleaseCve.builder().releaseId(release.getId()).cveId(cveId).build();
    }

    @Nested
    @DisplayName("toFixedCvesEntries")
    class ToFixedCvesEntries {

        @Test
        @DisplayName("A read release answers its version, read notes and its CVEs sorted, each once")
        void readRelease_answersEveryField() {
            // Arrange: 15.1 was read and its CVEs arrive unsorted, one twice.
            AppleSecurityRelease read = aRelease("15.1", "https://support.apple.com/a",
                    Instant.parse("2026-12-01T00:00:00Z"));
            List<AppleSecurityReleaseCve> cves = List.of(aCve(read, "CVE-2026-3002"), aCve(read, "CVE-2026-3001"),
                    aCve(read, "CVE-2026-3002"));

            // Act
            List<AppleSecurityReleaseFixedCvesEntry> entries = mapper.toFixedCvesEntries(List.of(read), cves);

            // Assert
            assertThat(entries).hasSize(1);
            assertThat(entries.get(0).productVersion()).isEqualTo("15.1");
            assertThat(entries.get(0).notesRead()).isTrue();
            assertThat(entries.get(0).cveIds()).containsExactly("CVE-2026-3001", "CVE-2026-3002");
        }

        @Test
        @DisplayName("A read release whose notes list no CVE answers read notes and no CVE")
        void readReleaseWithoutCves_fixesNone() {
            // Arrange
            AppleSecurityRelease read = aRelease("15.2", "https://support.apple.com/b",
                    Instant.parse("2026-12-02T00:00:00Z"));

            // Act
            List<AppleSecurityReleaseFixedCvesEntry> entries = mapper.toFixedCvesEntries(List.of(read), List.of());

            // Assert
            assertThat(entries).containsExactly(new AppleSecurityReleaseFixedCvesEntry("15.2", true, List.of()));
        }

        @Test
        @DisplayName("A release without a notes link, or with notes not read yet, answers its notes unread")
        void unlinkedOrUnreadNotes_areUnread() {
            // Arrange: 15.3 has no notes link yet; 15.4 has a link the import has not read.
            AppleSecurityRelease unlinked = aRelease("15.3", null, null);
            AppleSecurityRelease unread = aRelease("15.4", "https://support.apple.com/c", null);

            // Act
            List<AppleSecurityReleaseFixedCvesEntry> entries = mapper.toFixedCvesEntries(List.of(unlinked, unread),
                    List.of());

            // Assert: in the order given, neither claims to fix none.
            assertThat(entries).containsExactly(
                    new AppleSecurityReleaseFixedCvesEntry("15.3", false, List.of()),
                    new AppleSecurityReleaseFixedCvesEntry("15.4", false, List.of()));
        }
    }
}
