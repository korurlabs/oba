package com.korur.oba.apps.kazan.compliance.constant;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.time.Duration;
import java.util.regex.Pattern;

// 4. Internal

/**
 * Purpose:
 * Holds the version format and separator the device rules read a macOS version with.
 *
 * Bigger picture:
 * A macOS version is one to three numbers joined by dots, such as 15, 15.2 or 15.2.1. A value in any other shape
 * cannot be compared, so the version rules answer UNKNOWN for it instead of guessing. A Mac that has not checked in
 * for longer than the check-in age may have changed since, so its report no longer counts as current. An app
 * version is read the same way with more numbers; only a build in brackets may follow, because any other text,
 * such as beta 2, may mark a release older than the numbers say.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-20
 * @updated 2026-12-24
 */
public final class ComplianceDeviceRuleConstant {

    /**
     * Purpose:
     * Prevents instantiation of this constants holder.
     *
     * Bigger picture:
     * The class is only ever read through its static fields.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     */
    private ComplianceDeviceRuleConstant() {
    }

    // A macOS version: one to three numbers of at most four digits, joined by dots.
    public static final Pattern MACOS_VERSION = Pattern.compile("^[0-9]{1,4}(\\.[0-9]{1,4}){0,2}$");

    // The separator between the numbers of a macOS version, as a regular expression.
    public static final String MACOS_VERSION_SEPARATOR = "\\.";

    // The numbers a macOS version has at most: major, minor and patch.
    public static final int MACOS_VERSION_PARTS = 3;

    // An app version: one to ten numbers of at most nine digits joined by dots, such as 120.0.6099.71, optionally
    // followed by a space and a build in brackets that starts with a digit, such as "6.2.11 (43613)". Any other
    // text, such as "5.0 beta 2", does not match: read as 5.0, a pre-release older than a fix would count as fixed.
    public static final Pattern APP_VERSION =
            Pattern.compile("^([0-9]{1,9}(\\.[0-9]{1,9}){0,9})( \\([0-9][0-9A-Za-z.]*\\))?$");

    // The group of APP_VERSION that holds the numbers.
    public static final int APP_VERSION_NUMBERS_GROUP = 1;

    // How long ago a Mac may have last checked in and still count as reporting its current state.
    public static final Duration CHECK_IN_MAX_AGE = Duration.ofDays(7);

    // How old an app's stored CVE list may be and still count as current: the NVD import runs every six hours, so
    // two days allow a run of failed imports, while a list that stopped moving can no longer clear a Mac.
    public static final Duration APP_CVES_MAX_AGE = Duration.ofHours(48);
}
