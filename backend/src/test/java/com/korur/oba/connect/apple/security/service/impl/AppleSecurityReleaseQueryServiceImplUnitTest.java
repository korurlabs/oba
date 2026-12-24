package com.korur.oba.connect.apple.security.service.impl;

// 2. Third-party
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

// 3. Java SDK
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Set;
import java.util.UUID;

// 4. Internal
import com.korur.oba.connect.apple.security.dto.AppleSecurityReleaseEntry;
import com.korur.oba.connect.apple.security.dto.AppleSecurityReleaseFixedCvesEntry;
import com.korur.oba.connect.apple.security.entity.AppleSecurityRelease;
import com.korur.oba.connect.apple.security.entity.AppleSecurityReleaseCve;
import com.korur.oba.connect.apple.security.mapper.AppleSecurityReleaseMapper;
import com.korur.oba.connect.apple.security.repository.AppleSecurityReleaseCveRepository;
import com.korur.oba.connect.apple.security.repository.AppleSecurityReleaseRepository;
import com.korur.oba.dojo.logging.service.LoggingService;

/**
 * Purpose:
 * Pins the read of Apple's security releases: every stored release of the asked major versions is answered, mapped
 * field by field, and an empty ask reads nothing; the CVEs of each release are answered sorted, with whether its
 * notes were read.
 *
 * Bigger picture:
 * The device rules judge a Mac by these releases and their CVEs, so a release must never claim to fix nothing
 * before its notes were read.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-21
 * @updated 2026-12-24
 */
@DisplayName("Reading Apple's security releases")
class AppleSecurityReleaseQueryServiceImplUnitTest {

    private final AppleSecurityReleaseRepository releaseRepository = mock(AppleSecurityReleaseRepository.class);

    private final AppleSecurityReleaseCveRepository cveRepository = mock(AppleSecurityReleaseCveRepository.class);

    private final AppleSecurityReleaseQueryServiceImpl service = new AppleSecurityReleaseQueryServiceImpl(
            releaseRepository, cveRepository, new AppleSecurityReleaseMapper(mock(LoggingService.class)),
            mock(LoggingService.class));

    @Nested
    @DisplayName("listReleasesOfMajorVersions")
    class ListReleasesOfMajorVersions {

        @Test
        @DisplayName("Every stored release of the major versions is answered with its version, major, day and notes")
        void storedReleases_areAnsweredFieldByField() {
            // Arrange: two releases of macOS 15 are stored.
            AppleSecurityRelease older = AppleSecurityRelease.builder().productVersion("15.1").majorVersion(15)
                    .releaseDate(LocalDate.of(2026, 10, 1)).advisoryUrl("https://support.apple.com/a").build();
            AppleSecurityRelease newer = AppleSecurityRelease.builder().productVersion("15.2").majorVersion(15)
                    .releaseDate(LocalDate.of(2026, 12, 1)).build();
            when(releaseRepository.findAllByMajorVersionIn(Set.of(15))).thenReturn(List.of(older, newer));

            // Act
            List<AppleSecurityReleaseEntry> entries = service.listReleasesOfMajorVersions(Set.of(15));

            // Assert: both releases, not only the latest.
            assertThat(entries).containsExactly(
                    new AppleSecurityReleaseEntry("15.1", 15, LocalDate.of(2026, 10, 1), "https://support.apple.com/a"),
                    new AppleSecurityReleaseEntry("15.2", 15, LocalDate.of(2026, 12, 1), null));
        }

        @Test
        @DisplayName("No major version reads nothing and answers no release")
        void noMajorVersion_readsNothing() {
            // Act
            List<AppleSecurityReleaseEntry> entries = service.listReleasesOfMajorVersions(Set.of());

            // Assert
            assertThat(entries).isEmpty();
            verifyNoInteractions(releaseRepository);
        }
    }

    @Nested
    @DisplayName("listFixedCvesOfMajorVersions")
    class ListFixedCvesOfMajorVersions {

