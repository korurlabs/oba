package com.korur.oba.connect.nvd.helper;

// 3. Java SDK
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

// 4. Internal
import com.korur.oba.connect.nvd.constant.NvdConstant;
import com.korur.oba.connect.nvd.dto.NvdAffectedVersion;
import com.korur.oba.connect.nvd.dto.NvdCveEntry;
import com.korur.oba.connect.nvd.dto.NvdCvePage;
import com.korur.oba.connect.nvd.dto.NvdCvssScore;
import com.korur.oba.connect.nvd.dto.api.NvdCveApiResponse;
import com.korur.oba.connect.nvd.enums.NvdCvssSeverity;
import com.korur.oba.dojo.exception.internal.infrastructure.ApplicationException;

/**
 * Reads the CVEs of one application out of an NVD answer. Everything NVD sends is untrusted: a CVE
 * whose id, dates, status, score or affected versions do not have the exact shape NVD publishes is
 * left out and named in the page's skipped list, never guessed, so one bad entry costs one CVE and
 * not the page. Only the criteria of the application's own CPE that NVD marks vulnerable become
 * affected versions, and only where they hold on a Mac: a criteria whose target software is another
 * platform, or an AND configuration that pairs the application with operating systems none of which
 * is macOS, affects no Mac and is left out. The operating system itself is never an affected version.
 */
public final class NvdCveParser {

    private NvdCveParser() {
        throw new UnsupportedOperationException("Utility class should not be instantiated");
    }

    /**
     * Reads the CVEs of one page for one application.
     *
     * @param response   NVD's answer
     * @param cpeVendor  the application's CPE vendor
     * @param cpeProduct the application's CPE product
     * @return the CVEs, and the ids of the ones left out
     */
    public static NvdCvePage readPage(NvdCveApiResponse response, String cpeVendor, String cpeProduct) {
        // The start every CPE name of the application has, whatever its version.
        String cpePrefix = NvdConstant.CPE_APPLICATION_PREFIX + cpeVendor + NvdConstant.CPE_SEPARATOR + cpeProduct
                + NvdConstant.CPE_SEPARATOR;
        // Read each CVE of the page, leaving out the malformed ones.
        return selectCves(response, cpePrefix);
    }

    /**
     * Reads one CVE, or refuses it when a field is missing or out of NVD's shape.
     *
     * @param cve       the CVE as NVD sent it
     * @param cpePrefix the start of the application's CPE names
     * @return the CVE with the versions of the application it affects
     */
    public static NvdCveEntry readCve(NvdCveApiResponse.Cve cve, String cpePrefix) {
        // The id, dates and status every CVE has.
        String cveId = readCveId(cve.id());
        Instant publishedAt = readTime(cve.published());
        Instant lastModifiedAt = readTime(cve.lastModified());
        String vulnStatus = readStatus(cve.vulnStatus());
        // The score of the newest CVSS version NVD gives, if any.
        NvdCvssScore cvss = readCvssScore(cve.metrics());
        // The English description, cut to what is stored.
        String description = readDescription(cve.descriptions());
        // The versions of the application it affects.
        List<NvdAffectedVersion> affectedVersions = readAffectedVersions(cve.configurations(), cpePrefix);
        return new NvdCveEntry(cveId, publishedAt, lastModifiedAt, vulnStatus, cvss, description, affectedVersions);
    }

    private static NvdCvePage selectCves(NvdCveApiResponse response, String cpePrefix) {
        if (response == null || response.totalResults() == null || response.totalResults() < 0
                || response.vulnerabilities() == null) {
            throw NvdErrorTranslator.unreadable();
        }
        List<NvdCveEntry> cves = new ArrayList<>();
        List<String> skippedCveIds = new ArrayList<>();
        for (NvdCveApiResponse.Vulnerability vulnerability : response.vulnerabilities()) {
            if (vulnerability == null || vulnerability.cve() == null) {
                skippedCveIds.add(null);
                continue;
            }
            try {
                cves.add(readCve(vulnerability.cve(), cpePrefix));
            } catch (ApplicationException exception) {
                // rule-10-no-op -- reason: the malformed CVE is named in the page's skipped list,
                // which the client logs; the other CVEs of the page are still read.
                skippedCveIds.add(vulnerability.cve().id());
            }
        }
        return new NvdCvePage(response.totalResults(), response.vulnerabilities().size(), cves, skippedCveIds);
    }

