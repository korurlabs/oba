package com.korur.oba.connect.apple.security.constant;

// 3. Java SDK
import java.time.Duration;
import java.time.format.DateTimeFormatter;
import java.time.format.ResolverStyle;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * Sources, limits and formats of the import of Apple's macOS security releases.
 * Kept final with a private constructor to prevent instantiation or extension.
 */
public final class AppleSecurityReleaseConstant {

    private AppleSecurityReleaseConstant() {
        throw new UnsupportedOperationException("Constant class should not be instantiated");
    }

    // ── Sources ─────────────────────────────────────────────────────────────
    // Apple publishes no machine-readable CVE feed: the security releases page lists every release
    // with the link to its security notes, and each notes page names the CVEs the release fixes.
    public static final String RELEASES_PAGE_URL = "https://support.apple.com/en-us/100100";
    public static final String ADVISORY_URL_PREFIX = "https://support.apple.com/en-us/";
    // Apple's software update feed: the current release and build of each major macOS version.
    public static final String UPDATE_FEED_URL = "https://gdmf.apple.com/v2/pmv";
    // The update feed is served under Apple Root CA, which the JDK does not trust; the feed client
    // trusts this certificate alone.
    public static final String APPLE_ROOT_CA_LOCATION = "classpath:apple/apple-root-ca.crt";

    // ── Limits ──────────────────────────────────────────────────────────────
    public static final Duration CONNECT_TIMEOUT = Duration.ofSeconds(10);
    public static final Duration READ_TIMEOUT = Duration.ofSeconds(30);
    // The releases page is about 300 KB and the update feed about 80 KB; a larger answer is refused.
    public static final int MAX_PAGE_BYTES = 4 * 1024 * 1024;
    public static final int MAX_FEED_BYTES = 1024 * 1024;
    public static final int MAX_RELEASES_PER_PAGE = 1000;
    public static final int MAX_CVES_PER_RELEASE = 2000;
    // Notes pages read per run, so the first import spreads over a few days instead of one burst.
    public static final int MAX_ADVISORIES_PER_RUN = 50;
    // Apple keeps adding entries to the notes of a release for months, so the notes of a release of the
    // last year are read again once a week.
    public static final int NOTES_REREAD_WINDOW_DAYS = 365;
    public static final Duration NOTES_REREAD_INTERVAL = Duration.ofDays(7);

    // ── Formats ─────────────────────────────────────────────────────────────
    // "macOS Tahoe 26.7.4": the release name, then the version. Safari, Xcode and the security
    // updates of older systems do not match.
    public static final Pattern MACOS_RELEASE_NAME =
            Pattern.compile("^macOS (?:[A-Z][A-Za-z]* ){1,3}(\\d{1,3}(?:\\.\\d{1,3}){0,2})$");
    public static final Pattern ADVISORY_HREF =
            Pattern.compile("^(?:https://support\\.apple\\.com)?/[a-z]{2}-[a-z]{2}/(\\d{1,9})$");
    // Strict, so an impossible date such as 31 Feb is refused instead of moved to the month's end.
    public static final DateTimeFormatter RELEASE_DATE_FORMAT =
            DateTimeFormatter.ofPattern("d MMM uuuu", Locale.ENGLISH).withResolverStyle(ResolverStyle.STRICT);
    public static final Pattern CVE_ID = Pattern.compile("CVE-\\d{4}-\\d{4,7}");
    public static final Pattern PRODUCT_VERSION = Pattern.compile("^\\d{1,3}\\.\\d{1,3}(?:\\.\\d{1,3})?$");
    public static final Pattern BUILD = Pattern.compile("^\\d{2}[A-Z]\\d{1,5}[a-z]?$");
    public static final String VERSION_SEPARATOR = ".";
    // A Mac reports a bare major release as 27.0, the releases page names it 27.
    public static final String BARE_MAJOR_SUFFIX = ".0";
    public static final String ROW_SELECTOR = "tr";
    public static final String CELL_SELECTOR = "td";
    public static final String NAME_SELECTOR = "p";
    public static final String LINK_SELECTOR = "a[href]";
    public static final String HREF_ATTRIBUTE = "href";
    public static final int CELLS_PER_ROW = 3;

    // ── Import ──────────────────────────────────────────────────────────────
    public static final String IMPORT_LOCK_KEY = "apple-security-release-import";
    public static final String IMPORT_CRON_PROPERTY = "${scheduling.apple-security-release-import.cron:0 0 6 * * *}";
}