        @Test
        @DisplayName("Each release answers its CVEs sorted")
        void readReleases_answerTheirSortedCves() {
            // Arrange: 15.1 has read notes with two CVEs, stored out of order.
            AppleSecurityRelease read = AppleSecurityRelease.builder().productVersion("15.1").majorVersion(15)
                    .advisoryUrl("https://support.apple.com/a").cvesImportedAt(Instant.parse("2026-12-01T00:00:00Z"))
                    .build();
            read.setId(UUID.randomUUID());
            when(releaseRepository.findAllByMajorVersionIn(Set.of(15))).thenReturn(List.of(read));
            when(cveRepository.findAllByReleaseIdIn(List.of(read.getId()))).thenReturn(List.of(
                    AppleSecurityReleaseCve.builder().releaseId(read.getId()).cveId("CVE-2026-2002").build(),
                    AppleSecurityReleaseCve.builder().releaseId(read.getId()).cveId("CVE-2026-2001").build()));

            // Act
            List<AppleSecurityReleaseFixedCvesEntry> entries = service.listFixedCvesOfMajorVersions(Set.of(15));

            // Assert
            assertThat(entries).containsExactly(
                    new AppleSecurityReleaseFixedCvesEntry("15.1", true, List.of("CVE-2026-2001", "CVE-2026-2002")));
        }

        @Test
        @DisplayName("A release whose notes are still to be read answers its CVEs as unknown")
        void unreadNotes_answerUnknownCves() {
            // Arrange: 15.3 has notes that were never read.
            AppleSecurityRelease unread = AppleSecurityRelease.builder().productVersion("15.3").majorVersion(15)
                    .advisoryUrl("https://support.apple.com/b").build();
            unread.setId(UUID.randomUUID());
            when(releaseRepository.findAllByMajorVersionIn(Set.of(15))).thenReturn(List.of(unread));
            when(cveRepository.findAllByReleaseIdIn(List.of(unread.getId()))).thenReturn(List.of());

            // Act
            List<AppleSecurityReleaseFixedCvesEntry> entries = service.listFixedCvesOfMajorVersions(Set.of(15));

            // Assert: the empty list does not claim the release fixes nothing.
            assertThat(entries).containsExactly(new AppleSecurityReleaseFixedCvesEntry("15.3", false, List.of()));
        }

        @Test
        @DisplayName("A release without a notes link answers its notes unread")
        void releaseWithoutNotesLink_answersUnreadNotes() {
            // Arrange: 15.2 has no notes link yet.
            AppleSecurityRelease withoutNotes = AppleSecurityRelease.builder().productVersion("15.2").majorVersion(15)
                    .build();
            withoutNotes.setId(UUID.randomUUID());
            when(releaseRepository.findAllByMajorVersionIn(Set.of(15))).thenReturn(List.of(withoutNotes));
            when(cveRepository.findAllByReleaseIdIn(List.of(withoutNotes.getId()))).thenReturn(List.of());

            // Act
            List<AppleSecurityReleaseFixedCvesEntry> entries = service.listFixedCvesOfMajorVersions(Set.of(15));

            // Assert: the empty list does not claim the release fixes nothing.
            assertThat(entries).containsExactly(new AppleSecurityReleaseFixedCvesEntry("15.2", false, List.of()));
        }

        @Test
        @DisplayName("No major version reads nothing and answers no release")
        void noMajorVersion_readsNothing() {
            // Act
            List<AppleSecurityReleaseFixedCvesEntry> entries = service.listFixedCvesOfMajorVersions(Set.of());

            // Assert
            assertThat(entries).isEmpty();
            verifyNoInteractions(releaseRepository, cveRepository);
        }

        @Test
        @DisplayName("A major version without a stored release reads no CVEs and answers no release")
        void noStoredRelease_readsNoCves() {
            // Arrange: macOS 27 has no stored release yet.
            when(releaseRepository.findAllByMajorVersionIn(Set.of(27))).thenReturn(List.of());

            // Act
            List<AppleSecurityReleaseFixedCvesEntry> entries = service.listFixedCvesOfMajorVersions(Set.of(27));

            // Assert
            assertThat(entries).isEmpty();
            verifyNoInteractions(cveRepository);
        }
    }
}
