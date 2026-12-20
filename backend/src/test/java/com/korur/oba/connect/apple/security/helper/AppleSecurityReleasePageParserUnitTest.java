package com.korur.oba.connect.apple.security.helper;

// 1. Framework-level
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

// 2. Third-party
import tools.jackson.databind.json.JsonMapper;

// 3. Java SDK
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;

// 4. Internal
import com.korur.oba.connect.apple.security.AppleSecurityFixtures;
import com.korur.oba.connect.apple.security.constant.AppleSecurityReleaseConstant;
import com.korur.oba.connect.apple.security.dto.AppleSecurityReleaseEntry;
import com.korur.oba.connect.apple.security.dto.api.GdmfPmvResponse;

/**
 * Pins how Apple's recorded pages and feed are read, and that anything not in Apple's exact shape
 * is left out instead of guessed.
 */
@DisplayName("Reading Apple's security pages and update feed")
class AppleSecurityReleasePageParserUnitTest {

    @Nested
    @DisplayName("Reading the macOS releases of the security releases page")
    class ReadMacosReleases {

        @Test
        @DisplayName("Only macOS releases are read, newest first, with their date and notes address")
        void recordedPage_readsTheMacosReleases() {
            // Arrange: the recorded page with iOS, Safari, Xcode and security update rows among the macOS ones.
            String page = AppleSecurityFixtures.read(AppleSecurityFixtures.RELEASES_PAGE);

            // Act: read the releases.
            List<AppleSecurityReleaseEntry> releases = AppleSecurityReleasePageParser.readMacosReleases(page);

            // Assert: the six macOS releases in the page's order.
            List<String> versions = new ArrayList<>();
            for (AppleSecurityReleaseEntry release : releases) {
                versions.add(release.productVersion());
            }
            assertThat(versions).containsExactly("27.3", "26.7.4", "15.8.4", "27.0.1", "27.0", "14.8.9");
            assertThat(releases.get(1)).isEqualTo(new AppleSecurityReleaseEntry("26.7.4", 26,
                    LocalDate.of(2026, 12, 14), "https://support.apple.com/en-us/150144"));
        }

        @Test
        @DisplayName("A release without published CVE entries is read without a notes address")
        void releaseWithoutNotes_hasNoNotesAddress() {
            // Arrange: the recorded page, where 27.0.1 has no published CVE entries.
            String page = AppleSecurityFixtures.read(AppleSecurityFixtures.RELEASES_PAGE);

            // Act: read the releases.
            List<AppleSecurityReleaseEntry> releases = AppleSecurityReleasePageParser.readMacosReleases(page);

            // Assert: 27.0.1 has no notes address.
            assertThat(releases.get(3).productVersion()).isEqualTo("27.0.1");
            assertThat(releases.get(3).advisoryUrl()).isNull();
        }

        @Test
        @DisplayName("A bare major release is stored as the version a Mac reports")
        void bareMajorRelease_getsTheZeroMinorVersion() {
            // Arrange: the recorded page names macOS Golden Gate 27.
            String page = AppleSecurityFixtures.read(AppleSecurityFixtures.RELEASES_PAGE);

            // Act: read the releases.
            List<AppleSecurityReleaseEntry> releases = AppleSecurityReleasePageParser.readMacosReleases(page);

            // Assert: it is read as 27.0 of major version 27.
            assertThat(releases.get(4).productVersion()).isEqualTo("27.0");
            assertThat(releases.get(4).majorVersion()).isEqualTo(27);
        }

        @Test
        @DisplayName("Foreign links, impossible dates and malformed versions are never taken")
        void hostilePage_keepsOnlyWellFormedRowsWithoutForeignLinks() {
            // Arrange: a page with foreign links, bad dates, bad versions and a short row.
            String page = AppleSecurityFixtures.read(AppleSecurityFixtures.RELEASES_PAGE_HOSTILE);

            // Act: read the releases.
            List<AppleSecurityReleaseEntry> releases = AppleSecurityReleasePageParser.readMacosReleases(page);

            // Assert: only well-formed rows remain, and none carries a link off Apple's support site.
            List<String> versions = new ArrayList<>();
            for (AppleSecurityReleaseEntry release : releases) {
                versions.add(release.productVersion());
                assertThat(release.advisoryUrl()).isNull();
            }
            assertThat(versions).containsExactly("26.7.4", "15.8.4", "14.8.9", "26.10");
        }

