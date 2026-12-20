package com.korur.oba.connect.apple.security.helper;

// 2. Third-party
import org.jsoup.Jsoup;
import org.jsoup.nodes.Element;
import org.jsoup.select.Elements;

// 3. Java SDK
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;

// 4. Internal
import com.korur.oba.connect.apple.security.constant.AppleSecurityReleaseConstant;
import com.korur.oba.connect.apple.security.dto.AppleSecurityReleaseEntry;
import com.korur.oba.connect.apple.security.dto.api.GdmfPmvResponse;

/**
 * Reads the macOS releases and their CVEs out of Apple's pages and the builds out of Apple's update
 * feed. Everything Apple sends is untrusted text: a row, link, date, version or build that does not
 * have the exact shape Apple publishes is left out, never guessed, and every list is bounded.
 * Advisory links are rebuilt from their numeric id on Apple's host, so a link in the page can never
 * send a later request anywhere else.
 */
public final class AppleSecurityReleasePageParser {

    private AppleSecurityReleasePageParser() {
        throw new UnsupportedOperationException("Utility class should not be instantiated");
    }

    /**
     * Reads the macOS releases of the security releases page, in the page's order, newest first.
     * A version listed twice keeps its first row.
     *
     * @param html the page
     * @return the releases, at most one more than {@link AppleSecurityReleaseConstant#MAX_RELEASES_PER_PAGE}
     */
    public static List<AppleSecurityReleaseEntry> readMacosReleases(String html) {
        // Read the rows of the page's release tables.
        Elements rows = Jsoup.parse(html).select(AppleSecurityReleaseConstant.ROW_SELECTOR);
        // Keep each row that names a macOS release with a valid date.
        return selectMacosReleases(rows);
    }

    /**
     * Reads the CVE ids a security notes page names, sorted.
     *
     * @param html the page
     * @return the CVE ids, at most one more than {@link AppleSecurityReleaseConstant#MAX_CVES_PER_RELEASE}
     */
    public static Set<String> readCveIds(String html) {
        // Read the visible text of the page, without markup.
        String text = Jsoup.parse(html).text();
        // Collect every CVE id it names.
        return selectCveIds(text);
    }

    /**
     * Reads the build of each current macOS release of the update feed, keyed by version.
     *
     * @param feed the update feed
     * @return the builds by version
     */
    public static Map<String, String> readMacosBuilds(GdmfPmvResponse feed) {
        // Keep each macOS release whose version and build have Apple's shape.
        return selectMacosBuilds(feed);
    }

    private static List<AppleSecurityReleaseEntry> selectMacosReleases(Elements rows) {
        Map<String, AppleSecurityReleaseEntry> releases = new LinkedHashMap<>();
        for (Element row : rows) {
            if (releases.size() > AppleSecurityReleaseConstant.MAX_RELEASES_PER_PAGE) {
                break;
            }
            Elements cells = row.select(AppleSecurityReleaseConstant.CELL_SELECTOR);
            if (cells.size() != AppleSecurityReleaseConstant.CELLS_PER_ROW) {
                continue;
            }
            Element name = cells.getFirst().selectFirst(AppleSecurityReleaseConstant.NAME_SELECTOR);
            if (name == null) {
                continue;
            }
            Matcher release = AppleSecurityReleaseConstant.MACOS_RELEASE_NAME.matcher(name.text());
            if (!release.matches()) {
                continue;
            }
            LocalDate releaseDate;
            try {
                releaseDate = LocalDate.parse(cells.getLast().text(), AppleSecurityReleaseConstant.RELEASE_DATE_FORMAT);
            } catch (DateTimeParseException exception) {
                // rule-10-no-op -- reason: a row without a valid date is not a release Apple published
                // in the expected shape; it is left out like every other row that does not match.
                continue;
            }
            String productVersion = release.group(1);
            if (!productVersion.contains(AppleSecurityReleaseConstant.VERSION_SEPARATOR)) {
                productVersion = productVersion + AppleSecurityReleaseConstant.BARE_MAJOR_SUFFIX;
            }
            int majorVersion = Integer.parseInt(
                    productVersion.substring(0, productVersion.indexOf(AppleSecurityReleaseConstant.VERSION_SEPARATOR)));
            String advisoryUrl = null;
            Element link = cells.getFirst().selectFirst(AppleSecurityReleaseConstant.LINK_SELECTOR);
            if (link != null) {
                Matcher advisory = AppleSecurityReleaseConstant.ADVISORY_HREF
                        .matcher(link.attr(AppleSecurityReleaseConstant.HREF_ATTRIBUTE));
                if (advisory.matches()) {
                    advisoryUrl = AppleSecurityReleaseConstant.ADVISORY_URL_PREFIX + advisory.group(1);
                }
            }
            if (!releases.containsKey(productVersion) && majorVersion > 0) {
                releases.put(productVersion,
                        new AppleSecurityReleaseEntry(productVersion, majorVersion, releaseDate, advisoryUrl));
            }
        }
        return new ArrayList<>(releases.values());
    }

    private static Set<String> selectCveIds(String text) {
        Set<String> cveIds = new TreeSet<>();
        Matcher cve = AppleSecurityReleaseConstant.CVE_ID.matcher(text);
        while (cve.find() && cveIds.size() <= AppleSecurityReleaseConstant.MAX_CVES_PER_RELEASE) {
            cveIds.add(cve.group());
        }
        return cveIds;
    }

    private static Map<String, String> selectMacosBuilds(GdmfPmvResponse feed) {
        Map<String, String> builds = new LinkedHashMap<>();
        if (feed == null || feed.publicAssetSets() == null || feed.publicAssetSets().macOS() == null) {
            return builds;
        }
        for (GdmfPmvResponse.Asset asset : feed.publicAssetSets().macOS()) {
            if (asset == null || asset.productVersion() == null || asset.build() == null) {
                continue;
            }
            boolean wellFormed = AppleSecurityReleaseConstant.PRODUCT_VERSION.matcher(asset.productVersion()).matches()
                    && AppleSecurityReleaseConstant.BUILD.matcher(asset.build()).matches();
            if (wellFormed && !builds.containsKey(asset.productVersion())) {
                builds.put(asset.productVersion(), asset.build());
            }
        }
        return builds;
    }
}