    private static String readCveId(String id) {
        if (id == null || !NvdConstant.CVE_ID.matcher(id).matches()) {
            throw NvdErrorTranslator.malformedCve();
        }
        return id;
    }

    private static Instant readTime(String time) {
        if (time == null) {
            throw NvdErrorTranslator.malformedCve();
        }
        try {
            return LocalDateTime.parse(time, NvdConstant.NVD_TIME).toInstant(ZoneOffset.UTC);
        } catch (DateTimeParseException exception) {
            // rule-10-no-op -- reason: replaced by the malformed-CVE error, which leaves the CVE out
            // and names it in the page's skipped list.
            throw NvdErrorTranslator.malformedCve();
        }
    }

    private static String readStatus(String vulnStatus) {
        if (vulnStatus == null || !NvdConstant.STATUS.matcher(vulnStatus).matches()) {
            throw NvdErrorTranslator.malformedCve();
        }
        return vulnStatus;
    }

    private static NvdCvssScore readCvssScore(NvdCveApiResponse.Metrics metrics) {
        if (metrics == null) {
            return null;
        }
        List<List<NvdCveApiResponse.Metric>> scoresNewestFirst =
                Arrays.asList(metrics.cvssMetricV31(), metrics.cvssMetricV40(), metrics.cvssMetricV30());
        List<String> versions = List.of(NvdConstant.CVSS_V31, NvdConstant.CVSS_V40, NvdConstant.CVSS_V30);
        for (int index = 0; index < versions.size(); index++) {
            List<NvdCveApiResponse.Metric> scores = scoresNewestFirst.get(index);
            if (scores == null || scores.isEmpty()) {
                continue;
            }
            NvdCveApiResponse.Metric chosen = scores.getFirst();
            for (NvdCveApiResponse.Metric score : scores) {
                if (score != null && NvdConstant.PRIMARY_METRIC.equals(score.type())) {
                    chosen = score;
                    break;
                }
            }
            if (chosen == null || chosen.cvssData() == null || chosen.cvssData().baseScore() == null
                    || chosen.cvssData().baseSeverity() == null) {
                throw NvdErrorTranslator.malformedCve();
            }
            BigDecimal baseScore = chosen.cvssData().baseScore();
            boolean scoreInRange = baseScore.signum() >= 0
                    && baseScore.compareTo(BigDecimal.valueOf(NvdConstant.MAX_SCORE)) <= 0
                    && baseScore.stripTrailingZeros().scale() <= NvdConstant.SCORE_SCALE;
            if (!scoreInRange) {
                throw NvdErrorTranslator.malformedCve();
            }
            NvdCvssSeverity severity;
            try {
                severity = NvdCvssSeverity.valueOf(chosen.cvssData().baseSeverity().toUpperCase(Locale.ROOT));
            } catch (IllegalArgumentException exception) {
                // rule-10-no-op -- reason: replaced by the malformed-CVE error, which leaves the CVE out
                // and names it in the page's skipped list.
                throw NvdErrorTranslator.malformedCve();
            }
            return new NvdCvssScore(versions.get(index), baseScore.setScale(NvdConstant.SCORE_SCALE), severity);
        }
        return null;
    }

    private static String readDescription(List<NvdCveApiResponse.Description> descriptions) {
        if (descriptions == null) {
            return null;
        }
        for (NvdCveApiResponse.Description description : descriptions) {
            if (description == null || !NvdConstant.ENGLISH.equals(description.lang()) || description.value() == null
                    || description.value().replace(NvdConstant.NUL, "").isBlank()) {
                continue;
            }
            String text = description.value().replace(NvdConstant.NUL, "").strip();
            if (text.length() <= NvdConstant.MAX_DESCRIPTION_LENGTH) {
                return text;
            }
            int end = NvdConstant.MAX_DESCRIPTION_LENGTH;
            // Never cut a character outside the basic plane in half.
            if (Character.isHighSurrogate(text.charAt(end - 1))) {
                end--;
            }
            return text.substring(0, end);
        }
        return null;
    }

