package com.korur.oba.apps.kazan.compliance.util;

// 3. Java SDK
import java.util.Arrays;
import java.util.List;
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
 * 120.0.6099.9 and 1.2 equals 1.2.0. Only a build in brackets after a space, such as the one in 6.2.11 (43613), is
 * left out. A value in any other shape, such as 1.0-beta or 5.0 beta 2, cannot be compared and gives null: read as
 * 5.0, a pre-release older than the fix would count as fixed. An installed version that cannot be read leaves the
 * app unjudged. A CVE bound that cannot be read never counts as affecting the app, so it invents no finding, but
 * {@link #hasUnreadableBound(ComplianceDeviceAppCveInternal)} reports it, so the rule leaves the app unjudged
 * instead of calling it safe. A number is read only after the shape check, which allows at most ten numbers of at
 * most nine digits, so reading it can neither fail nor overflow.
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
     * Bigger picture:
     * The app vulnerability rule leaves an app whose installed version cannot be read unjudged, so a version that
     * carries a pre-release note such as 5.0 beta 2 is never taken for 5.0 and called safe.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-24
     * @updated 2026-12-24
     * @param version the version, or null
     * @return true when the version is numbers joined by dots, alone or followed by a space and a build in brackets
     */
    public static boolean isReadable(String version) {
        // The version reads only when the whole value has the app version shape.
        return isInAppVersionShape(version);
    }

    /**
     * Purpose:
     * Compares two app versions number by number.
     *
     * Bigger picture:
     * The CVE checks compare an installed version with each version a CVE names. A version that cannot be read
     * gives no comparison, so no check treats it as below or above anything.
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
        // The installed version compared with each version the CVE names; null where that one is missing or the
        // installed version or that one cannot be read.
        Integer comparedWithTheExactVersion = compareVersions(version, cve.exactVersion());
        Integer comparedWithTheIncludingStart = compareVersions(version, cve.versionStartIncluding());
        Integer comparedWithTheExcludingStart = compareVersions(version, cve.versionStartExcluding());
        Integer comparedWithTheIncludingEnd = compareVersions(version, cve.versionEndIncluding());
        Integer comparedWithTheExcludingEnd = compareVersions(version, cve.versionEndExcluding());
        // The range holds the installed version when it meets every bound the CVE gives.
        boolean withinTheRange = isWithinTheRange(cve, comparedWithTheIncludingStart, comparedWithTheExcludingStart,
                comparedWithTheIncludingEnd, comparedWithTheExcludingEnd);
        // An exact version decides alone; without one the range decides.
        return isAffectedByTheExactVersionOrTheRange(cve.exactVersion(), comparedWithTheExactVersion, withinTheRange);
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
        // Every version the CVE names: the exact version and the four bounds of the range, a missing one as null.
        List<String> versionsTheCveNames = Arrays.asList(cve.exactVersion(), cve.versionStartIncluding(),
                cve.versionStartExcluding(), cve.versionEndIncluding(), cve.versionEndExcluding());
        // One given version that cannot be read is enough to leave the app unjudged.
        return isAnyGivenVersionUnreadable(versionsTheCveNames);
    }

    private static boolean isInAppVersionShape(String version) {
        // A missing version has no shape to read.
        if (version == null) {
            return false;
        }
        return ComplianceDeviceRuleConstant.APP_VERSION.matcher(version).matches();
    }

    private static boolean isWithinTheRange(ComplianceDeviceAppCveInternal cve, Integer comparedWithTheIncludingStart,
                                            Integer comparedWithTheExcludingStart,
                                            Integer comparedWithTheIncludingEnd,
                                            Integer comparedWithTheExcludingEnd) {
        // A version below an including start is outside; a start that cannot be read holds nothing.
        if (cve.versionStartIncluding() != null
                && (comparedWithTheIncludingStart == null || comparedWithTheIncludingStart < 0)) {
            return false;
        }
        // A version at or below an excluding start is outside; a start that cannot be read holds nothing.
        if (cve.versionStartExcluding() != null
                && (comparedWithTheExcludingStart == null || comparedWithTheExcludingStart <= 0)) {
            return false;
        }
        // A version above an including end is outside; an end that cannot be read holds nothing.
        if (cve.versionEndIncluding() != null
                && (comparedWithTheIncludingEnd == null || comparedWithTheIncludingEnd > 0)) {
            return false;
        }
        // A version at or above an excluding end is outside; an end that cannot be read holds nothing.
        if (cve.versionEndExcluding() != null
                && (comparedWithTheExcludingEnd == null || comparedWithTheExcludingEnd >= 0)) {
            return false;
        }
        return true;
    }

    private static boolean isAffectedByTheExactVersionOrTheRange(String exactVersion,
                                                                 Integer comparedWithTheExactVersion,
                                                                 boolean withinTheRange) {
        // An exact version affects only an equal version, whatever the range says.
        if (exactVersion != null) {
            return Integer.valueOf(0).equals(comparedWithTheExactVersion);
        }
        return withinTheRange;
    }

    private static boolean isAnyGivenVersionUnreadable(List<String> versionsTheCveNames) {
        // Look at every version the CVE names.
        for (String namedVersion : versionsTheCveNames) {
            // A missing version limits nothing; a given one outside the app version shape cannot be read.
            if (namedVersion != null && !ComplianceDeviceRuleConstant.APP_VERSION.matcher(namedVersion).matches()) {
                return true;
            }
        }
        return false;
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
        // Read every number; the shape allows at most nine digits per number, so each one fits and parses.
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
            // The version with fewer numbers counts its missing ones as zero.
            if (position < numbers.length) {
                number = numbers[position];
            }
            // The other version with fewer numbers counts its missing ones as zero too.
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
