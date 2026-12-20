package com.korur.oba.connect.nvd.constant;

// 3. Java SDK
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
}
