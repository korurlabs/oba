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
import java.time.LocalDate;
import java.util.List;
import java.util.Set;

// 4. Internal
import com.korur.oba.connect.apple.security.dto.AppleSecurityReleaseEntry;
import com.korur.oba.connect.apple.security.entity.AppleSecurityRelease;
import com.korur.oba.connect.apple.security.mapper.AppleSecurityReleaseMapper;
import com.korur.oba.connect.apple.security.repository.AppleSecurityReleaseRepository;
import com.korur.oba.dojo.logging.service.LoggingService;

/**
 * Pins the read of Apple's security releases: every stored release of the asked major versions is answered, mapped
 * field by field, and an empty ask reads nothing.
 */
@DisplayName("Reading Apple's security releases")
class AppleSecurityReleaseQueryServiceImplUnitTest {

    private final AppleSecurityReleaseRepository releaseRepository = mock(AppleSecurityReleaseRepository.class);

    private final AppleSecurityReleaseQueryServiceImpl service = new AppleSecurityReleaseQueryServiceImpl(
            releaseRepository, new AppleSecurityReleaseMapper(mock(LoggingService.class)),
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
}
