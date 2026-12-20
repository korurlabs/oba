package com.korur.oba.connect.apple.security.service.impl;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Limit;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anySet;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

// 3. Java SDK
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

// 4. Internal
import com.korur.oba.connect.apple.helper.AppleErrorTranslator;
import com.korur.oba.connect.apple.security.client.AppleSecurityReleaseClient;
import com.korur.oba.connect.apple.security.constant.AppleSecurityReleaseConstant;
import com.korur.oba.connect.apple.security.dto.AppleSecurityReleaseEntry;
import com.korur.oba.connect.apple.security.entity.AppleSecurityRelease;
import com.korur.oba.connect.apple.security.repository.AppleSecurityReleaseRepository;
import com.korur.oba.connect.apple.security.service.AppleSecurityReleaseService;
import com.korur.oba.dojo.exception.internal.infrastructure.BadGatewayException;
import com.korur.oba.dojo.logging.service.LoggingService;

/**
 * Pins how one import run reacts to Apple: without the releases page nothing is stored, without the
 * update feed the releases are still stored, and one failing notes page does not stop the others.
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("Importing Apple's security releases")
class AppleSecurityReleaseImportServiceImplUnitTest {

    private static final Instant NOW = Instant.parse("2026-12-20T06:00:00Z");
    // A year back for the release date, a week back for the last read.
    private static final LocalDate RELEASED_SINCE = LocalDate.of(2025, 12, 20);
    private static final Instant READ_BEFORE = Instant.parse("2026-12-13T06:00:00Z");

    private static final List<AppleSecurityReleaseEntry> RELEASES = List.of(new AppleSecurityReleaseEntry("26.7.4",
            26, LocalDate.of(2026, 12, 14), "https://support.apple.com/en-us/150144"));

    @Mock
    private AppleSecurityReleaseClient client;

    @Mock
    private AppleSecurityReleaseService releaseService;

    @Mock
    private AppleSecurityReleaseRepository releaseRepository;

    @Mock
    private LoggingService loggingService;

    private AppleSecurityReleaseImportServiceImpl service;

    @BeforeEach
    void setUp() {
        service = new AppleSecurityReleaseImportServiceImpl(client, releaseService, releaseRepository,
                Clock.fixed(NOW, ZoneOffset.UTC), loggingService);
    }

    private static AppleSecurityRelease awaiting(String productVersion, String advisoryUrl) {
        return AppleSecurityRelease.builder().id(UUID.randomUUID()).productVersion(productVersion)
                .advisoryUrl(advisoryUrl).build();
    }

    @Nested
    @DisplayName("Running one import")
    class ImportReleases {

        @Test
        @DisplayName("The releases and builds are stored, then the CVEs of each waiting release")
        void everythingAnswers_storesReleasesThenCves() {
            // Arrange: Apple answers everything, and one release waits for its CVEs.
            AppleSecurityRelease waiting = awaiting("26.7.4", "https://support.apple.com/en-us/150144");
            when(client.fetchMacosReleases()).thenReturn(RELEASES);
            when(client.fetchCurrentMacosBuilds()).thenReturn(Map.of("26.7.4", "25G429"));
            when(releaseRepository.findAllWithNotesToRead(RELEASED_SINCE, READ_BEFORE,
                    Limit.of(AppleSecurityReleaseConstant.MAX_ADVISORIES_PER_RUN))).thenReturn(List.of(waiting));
            when(client.fetchReleaseCves("26.7.4", waiting.getAdvisoryUrl())).thenReturn(Set.of("CVE-2026-145419"));

            // Act: run the import.
            service.importReleases();

            // Assert: the releases with their builds, then the CVEs of the waiting release.
            verify(releaseService).storeReleases(RELEASES, Map.of("26.7.4", "25G429"));
            verify(releaseService).storeCves(waiting.getId(), Set.of("CVE-2026-145419"));
        }

        @Test
        @DisplayName("Without the releases page the run stops and stores nothing")
        void releasesPageFails_storesNothing() {
            // Arrange: Apple's releases page cannot be reached.
            when(client.fetchMacosReleases()).thenThrow(AppleErrorTranslator.unreachable());

            // Act and Assert: the run fails with APL_UPS_001 and nothing is stored.
            assertThatThrownBy(() -> service.importReleases()).isInstanceOf(BadGatewayException.class)
                    .hasFieldOrPropertyWithValue("errorCode", "APL_UPS_001");
            verifyNoInteractions(releaseService);
        }

        @Test
        @DisplayName("Without the update feed the releases are still stored, without builds")
        void updateFeedFails_storesReleasesWithoutBuilds() {
            // Arrange: the update feed cannot be read.
            when(client.fetchMacosReleases()).thenReturn(RELEASES);
            when(client.fetchCurrentMacosBuilds()).thenThrow(AppleErrorTranslator.unreadable());

            // Act: run the import.
            service.importReleases();

            // Assert: the releases are stored without builds.
            verify(releaseService).storeReleases(RELEASES, Map.of());
        }

        @Test
        @DisplayName("A failing notes page leaves its release waiting and the next one is still imported")
        void notesPageFails_nextReleaseIsStillImported() {
            // Arrange: three releases wait; the first's notes cannot be reached, the second's store fails
            // unexpectedly, and the third imports.
            AppleSecurityRelease failing = awaiting("26.7.4", "https://support.apple.com/en-us/150144");
            AppleSecurityRelease broken = awaiting("15.8.4", "https://support.apple.com/en-us/150145");
            AppleSecurityRelease working = awaiting("14.8.9", "https://support.apple.com/en-us/150146");
            when(client.fetchMacosReleases()).thenReturn(RELEASES);
            when(client.fetchCurrentMacosBuilds()).thenReturn(Map.of());
            when(releaseRepository.findAllWithNotesToRead(eq(RELEASED_SINCE), eq(READ_BEFORE),
                    any(Limit.class))).thenReturn(List.of(failing, broken, working));
            when(client.fetchReleaseCves("26.7.4", failing.getAdvisoryUrl())).thenThrow(AppleErrorTranslator.unreachable());
            when(client.fetchReleaseCves("15.8.4", broken.getAdvisoryUrl())).thenReturn(Set.of("CVE-2026-1"));
            when(releaseService.storeCves(broken.getId(), Set.of("CVE-2026-1"))).thenThrow(new IllegalStateException());
            when(client.fetchReleaseCves("14.8.9", working.getAdvisoryUrl())).thenReturn(Set.of("CVE-2026-145419"));

            // Act: run the import.
            service.importReleases();

            // Assert: the first is not stored, and the third still is.
            verify(releaseService, never()).storeCves(eq(failing.getId()), anySet());
            verify(releaseService).storeCves(working.getId(), Set.of("CVE-2026-145419"));
        }
    }
}
