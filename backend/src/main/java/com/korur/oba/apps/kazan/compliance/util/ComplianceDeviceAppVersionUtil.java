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
 * unjudged instead of calling it safe. The shape check runs first and allows at most nine digits per number, so
 * reading a number can neither fail nor overflow.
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
        // A version that cannot be read cannot be compared.
        if (!isReadable(version) || !isReadable(otherVersion)) {
            return null;
        }
        String[] numbers = readNumbers(version);
        String[] otherNumbers = readNumbers(otherVersion);
        int positions = Math.max(numbers.length, otherNumbers.length);
        // The first number that differs decides; a missing number counts as zero.
        for (int position = 0; position < positions; position++) {
            int number = readNumber(numbers, position);
            int otherNumber = readNumber(otherNumbers, position);
            // Two different numbers decide the order.
            if (number != otherNumber) {
                return Integer.compare(number, otherNumber);
            }
        }
        return 0;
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
        // An exact version affects only an equal version.
        if (cve.exactVersion() != null) {
            return Integer.valueOf(0).equals(compareVersions(version, cve.exactVersion()));
        }
        // A range affects a version at or above an including start, above an excluding start, at or below an
        // including end and below an excluding end; a missing bound always holds.
        return isWithinBound(version, cve.versionStartIncluding(), 0, 1)
                && isWithinBound(version, cve.versionStartExcluding(), 1, 1)
                && isWithinBound(version, cve.versionEndIncluding(), -1, 0)
                && isWithinBound(version, cve.versionEndExcluding(), -1, -1);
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
        return bound != null && !isReadable(bound);
    }

    private static boolean isWithinBound(String version, String bound, int lowest, int highest) {
        // A range without this bound does not limit the version.
        if (bound == null) {
            return true;
        }
        Integer comparison = compareVersions(version, bound);
        return comparison != null && comparison >= lowest && comparison <= highest;
    }

    private static String[] readNumbers(String version) {
        Matcher matcher = ComplianceDeviceRuleConstant.APP_VERSION.matcher(version);
        // The callers checked the shape already; matching again fills the group that holds the numbers.
        matcher.matches();
        return matcher.group(ComplianceDeviceRuleConstant.APP_VERSION_NUMBERS_GROUP)
                .split(ComplianceDeviceRuleConstant.MACOS_VERSION_SEPARATOR);
    }

    private static int readNumber(String[] numbers, int position) {
        int number = 0;
        // A version with fewer numbers counts the missing ones as zero.
        if (position >= numbers.length) {
            return number;
        }
        // Read the digits one by one; the shape check allows at most nine, so the number fits.
        for (int index = 0; index < numbers[position].length(); index++) {
            number = number * 10 + Character.digit(numbers[position].charAt(index), 10);
        }
        return number;
    }
}
