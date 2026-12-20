package com.korur.oba.apps.kazan.compliance.util;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.constant.ComplianceDeviceRuleConstant;

/**
 * Purpose:
 * Reads and compares macOS versions for the device rules.
 *
 * Bigger picture:
 * Numbers compare as numbers (14.10 is above 14.9), a missing number counting as zero. A value in another shape
 * gives null, which the rules turn into UNKNOWN. The shape check allows at most four digits per number and runs
 * before every parse, so a parse never overflows.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-21
 * @updated 2026-12-21
 */
public final class ComplianceDeviceVersionUtil {

    private ComplianceDeviceVersionUtil() {
        throw new UnsupportedOperationException("Utility class should not be instantiated");
    }

    /**
     * Compares two macOS versions number by number.
     *
     * @param version      the version to compare, or null
     * @param otherVersion the version it is compared with, or null
     * @return a negative number, zero or a positive number as version is below, equal to or above otherVersion,
     *         or null when either is not a macOS version
     */
    public static Integer compareVersions(String version, String otherVersion) {
        if (!isMacosVersion(version) || !isMacosVersion(otherVersion)) {
            return null;
        }
        String[] numbers = version.split(ComplianceDeviceRuleConstant.MACOS_VERSION_SEPARATOR);
        String[] otherNumbers = otherVersion.split(ComplianceDeviceRuleConstant.MACOS_VERSION_SEPARATOR);
        // The first number that differs decides; a missing number counts as zero.
        for (int position = 0; position < ComplianceDeviceRuleConstant.MACOS_VERSION_PARTS; position++) {
            int number = 0;
            if (position < numbers.length) {
                number = Integer.parseInt(numbers[position]);
            }
            int otherNumber = 0;
            if (position < otherNumbers.length) {
                otherNumber = Integer.parseInt(otherNumbers[position]);
            }
            if (number != otherNumber) {
                return Integer.compare(number, otherNumber);
            }
        }
        return 0;
    }

    /**
     * Gives the major number of a macOS version, the number Apple publishes security releases per.
     *
     * @param version the version, or null
     * @return the major number, or null when the value is not a macOS version
     */
    public static Integer findMajorVersion(String version) {
        if (!isMacosVersion(version)) {
            return null;
        }
        return Integer.valueOf(version.split(ComplianceDeviceRuleConstant.MACOS_VERSION_SEPARATOR)[0]);
    }

    private static boolean isMacosVersion(String version) {
        return version != null && ComplianceDeviceRuleConstant.MACOS_VERSION.matcher(version).matches();
    }
}
