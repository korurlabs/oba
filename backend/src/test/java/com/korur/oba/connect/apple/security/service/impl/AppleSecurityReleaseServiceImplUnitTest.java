package com.korur.oba.connect.apple.security.service.impl;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

// 3. Java SDK
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

// 4. Internal
import com.korur.oba.connect.apple.security.constant.AppleSecurityReleaseConstant;
import com.korur.oba.connect.apple.security.dto.AppleSecurityReleaseEntry;
import com.korur.oba.connect.apple.security.entity.AppleSecurityRelease;
import com.korur.oba.connect.apple.security.entity.AppleSecurityReleaseCve;
import com.korur.oba.connect.apple.security.repository.AppleSecurityReleaseCveRepository;
import com.korur.oba.connect.apple.security.repository.AppleSecurityReleaseRepository;
import com.korur.oba.dojo.logging.service.LoggingService;

/**
 * Pins that storing Apple's releases and CVEs is idempotent: a release or CVE already stored is never
 * stored again, and every write takes the import lock before it reads.
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("Storing Apple's security releases")
class AppleSecurityReleaseServiceImplUnitTest {

    private static final Instant NOW = Instant.parse("2026-12-20T06:00:00Z");
    private static final String NOTES_URL = "https://support.apple.com/en-us/150144";

    @Mock
    private AppleSecurityReleaseRepository releaseRepository;

    @Mock
    private AppleSecurityReleaseCveRepository cveRepository;

    @Mock
    private LoggingService loggingService;

    private AppleSecurityReleaseServiceImpl service;

    @BeforeEach
    void setUp() {
        service = new AppleSecurityReleaseServiceImpl(releaseRepository, cveRepository,
                Clock.fixed(NOW, ZoneOffset.UTC), loggingService);
    }

    private static AppleSecurityReleaseEntry tahoe(String advisoryUrl) {
        return new AppleSecurityReleaseEntry("26.7.4", 26, LocalDate.of(2026, 12, 14), advisoryUrl);
    }

    @Nested
    @DisplayName("Storing the releases")
    class StoreReleases {

        @Test
        @DisplayName("A new release is stored with its build after the import lock is taken")
        void newRelease_isStoredWithItsBuild() {
            // Arrange: nothing is stored yet.
            when(releaseRepository.findAllByProductVersionIn(anyCollection())).thenReturn(List.of());

            // Act: store one release with its build.
            int added = service.storeReleases(List.of(tahoe(NOTES_URL)), Map.of("26.7.4", "25G429"));

            // Assert: the lock is taken before the read, and the release is saved with its build.
            assertThat(added).isEqualTo(1);
            InOrder order = inOrder(releaseRepository);
            order.verify(releaseRepository).lockImport(AppleSecurityReleaseConstant.IMPORT_LOCK_KEY);
            order.verify(releaseRepository).findAllByProductVersionIn(anyCollection());
            @SuppressWarnings("unchecked")
            ArgumentCaptor<List<AppleSecurityRelease>> saved = ArgumentCaptor.forClass(List.class);
            verify(releaseRepository).saveAll(saved.capture());
            assertThat(saved.getValue()).singleElement().satisfies(release -> {
                assertThat(release.getProductVersion()).isEqualTo("26.7.4");
                assertThat(release.getMajorVersion()).isEqualTo(26);
                assertThat(release.getBuildVersion()).isEqualTo("25G429");
                assertThat(release.getAdvisoryUrl()).isEqualTo(NOTES_URL);
            });
        }

        @Test
        @DisplayName("A release already stored is not stored again, and gets the build Apple now gives")
        void knownRelease_isNotStoredAgainButGetsItsBuild() {
            // Arrange: the release is stored without a build.
            AppleSecurityRelease known = AppleSecurityRelease.builder().id(UUID.randomUUID()).productVersion("26.7.4")
                    .majorVersion(26).releaseDate(LocalDate.of(2026, 12, 14)).advisoryUrl(NOTES_URL).build();
            when(releaseRepository.findAllByProductVersionIn(anyCollection())).thenReturn(List.of(known));

            // Act: store the same release again, now with a build.
            int added = service.storeReleases(List.of(tahoe(NOTES_URL)), Map.of("26.7.4", "25G429"));

            // Assert: nothing new is saved, and the stored row has the build.
            assertThat(added).isZero();
            verify(releaseRepository).saveAll(List.of());
            assertThat(known.getBuildVersion()).isEqualTo("25G429");
        }

        @Test
        @DisplayName("A build is kept when the feed no longer lists the release")
        void releaseLeftTheFeed_keepsItsBuild() {
            // Arrange: the release is stored with its build.
            AppleSecurityRelease known = AppleSecurityRelease.builder().productVersion("26.7.4").majorVersion(26)
                    .buildVersion("25G429").releaseDate(LocalDate.of(2026, 12, 14)).build();
            when(releaseRepository.findAllByProductVersionIn(anyCollection())).thenReturn(List.of(known));

            // Act: store it again without builds.
            service.storeReleases(List.of(tahoe(null)), Map.of());

            // Assert: the build stays.
            assertThat(known.getBuildVersion()).isEqualTo("25G429");
        }

        @Test
        @DisplayName("A release whose notes Apple linked later gets the notes address")
        void notesLinkedLater_fillsTheNotesAddress() {
            // Arrange: the release is stored without a notes address.
            AppleSecurityRelease known = AppleSecurityRelease.builder().productVersion("26.7.4").majorVersion(26)
                    .releaseDate(LocalDate.of(2026, 12, 14)).build();
            when(releaseRepository.findAllByProductVersionIn(anyCollection())).thenReturn(List.of(known));

            // Act: store it again, now with its notes address.
            service.storeReleases(List.of(tahoe(NOTES_URL)), Map.of());

            // Assert: the address is filled, so its CVEs are read next.
            assertThat(known.getAdvisoryUrl()).isEqualTo(NOTES_URL);
        }
    }

    @Nested
    @DisplayName("Storing the CVEs of a release")
    class StoreCves {

        @Test
        @DisplayName("The CVEs are stored and the release is marked imported")
        void releaseAwaitingCves_storesThemAndMarksIt() {
            // Arrange: the release waits for its CVEs.
            UUID releaseId = UUID.randomUUID();
            AppleSecurityRelease release = AppleSecurityRelease.builder().id(releaseId).productVersion("26.7.4")
                    .advisoryUrl(NOTES_URL).build();
            when(releaseRepository.findById(releaseId)).thenReturn(Optional.of(release));

            // Act: store two CVEs.
            int stored = service.storeCves(releaseId, Set.of("CVE-2026-145419", "CVE-2026-112439"));

            // Assert: both are saved for the release, and it is marked at the clock's time.
            assertThat(stored).isEqualTo(2);
            @SuppressWarnings("unchecked")
            ArgumentCaptor<List<AppleSecurityReleaseCve>> saved = ArgumentCaptor.forClass(List.class);
            verify(cveRepository).saveAll(saved.capture());
            assertThat(saved.getValue()).hasSize(2).allSatisfy(cve -> assertThat(cve.getReleaseId()).isEqualTo(releaseId));
            assertThat(release.getCvesImportedAt()).isEqualTo(NOW);
            verify(releaseRepository).lockImport(AppleSecurityReleaseConstant.IMPORT_LOCK_KEY);
        }

        @Test
        @DisplayName("A later read that lists one more CVE stores only that one and marks the release again")
        void laterReadWithOneMoreCve_storesOnlyThatOne() {
            // Arrange: the release was read before and has one CVE stored.
            UUID releaseId = UUID.randomUUID();
            AppleSecurityRelease release = AppleSecurityRelease.builder().id(releaseId).productVersion("26.7.4")
                    .advisoryUrl(NOTES_URL).cvesImportedAt(NOW.minusSeconds(8 * 24 * 3600)).build();
            when(releaseRepository.findById(releaseId)).thenReturn(Optional.of(release));
            when(cveRepository.findAllByReleaseId(releaseId)).thenReturn(List.of(
                    AppleSecurityReleaseCve.builder().releaseId(releaseId).cveId("CVE-2026-145419").build()));

            // Act: the notes now list the stored CVE and an added one.
            int stored = service.storeCves(releaseId, Set.of("CVE-2026-145419", "CVE-2026-112439"));

            // Assert: only the added CVE is saved, and the release is marked at the clock's time.
            assertThat(stored).isEqualTo(1);
            @SuppressWarnings("unchecked")
            ArgumentCaptor<List<AppleSecurityReleaseCve>> saved = ArgumentCaptor.forClass(List.class);
            verify(cveRepository).saveAll(saved.capture());
            assertThat(saved.getValue()).singleElement()
                    .extracting(AppleSecurityReleaseCve::getCveId).isEqualTo("CVE-2026-112439");
            assertThat(release.getCvesImportedAt()).isEqualTo(NOW);
        }

        @Test
        @DisplayName("CVEs another pod already stored are not stored twice")
        void cvesAlreadyStored_storesNothingNew() {
            // Arrange: another pod stored the CVE meanwhile.
            UUID releaseId = UUID.randomUUID();
            AppleSecurityRelease release = AppleSecurityRelease.builder().id(releaseId)
                    .cvesImportedAt(NOW.minusSeconds(5)).build();
            when(releaseRepository.findById(releaseId)).thenReturn(Optional.of(release));
            when(cveRepository.findAllByReleaseId(releaseId)).thenReturn(List.of(
                    AppleSecurityReleaseCve.builder().releaseId(releaseId).cveId("CVE-2026-145419").build()));

            // Act: store the same CVE again.
            int stored = service.storeCves(releaseId, Set.of("CVE-2026-145419"));

            // Assert: nothing new is saved, and the lock was taken before the stored CVEs were read.
            assertThat(stored).isZero();
            @SuppressWarnings("unchecked")
            ArgumentCaptor<List<AppleSecurityReleaseCve>> saved = ArgumentCaptor.forClass(List.class);
            verify(cveRepository).saveAll(saved.capture());
            assertThat(saved.getValue()).isEmpty();
            InOrder order = inOrder(releaseRepository, cveRepository);
            order.verify(releaseRepository).lockImport(AppleSecurityReleaseConstant.IMPORT_LOCK_KEY);
            order.verify(cveRepository).findAllByReleaseId(releaseId);
        }

        @Test
        @DisplayName("A release that no longer exists stores nothing")
        void releaseGone_storesNothing() {
            // Arrange: the release is gone.
            UUID releaseId = UUID.randomUUID();
            when(releaseRepository.findById(releaseId)).thenReturn(Optional.empty());

            // Act: store its CVEs.
            int stored = service.storeCves(releaseId, Set.of("CVE-2026-145419"));

            // Assert: nothing is saved.
            assertThat(stored).isZero();
            verify(cveRepository, never()).saveAll(anyCollection());
        }
    }
}