        @Test
        @DisplayName("A page that is not Apple's table reads no release")
        void pageWithoutTable_readsNothing() {
            // Act: read a page without a table.
            List<AppleSecurityReleaseEntry> releases =
                    AppleSecurityReleasePageParser.readMacosReleases("<html><body>Maintenance</body></html>");

            // Assert: nothing is read.
            assertThat(releases).isEmpty();
        }
    }

    @Nested
    @DisplayName("Reading the CVEs of a security notes page")
    class ReadCveIds {

        @Test
        @DisplayName("Every CVE the recorded notes name is read once, sorted")
        void recordedNotes_readsEveryCve() {
            // Arrange: the recorded notes of macOS Tahoe 26.7.4, trimmed to four entries.
            String page = AppleSecurityFixtures.read(AppleSecurityFixtures.RELEASE_NOTES_PAGE);

            // Act: read the CVEs.
            Set<String> cveIds = AppleSecurityReleasePageParser.readCveIds(page);

            // Assert: the four CVE ids.
            assertThat(cveIds).containsExactly("CVE-2026-112439", "CVE-2026-113928", "CVE-2026-132306",
                    "CVE-2026-145419");
        }

        @Test
        @DisplayName("Reading stops one past the limit, so an endless page cannot exhaust memory")
        void pageOverTheLimit_stopsOnePastTheLimit() {
            // Arrange: a page naming far more CVEs than any release fixes.
            StringBuilder page = new StringBuilder("<p>");
            for (int index = 0; index < AppleSecurityReleaseConstant.MAX_CVES_PER_RELEASE * 2; index++) {
                page.append("CVE-2026-").append(100000 + index).append(' ');
            }

            // Act: read the CVEs.
            Set<String> cveIds = AppleSecurityReleasePageParser.readCveIds(page.toString());

            // Assert: one more than the limit, which the validator refuses.
            assertThat(cveIds).hasSize(AppleSecurityReleaseConstant.MAX_CVES_PER_RELEASE + 1);
        }
    }

    @Nested
    @DisplayName("Reading the current builds of the update feed")
    class ReadMacosBuilds {

        @Test
        @DisplayName("The build of every current macOS release is read, keyed by version")
        void recordedFeed_readsEveryMacosBuild() {
            // Arrange: the recorded feed.
            GdmfPmvResponse feed = JsonMapper.builder().build()
                    .readValue(AppleSecurityFixtures.read(AppleSecurityFixtures.UPDATE_FEED), GdmfPmvResponse.class);

            // Act: read the builds.
            Map<String, String> builds = AppleSecurityReleasePageParser.readMacosBuilds(feed);

            // Assert: seven macOS builds, and no iOS one.
            assertThat(builds).hasSize(7).containsEntry("26.7.4", "25G429").containsEntry("27.3", "26C62")
                    .doesNotContainKey("17.7.11");
        }

        @Test
        @DisplayName("Malformed versions and builds are left out, and the first of a repeated version is kept")
        void malformedEntries_areLeftOut() {
            // Arrange: a feed with a malformed version, a malformed build, missing fields and a repeat.
            GdmfPmvResponse feed = new GdmfPmvResponse(new GdmfPmvResponse.AssetSets(List.of(
                    new GdmfPmvResponse.Asset("26.7.4", "25G429"),
                    new GdmfPmvResponse.Asset("26.7.4", "25G999"),
                    new GdmfPmvResponse.Asset("26.7.4; DROP", "25G1"),
                    new GdmfPmvResponse.Asset("15.8.4", "<script>"),
                    new GdmfPmvResponse.Asset(null, "24H326"))));

            // Act: read the builds.
            Map<String, String> builds = AppleSecurityReleasePageParser.readMacosBuilds(feed);

            // Assert: only the first well-formed entry.
            assertThat(builds).containsExactly(Map.entry("26.7.4", "25G429"));
        }

        @Test
        @DisplayName("A feed without macOS releases reads no build")
        void feedWithoutMacos_readsNothing() {
            // Act: read a feed without asset sets.
            Map<String, String> builds = AppleSecurityReleasePageParser.readMacosBuilds(new GdmfPmvResponse(null));

            // Assert: nothing is read.
            assertThat(builds).isEmpty();
        }
    }
}
