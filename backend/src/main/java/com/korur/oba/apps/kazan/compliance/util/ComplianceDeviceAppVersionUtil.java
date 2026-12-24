package com.korur.oba.apps.kazan.compliance.util;

// 3. Java SDK
import java.util.regex.Matcher;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.constant.ComplianceDeviceRuleConstant;
import com.korur.oba.apps.kazan.compliance.dto.internal.ComplianceDeviceAppCveInternal;

/**
 * Purpose:
 * Reads and compares app versions, and tells whether a CVE affects an installed version.
 *
 * Bigger picture:
 * Numbers compare as numbers, one by one, a missing number counting as zero, so 120.0.6099.71 is above
 * 120.0.6099.9 and 1.2 equals 1.2.0. A note after a space, such as a build in brackets, is left out. A value in any
 * other shape, such as 1.0-beta, cannot be compared and gives null: an installed version that cannot be read
 * leaves the app unjudged. A CVE bound that cannot be read never counts as affecting the app, so it invents no
 * finding, but {@link #hasUnreadableBound(ComplianceDeviceAppCveInternal)} reports it, so the rule leaves the app
 * unjudged instead of calling it safe. A number is read only after the shape check, which allows at most nine
 * digits per number, so reading it can neither fail nor overflow.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-24
 * @updated 2026-12-24
 */
public final class ComplianceDeviceAppVersionUtil {

    private ComplianceDeviceAppVersionUtil() {
        throw new UnsupportedOperationException("Utility class should not be instantiated");
    }

    /**
     * Purpose:
     * Tells whether an app version has a shape that can be compared.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-24
     * @updated 2026-12-24
     * @param version the version, or null
     * @return true when the version starts with numbers joined by dots, alone or followed by a space and a note
     */
    public static boolean isReadable(String version) {
        return version != null && ComplianceDeviceRuleConstant.APP_VERSION.matcher(version).matches();
    }

    /**
     * Purpose:
     * Compares two app versions number by number.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-24
     * @updated 2026-12-24
     * @param version      the version to compare, or null
     * @param otherVersion the version it is compared with, or null
     * @return -1, 0 or 1 as version is below, equal to or above otherVersion, or null when either cannot be read
     */
    public static Integer compareVersions(String version, String otherVersion) {
        // Each version as its numbers, or null when it cannot be read.
        int[] numbers = readNumbers(version);
        int[] otherNumbers = readNumbers(otherVersion);
        // The first number that differs decides; a missing number counts as zero.
        return compareNumbers(numbers, otherNumbers);
    }

    /**
     * Purpose:
     * Tells whether a CVE affects the installed version of an app.
     *
     * Bigger picture:
     * A CVE without any version affects every version, whatever the Mac listed. An exact version affects only an
     * equal version; a range affects a version that meets every bound it has. A bound or version that cannot be
     * read meets nothing, so it never invents a finding.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-24
     * @updated 2026-12-24
     * @param version the installed version, or null
     * @param cve     the CVE with the versions it affects
     * @return true when the CVE affects the version
     */
    public static boolean isAffected(String version, ComplianceDeviceAppCveInternal cve) {
        boolean exactGiven = cve.exactVersion() != null;
        // The version compared with each version the CVE names; null where one is missing or cannot be read.
        Integer toExact = compareVersions(version, cve.exactVersion());
        Integer toStartIncluding = compareVersions(version, cve.versionStartIncluding());
        Integer toStartExcluding = compareVersions(version, cve.versionStartExcluding());
        Integer toEndIncluding = compareVersions(version, cve.versionEndIncluding());
        Integer toEndExcluding = compareVersions(version, cve.versionEndExcluding());
        // A range holds a version at or above an including start, above an excluding start, at or below an
        // including end and below an excluding end; a missing bound always holds.
        boolean withinRange = isWithinBound(cve.versionStartIncluding(), toStartIncluding, 0, 1)
                && isWithinBound(cve.versionStartExcluding(), toStartExcluding, 1, 1)
                && isWithinBound(cve.versionEndIncluding(), toEndIncluding, -1, 0)
                && isWithinBound(cve.versionEndExcluding(), toEndExcluding, -1, -1);
        // An exact version affects only an equal version; without one the range decides.
        return (exactGiven && Integer.valueOf(0).equals(toExact)) || (!exactGiven && withinRange);
    }

    /**
     * Purpose:
     * Tells whether a CVE names a version of the app that cannot be read.
     *
     * Bigger picture:
     * Such a CVE may affect the installed version without {@link #isAffected(String, ComplianceDeviceAppCveInternal)}
     * being able to tell, so an app that carries one cannot be called safe. A CVE without any version names none.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-24
     * @updated 2026-12-24
     * @param cve the CVE with the versions it affects
     * @return true when the exact version or a bound of the range is given but cannot be read
     */
    public static boolean hasUnreadableBound(ComplianceDeviceAppCveInternal cve) {
        // Any given version, exact or a bound of the range, that cannot be read makes the CVE unreadable.
        return isUnreadableBound(cve.exactVersion())
                || isUnreadableBound(cve.versionStartIncluding())
                || isUnreadableBound(cve.versionStartExcluding())
                || isUnreadableBound(cve.versionEndIncluding())
                || isUnreadableBound(cve.versionEndExcluding());
    }

    private static boolean isUnreadableBound(String bound) {
        // A missing bound limits nothing, so only a given bound can be unreadable.
        return bound != null && !ComplianceDeviceRuleConstant.APP_VERSION.matcher(bound).matches();
    }

    private static boolean isWithinBound(String bound, Integer comparison, int lowest, int highest) {
        // A range without this bound does not limit the version.
        if (bound == null) {
            return true;
        }
        // A bound that cannot be read holds nothing; otherwise the comparison must fall between the limits.
        return comparison != null && comparison >= lowest && comparison <= highest;
    }

    private static int[] readNumbers(String version) {
        // A missing version has no numbers.
        if (version == null) {
            return null;
        }
        Matcher matcher = ComplianceDeviceRuleConstant.APP_VERSION.matcher(version);
        // A version in another shape cannot be read.
        if (!matcher.matches()) {
            return null;
        }
        String[] parts = matcher.group(ComplianceDeviceRuleConstant.APP_VERSION_NUMBERS_GROUP)
                .split(ComplianceDeviceRuleConstant.MACOS_VERSION_SEPARATOR);
        int[] numbers = new int[parts.length];
        // The shape allows at most nine digits per number, so each one fits and parses.
        for (int position = 0; position < parts.length; position++) {
            numbers[position] = Integer.parseInt(parts[position]);
        }
        return numbers;
    }

    private static Integer compareNumbers(int[] numbers, int[] otherNumbers) {
        // A version that cannot be read cannot be compared.
        if (numbers == null || otherNumbers == null) {
            return null;
        }
        int positions = Math.max(numbers.length, otherNumbers.length);
        // Walk the numbers until two differ.
        for (int position = 0; position < positions; position++) {
            int number = 0;
            int otherNumber = 0;
            // A version with fewer numbers counts the missing ones as zero.
            if (position < numbers.length) {
                number = numbers[position];
            }
            if (position < otherNumbers.length) {
                otherNumber = otherNumbers[position];
            }
            // Two different numbers decide the order.
            if (number != otherNumber) {
                return Integer.compare(number, otherNumber);
            }
        }
        return 0;
    }
}