    private static List<NvdAffectedVersion> readAffectedVersions(List<NvdCveApiResponse.Configuration> configurations,
                                                                 String cpePrefix) {
        Set<NvdAffectedVersion> affectedVersions = new LinkedHashSet<>();
        if (configurations == null) {
            return new ArrayList<>(affectedVersions);
        }
        for (NvdCveApiResponse.Configuration configuration : configurations) {
            if (configuration == null || configuration.nodes() == null || !runsOnMac(configuration)) {
                continue;
            }
            for (NvdCveApiResponse.Node node : configuration.nodes()) {
                if (node == null || node.cpeMatch() == null) {
                    continue;
                }
                for (NvdCveApiResponse.CpeMatch match : node.cpeMatch()) {
                    if (match == null || !Boolean.TRUE.equals(match.vulnerable()) || match.criteria() == null
                            || !match.criteria().startsWith(cpePrefix)) {
                        continue;
                    }
                    NvdAffectedVersion affectedVersion = readAffectedVersion(match);
                    if (affectedVersion != null) {
                        affectedVersions.add(affectedVersion);
                    }
                }
            }
        }
        return new ArrayList<>(affectedVersions);
    }

    /**
     * Tells whether a configuration can hold on a Mac. An AND configuration that pairs the application
     * with operating systems affects a Mac only when one of them is macOS; NVD files a Windows-only CVE of
     * a cross-platform application this way, and storing its range would flag every Mac.
     */
    private static boolean runsOnMac(NvdCveApiResponse.Configuration configuration) {
        if (!NvdConstant.OPERATOR_AND.equals(configuration.operator())) {
            return true;
        }
        boolean namesOperatingSystem = false;
        for (NvdCveApiResponse.Node node : configuration.nodes()) {
            if (node == null || node.cpeMatch() == null) {
                continue;
            }
            for (NvdCveApiResponse.CpeMatch match : node.cpeMatch()) {
                if (match == null || match.criteria() == null
                        || !match.criteria().startsWith(NvdConstant.CPE_OPERATING_SYSTEM_PREFIX)) {
                    continue;
                }
                namesOperatingSystem = true;
                for (String macPrefix : NvdConstant.MAC_OPERATING_SYSTEM_PREFIXES) {
                    if (match.criteria().startsWith(macPrefix)) {
                        return true;
                    }
                }
            }
        }
        return !namesOperatingSystem;
    }

    /**
     * Reads the versions one vulnerable criteria of the application names, or null when it names none a
     * Mac reports: no version at all, or a software platform other than macOS.
     */
    private static NvdAffectedVersion readAffectedVersion(NvdCveApiResponse.CpeMatch match) {
        String[] parts = match.criteria().split(NvdConstant.CPE_SEPARATOR, -1);
        if (parts.length != NvdConstant.CPE_PARTS) {
            throw NvdErrorTranslator.malformedCve();
        }
        String targetSoftware = parts[NvdConstant.CPE_TARGET_SOFTWARE_PART].toLowerCase(Locale.ROOT);
        if (!NvdConstant.MAC_TARGET_SOFTWARE.contains(targetSoftware)) {
            return null;
        }
        String version = parts[NvdConstant.CPE_VERSION_PART];
        if (NvdConstant.CPE_NO_VERSION.equals(version)) {
            return null;
        }
        List<String> bounds = Arrays.asList(match.versionStartIncluding(), match.versionStartExcluding(),
                match.versionEndIncluding(), match.versionEndExcluding());
        boolean hasBound = false;
        for (String bound : bounds) {
            if (bound != null && !NvdConstant.VERSION.matcher(bound).matches()) {
                throw NvdErrorTranslator.malformedCve();
            }
            hasBound = hasBound || bound != null;
        }
        boolean twoStarts = match.versionStartIncluding() != null && match.versionStartExcluding() != null;
        boolean twoEnds = match.versionEndIncluding() != null && match.versionEndExcluding() != null;
        if (twoStarts || twoEnds) {
            throw NvdErrorTranslator.malformedCve();
        }
        if (NvdConstant.CPE_ANY_VERSION.equals(version)) {
            return new NvdAffectedVersion(null, match.versionStartIncluding(), match.versionStartExcluding(),
                    match.versionEndIncluding(), match.versionEndExcluding());
        }
        if (hasBound || !NvdConstant.VERSION.matcher(version).matches()) {
            throw NvdErrorTranslator.malformedCve();
        }
        return new NvdAffectedVersion(version, null, null, null, null);
    }
}
