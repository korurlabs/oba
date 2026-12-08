package com.korur.oba.connect.azure.helper;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.time.Instant;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.time.Period;
import java.time.ZoneOffset;
import java.time.format.DateTimeParseException;
import java.util.regex.Matcher;

// 4. Internal
import com.korur.oba.connect.azure.constant.AzureResourceManagerConstant;

/**
 * Reads the values Azure Backup writes as text: job times, job durations, policy schedules and
 * retention periods. A value that is absent or not in the form Azure documents reads as null, so
 * one odd value never makes a whole answer unreadable; the client that calls this logs every
 * value it leaves out.
 */
public final class AzureBackupValueParser {

    private static final int DURATION_DAYS_GROUP = 1;
    private static final int DURATION_HOURS_GROUP = 2;
    private static final int DURATION_MINUTES_GROUP = 3;
    private static final int DURATION_SECONDS_GROUP = 4;

    private AzureBackupValueParser() {
        throw new UnsupportedOperationException("Utility class should not be instantiated");
    }

    /**
     * Reads a moment Azure writes in ISO 8601 with an offset or Z, such as 2026-12-08T04:01:24.1373446Z.
     *
     * @param text the moment as Azure writes it, possibly null
     * @return the moment, or null when it is absent or malformed
     */
    public static Instant parseTime(String text) {
        // An absent moment, as the end of a job still running, is unknown.
        if (isBlank(text)) {
            return null;
        }
        try {
            return OffsetDateTime.parse(text).toInstant();
        } catch (DateTimeParseException exception) {
            // rule-10-no-op -- reason: a malformed moment reads as unknown; the client logs the value it left out
            return null;
        }
    }

    /**
     * Reads a job's duration, which Azure writes as a .NET time span: [days.]hours:minutes:seconds[.fraction].
     * The fraction of a second is dropped.
     *
     * @param text the duration as Azure writes it, possibly null
     * @return the whole seconds, or null when the duration is absent, malformed or has a days part
     *         too long to count
     */
    public static Long parseDurationSeconds(String text) {
        // A job without a duration has none to show.
        if (isBlank(text)) {
            return null;
        }
        Matcher matcher = AzureResourceManagerConstant.JOB_DURATION_PATTERN.matcher(text.trim());
        // Anything but a time span is not a duration Azure documents.
        if (!matcher.matches()) {
            return null;
        }
        // A duration in the documented form is counted in whole seconds.
        return countDurationSeconds(matcher);
    }

    /**
     * Counts the whole seconds of a time span that matched the documented form, or null when its days
     * part is too long to count.
     */
    private static Long countDurationSeconds(Matcher matcher) {
        try {
            long days = 0L;
            // The days part is written only for a job that ran a day or longer.
            if (matcher.group(DURATION_DAYS_GROUP) != null) {
                days = Long.parseLong(matcher.group(DURATION_DAYS_GROUP));
            }
            long hours = Long.parseLong(matcher.group(DURATION_HOURS_GROUP));
            long minutes = Long.parseLong(matcher.group(DURATION_MINUTES_GROUP));
            long seconds = Long.parseLong(matcher.group(DURATION_SECONDS_GROUP));
            // Exact arithmetic, because a days part that fits a long can still overflow once counted in seconds.
            long total = Math.multiplyExact(days, AzureResourceManagerConstant.SECONDS_PER_DAY);
            total = Math.addExact(total, Math.multiplyExact(hours, AzureResourceManagerConstant.SECONDS_PER_HOUR));
            total = Math.addExact(total, Math.multiplyExact(minutes, AzureResourceManagerConstant.SECONDS_PER_MINUTE));
            return Math.addExact(total, seconds);
        } catch (NumberFormatException | ArithmeticException exception) {
            // rule-10-no-op -- reason: a days part too long to count reads as unknown; the client logs the value it left out
            return null;
        }
    }

    /**
     * Reads the time of day, in UTC, a schedule written as R/{start with offset}/{period} runs at,
     * such as 04:00 for R/2025-10-07T04:00:00+00:00/P1D. A start in another offset is moved to UTC.
     *
     * @param interval the repeating time interval, possibly null
     * @return the time of day in UTC, or null when the interval is absent or malformed
     */
    public static LocalTime parseScheduleTimeUtc(String interval) {
        String[] parts = splitSchedule(interval);
        // A schedule that is not in the three-part form says no time.
        if (parts == null) {
            return null;
        }
        Instant start = parseTime(parts[AzureResourceManagerConstant.SCHEDULE_START_INDEX]);
        // A start that is not a moment says no time either.
        if (start == null) {
            return null;
        }
        return start.atOffset(ZoneOffset.UTC).toLocalTime();
    }

    /**
     * Reads how often a schedule written as R/{start with offset}/{period} repeats, such as P1D.
     *
     * @param interval the repeating time interval, possibly null
     * @return the ISO 8601 period as Azure writes it, or null when the interval is absent, malformed
     *         or its period is too long to be one
     */
    public static String parseSchedulePeriod(String interval) {
        String[] parts = splitSchedule(interval);
        // A schedule that is not in the three-part form says no period.
        if (parts == null) {
            return null;
        }
        String period = parts[AzureResourceManagerConstant.SCHEDULE_PERIOD_INDEX];
        // Only a text that starts as an ISO 8601 period and fits the stored length is a period.
        if (!period.startsWith(AzureResourceManagerConstant.ISO_PERIOD_PREFIX)
                || period.length() > AzureResourceManagerConstant.SCHEDULE_PERIOD_MAX_LENGTH) {
            return null;
        }
        return period;
    }

    /**
     * Reads how many days a copy is kept from the ISO 8601 period Azure writes, such as P90D or P1W.
     * A month counts as 30 days and a year as 365.
     *
     * @param text the period, possibly null
     * @return the days, or null when the period is absent or malformed
     */
    public static Integer parseRetentionDays(String text) {
        // A retention without a period keeps copies for an unknown time.
        if (isBlank(text)) {
            return null;
        }
        Period period;
        try {
            period = Period.parse(text.trim());
        } catch (DateTimeParseException exception) {
            // rule-10-no-op -- reason: a malformed period reads as unknown; the client logs the value it left out
            return null;
        }
        return period.getYears() * AzureResourceManagerConstant.DAYS_PER_YEAR
                + period.getMonths() * AzureResourceManagerConstant.DAYS_PER_MONTH
                + period.getDays();
    }

    /**
     * Splits a schedule into its three parts, or null when it does not have them.
     */
    private static String[] splitSchedule(String interval) {
        // An absent schedule has no parts.
        if (isBlank(interval)) {
            return null;
        }
        String[] parts = interval.trim().split(AzureResourceManagerConstant.SCHEDULE_SEPARATOR, -1);
        // Only R/{start}/{period} is a schedule Azure documents.
        if (parts.length != AzureResourceManagerConstant.SCHEDULE_PARTS) {
            return null;
        }
        return parts;
    }

    private static boolean isBlank(String value) {
        return value == null || value.isBlank();
    }
}
