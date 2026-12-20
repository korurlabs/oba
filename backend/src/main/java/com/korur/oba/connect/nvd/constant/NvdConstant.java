package com.korur.oba.connect.nvd.constant;

// 3. Java SDK
import java.time.Duration;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Sources, limits and formats of the import of CVEs from NIST's National Vulnerability Database.
 * Kept final with a private constructor to prevent instantiation or extension.
 */
public final class NvdConstant {

    private NvdConstant() {
        throw new UnsupportedOperationException("Constant class should not be instantiated");
    }

    // ── Source ──────────────────────────────────────────────────────────────
    public static final String CVES_URL = "https://services.nvd.nist.gov/rest/json/cves/2.0";
    public static final String API_KEY_HEADER = "apiKey";
    // Matches every CVE whose configurations name the CPE, whatever the version.
    public static final String CPE_MATCH_PARAMETER = "virtualMatchString";
    public static final String MODIFIED_FROM_PARAMETER = "lastModStartDate";
    public static final String MODIFIED_TO_PARAMETER = "lastModEndDate";
    public static final String PAGE_SIZE_PARAMETER = "resultsPerPage";
    public static final String START_INDEX_PARAMETER = "startIndex";
    // NVD reads a time without an offset as UTC; leaving the offset out keeps "+" out of the query.
    public static final DateTimeFormatter QUERY_TIME =
            DateTimeFormatter.ofPattern("uuuu-MM-dd'T'HH:mm:ss.SSS").withZone(ZoneOffset.UTC);

    // ── Limits ──────────────────────────────────────────────────────────────
    public static final Duration CONNECT_TIMEOUT = Duration.ofSeconds(10);
    // NVD can take tens of seconds to answer a full page.
    public static final Duration READ_TIMEOUT = Duration.ofSeconds(60);
    // A page of 500 CVEs is about 1.3 MB; a larger answer is refused.
    public static final int MAX_ANSWER_BYTES = 16 * 1024 * 1024;
    public static final int RESULTS_PER_PAGE = 500;
    // Chrome, the busiest application, has about 3000 changes in two months; far more is not NVD.
    public static final int MAX_RESULTS_PER_WINDOW = 50_000;
    // NVD allows 5 requests in a rolling 30 seconds without an API key and 50 with one.
    public static final Duration REQUEST_INTERVAL_WITHOUT_KEY = Duration.ofMillis(6500);
    public static final Duration REQUEST_INTERVAL_WITH_KEY = Duration.ofMillis(700);

    // ── Formats ─────────────────────────────────────────────────────────────
    // An application's CPE 2.3 name starts with this, then vendor, product and version.
    public static final String CPE_APPLICATION_PREFIX = "cpe:2.3:a:";
    public static final String CPE_SEPARATOR = ":";
    public static final int CPE_PARTS = 13;
    public static final int CPE_VERSION_PART = 5;
    // "*" is any version, bounded by the criteria's range; "-" names no version a Mac reports.
    public static final String CPE_ANY_VERSION = "*";
    public static final String CPE_NO_VERSION = "-";
    // The software platform a criteria needs; any of these leaves a Mac affected.
    public static final int CPE_TARGET_SOFTWARE_PART = 10;
    public static final Set<String> MAC_TARGET_SOFTWARE = Set.of("*", "-", "macos", "mac_os_x", "mac_os");
    // In an AND configuration an operating system CPE names the platform the application must run on.
    public static final String OPERATOR_AND = "AND";
    public static final String CPE_OPERATING_SYSTEM_PREFIX = "cpe:2.3:o:";
    public static final List<String> MAC_OPERATING_SYSTEM_PREFIXES =
            List.of("cpe:2.3:o:apple:macos:", "cpe:2.3:o:apple:mac_os_x:", "cpe:2.3:o:apple:mac_os:");
    public static final Pattern CVE_ID = Pattern.compile("^CVE-\\d{4}-\\d{4,19}$");
    // Printable ASCII without spaces, as long as the column; NVD's versions are digits, letters and dots.
    public static final Pattern VERSION = Pattern.compile("^[\\x21-\\x7E]{1,64}$");
    // NVD writes its times in UTC without an offset, such as 2026-10-09T20:17:02.843.
    public static final DateTimeFormatter NVD_TIME = DateTimeFormatter.ISO_LOCAL_DATE_TIME;
    // NVD's analysis statuses are words such as Analyzed, Awaiting Analysis or Rejected.
    public static final Pattern STATUS = Pattern.compile("^[A-Za-z][A-Za-z ]{0,31}$");
    // PostgreSQL text cannot hold a NUL character.
    public static final String NUL = "\0";
    public static final int MAX_DESCRIPTION_LENGTH = 2000;
    public static final String ENGLISH = "en";
    // NVD's own score; a CVE can also carry a score of the CNA that filed it.
    public static final String PRIMARY_METRIC = "Primary";
    public static final String CVSS_V31 = "3.1";
    public static final String CVSS_V40 = "4.0";
    public static final String CVSS_V30 = "3.0";
    public static final int MAX_SCORE = 10;
    public static final int SCORE_SCALE = 1;

    // ── Import ──────────────────────────────────────────────────────────────
    public static final String IMPORT_LOCK_KEY = "nvd-cve-import";
    // How far back the first import of an application reads NVD's changes: a year covers the CVEs of
    // every version a maintained Mac still runs.
    public static final Duration FIRST_IMPORT_LOOKBACK = Duration.ofDays(365);
    // NVD refuses a change window longer than 120 days.
    public static final Duration MAX_WINDOW = Duration.ofDays(120);
    // Each window starts a little before the last one ended, so a change NVD indexed late is not missed.
    public static final Duration WINDOW_OVERLAP = Duration.ofHours(1);
    // Requests per run, so a run without an API key holds the scheduler for about three minutes; the
    // first import of every application spreads over a few runs.
    public static final int MAX_REQUESTS_PER_RUN = 30;
    public static final String IMPORT_CRON_PROPERTY = "${scheduling.nvd-cve-import.cron:0 30 */6 * * *}";
}
