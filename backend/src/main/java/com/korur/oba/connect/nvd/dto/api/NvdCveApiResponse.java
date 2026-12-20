package com.korur.oba.connect.nvd.dto.api;

// 2. Third-party
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

// 3. Java SDK
import java.math.BigDecimal;
import java.util.List;

/**
 * The part of an NVD CVE API 2.0 answer the import reads. Every other field is ignored, and every
 * field may be missing: the parser checks each before it is used.
 *
 * @param totalResults    how many CVEs match the query over every page
 * @param vulnerabilities the CVEs of this page
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record NvdCveApiResponse(Integer totalResults, List<Vulnerability> vulnerabilities) {

    /**
     * @param cve the CVE
     */
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Vulnerability(Cve cve) {
    }

    /**
     * @param id             the CVE id
     * @param published      when NVD published it, UTC without an offset
     * @param lastModified   when NVD last changed it, UTC without an offset
     * @param vulnStatus     NVD's analysis status
     * @param descriptions   the descriptions, one per language
     * @param metrics        the CVSS scores
     * @param configurations the products and versions it affects
     */
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Cve(String id, String published, String lastModified, String vulnStatus,
                      List<Description> descriptions, Metrics metrics, List<Configuration> configurations) {
    }

    /**
     * @param lang  the language, such as en
     * @param value the text
     */
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Description(String lang, String value) {
    }

    /**
     * @param cvssMetricV31 the CVSS 3.1 scores
     * @param cvssMetricV40 the CVSS 4.0 scores
     * @param cvssMetricV30 the CVSS 3.0 scores
     */
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Metrics(List<Metric> cvssMetricV31, List<Metric> cvssMetricV40, List<Metric> cvssMetricV30) {
    }

    /**
     * @param type     Primary for NVD's own score, Secondary for another source's
     * @param cvssData the score
     */
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Metric(String type, CvssData cvssData) {
    }

    /**
     * @param baseScore    the base score
     * @param baseSeverity the severity, such as HIGH
     */
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record CvssData(BigDecimal baseScore, String baseSeverity) {
    }

    /**
     * @param operator AND when every node must match, such as an application only on one operating
     *                 system; OR or missing when any node does
     * @param nodes    the groups of CPE criteria
     */
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Configuration(String operator, List<Node> nodes) {
    }

    /**
     * @param cpeMatch the CPE criteria of the group
     */
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Node(List<CpeMatch> cpeMatch) {
    }

    /**
     * @param vulnerable            true when the criteria names an affected product, false for a platform
     * @param criteria              the CPE 2.3 name, such as cpe:2.3:a:google:chrome:*:*:*:*:*:*:*:*
     * @param versionStartIncluding the first affected version
     * @param versionStartExcluding the last version before the affected ones
     * @param versionEndIncluding   the last affected version
     * @param versionEndExcluding   the first version no longer affected
     */
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record CpeMatch(Boolean vulnerable, String criteria, String versionStartIncluding,
                           String versionStartExcluding, String versionEndIncluding, String versionEndExcluding) {
    }
}
