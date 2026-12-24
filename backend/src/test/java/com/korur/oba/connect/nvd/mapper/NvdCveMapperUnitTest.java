package com.korur.oba.connect.nvd.mapper;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;

// 3. Java SDK
import java.time.Instant;
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.connect.nvd.dto.NvdAffectedVersion;
import com.korur.oba.connect.nvd.dto.NvdApplicationCveEntry;
import com.korur.oba.connect.nvd.dto.NvdApplicationCvesEntry;
import com.korur.oba.connect.nvd.dto.projection.NvdApplicationCveProjection;
import com.korur.oba.connect.nvd.entity.NvdCpeProduct;
import com.korur.oba.dojo.logging.service.LoggingService;

/**
 * Purpose:
 * Pins how the stored feed becomes the entries other domains read: every field copied, each affected version under
 * its own application, the import time passed on, and an application whose import has not reached the present
 * marked not imported.
 *
 * Bigger picture:
 * Kazan's device check judges Macs from these entries; a field lost here would hide or invent a CVE.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-24
 * @updated 2026-12-24
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("Mapping the NVD application CVE feed")
class NvdCveMapperUnitTest {

    // Takes the logs, which the tests do not check.
    @Mock
    private LoggingService loggingService;

    // The mapper under test.
    private NvdCveMapper mapper;

    /**
     * Purpose:
     * Builds the mapper over the mocked logging.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-24
     * @updated 2026-12-24
     */
    @BeforeEach
    void setUp() {
        mapper = new NvdCveMapper(loggingService);
    }

    /**
     * Purpose:
     * Builds one affected version as the joined query answers it.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-24
     * @updated 2026-12-24
     */
    private static NvdApplicationCveProjection aRow(UUID productId, String cveId, String exactVersion,
                                                    String startIncluding, String startExcluding,
                                                    String endIncluding, String endExcluding) {
        return new NvdApplicationCveProjection() {
            @Override
            public UUID getProductId() {
                return productId;
            }

            @Override
            public String getCveId() {
                return cveId;
            }

            @Override
            public String getExactVersion() {
                return exactVersion;
            }

            @Override
            public String getVersionStartIncluding() {
                return startIncluding;
            }

            @Override
            public String getVersionStartExcluding() {
                return startExcluding;
            }

            @Override
            public String getVersionEndIncluding() {
                return endIncluding;
            }

            @Override
            public String getVersionEndExcluding() {
                return endExcluding;
            }
        };
    }

    /**
     * Purpose:
     * Putting the applications of the feed together with their CVEs.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-24
     * @updated 2026-12-24
     */
    @Nested
    @DisplayName("Putting each application of the feed together with its CVEs")
    class ToApplicationCvesEntries {

        @Test
        @DisplayName("Every field of an affected version is copied under its own application")
        void affectedVersions_areCopiedUnderTheirApplication() {
            // Arrange: Chrome has a range and an exact version, Firefox one range with the other two bounds.
            NvdCpeProduct chrome = NvdCpeProduct.builder().id(UUID.randomUUID()).bundleId("com.google.Chrome")
                    .cvesModifiedThrough(Instant.parse("2026-12-20T00:00:00Z")).cvesImportComplete(true).build();
            NvdCpeProduct firefox = NvdCpeProduct.builder().id(UUID.randomUUID()).bundleId("org.mozilla.firefox")
                    .cvesModifiedThrough(Instant.parse("2026-12-21T00:00:00Z")).cvesImportComplete(true).build();
            List<NvdApplicationCveProjection> rows = List.of(
                    aRow(chrome.getId(), "CVE-2026-0001", null, "120.0", null, null, "120.0.6099.71"),
                    aRow(firefox.getId(), "CVE-2026-0002", null, null, "115.0", "121.0.1", null),
                    aRow(chrome.getId(), "CVE-2026-0003", "119.0.6045.105", null, null, null, null));

            // Act: the feed is mapped.
            List<NvdApplicationCvesEntry> entries = mapper.toApplicationCvesEntries(List.of(chrome, firefox), rows);

            // Assert: each application keeps its bundle id, its import state and time, and exactly its own versions.
            assertThat(entries).containsExactly(
                    new NvdApplicationCvesEntry("com.google.Chrome", true,
                            Instant.parse("2026-12-20T00:00:00Z"), List.of(
                            new NvdApplicationCveEntry("CVE-2026-0001",
                                    new NvdAffectedVersion(null, "120.0", null, null, "120.0.6099.71")),
                            new NvdApplicationCveEntry("CVE-2026-0003",
                                    new NvdAffectedVersion("119.0.6045.105", null, null, null, null)))),
                    new NvdApplicationCvesEntry("org.mozilla.firefox", true,
                            Instant.parse("2026-12-21T00:00:00Z"), List.of(
                            new NvdApplicationCveEntry("CVE-2026-0002",
                                    new NvdAffectedVersion(null, null, "115.0", "121.0.1", null)))));
        }

        @Test
        @DisplayName("An application never imported is marked not imported, with no CVE")
        void neverImportedApplication_isMarkedNotImported() {
            // Arrange: iTerm2 was never imported and has no affected version.
            NvdCpeProduct iterm = NvdCpeProduct.builder().id(UUID.randomUUID()).bundleId("com.googlecode.iterm2")
                    .build();

            // Act: the feed is mapped.
            List<NvdApplicationCvesEntry> entries = mapper.toApplicationCvesEntries(List.of(iterm), List.of());

            // Assert: the entry says the empty list is not a clean bill and has no import time.
            assertThat(entries).containsExactly(new NvdApplicationCvesEntry("com.googlecode.iterm2", false,
                    null, List.of()));
        }

        @Test
        @DisplayName("An imported application without CVEs is imported with an empty list")
        void importedApplicationWithoutCves_isImportedWithNoCve() {
            // Arrange: 1Password was imported and NVD lists no CVE for it.
            NvdCpeProduct onePassword = NvdCpeProduct.builder().id(UUID.randomUUID())
                    .bundleId("com.1password.1password").cvesModifiedThrough(Instant.parse("2026-12-22T00:00:00Z"))
                    .cvesImportComplete(true).build();

            // Act: the feed is mapped.
            List<NvdApplicationCvesEntry> entries = mapper.toApplicationCvesEntries(List.of(onePassword),
                    List.of());

            // Assert: the application is known to have no CVE.
            assertThat(entries).containsExactly(new NvdApplicationCvesEntry("com.1password.1password", true,
                    Instant.parse("2026-12-22T00:00:00Z"), List.of()));
        }

        @Test
        @DisplayName("An application imported only through its first window is not imported, with what it stored")
        void importStoppedBeforeThePresent_isNotImported() {
            // Arrange: Chrome's first import stored its oldest window and stopped before the newer ones.
            NvdCpeProduct chrome = NvdCpeProduct.builder().id(UUID.randomUUID()).bundleId("com.google.Chrome")
                    .cvesModifiedThrough(Instant.parse("2026-04-20T00:00:00Z")).cvesImportComplete(false).build();
            List<NvdApplicationCveProjection> rows = List.of(
                    aRow(chrome.getId(), "CVE-2026-0001", null, null, null, null, "120.0.6099.71"));

            // Act: the feed is mapped.
            List<NvdApplicationCvesEntry> entries = mapper.toApplicationCvesEntries(List.of(chrome), rows);

            // Assert: the stored CVE is listed, but the list is not a clean bill for the newer versions.
            assertThat(entries).containsExactly(new NvdApplicationCvesEntry("com.google.Chrome", false,
                    Instant.parse("2026-04-20T00:00:00Z"), List.of(
                    new NvdApplicationCveEntry("CVE-2026-0001",
                            new NvdAffectedVersion(null, null, null, null, "120.0.6099.71")))));
        }

        @Test
        @DisplayName("An application whose first window stopped halfway is not imported, with the pages it stored")
        void firstWindowStoppedHalfway_isNotImportedWithStoredCves() {
            // Arrange: Zoom has no import time, but one page of its first window was stored.
            NvdCpeProduct zoom = NvdCpeProduct.builder().id(UUID.randomUUID()).bundleId("us.zoom.xos").build();
            List<NvdApplicationCveProjection> rows = List.of(
                    aRow(zoom.getId(), "CVE-2026-0004", "6.2.11", null, null, null, null));

            // Act: the feed is mapped.
            List<NvdApplicationCvesEntry> entries = mapper.toApplicationCvesEntries(List.of(zoom), rows);

            // Assert: the partial list is kept as stored and marked not imported.
            assertThat(entries).containsExactly(new NvdApplicationCvesEntry("us.zoom.xos", false, null, List.of(
                    new NvdApplicationCveEntry("CVE-2026-0004",
                            new NvdAffectedVersion("6.2.11", null, null, null, null)))));
        }
    }
}
