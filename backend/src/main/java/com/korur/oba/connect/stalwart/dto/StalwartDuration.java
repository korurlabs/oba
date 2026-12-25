package com.korur.oba.connect.stalwart.dto;

// 2. Third-party
import com.fasterxml.jackson.annotation.JsonCreator;

// 3. Java SDK
import java.time.DateTimeException;
import java.time.Duration;
import java.time.Period;
import java.util.Objects;

/**
 * How long an event takes. The days are kept apart from the hours, because the day the clock changes has no 24 hours.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-24
 * @updated 2026-12-24
 * @param days the weeks and days
 * @param time the hours, minutes and seconds
 */
public record StalwartDuration(Period days, Duration time) {

    /**
     * Reads a duration such as "P1W", "P1DT2H" or "PT30M".
     *
     * @param text the duration, or null for none
     * @return its days and its time
     * @throws DateTimeException when it is no duration
     */
    @JsonCreator(mode = JsonCreator.Mode.DELEGATING)
    public static StalwartDuration parse(String text) {
        // An event without one takes no time
        String duration = Objects.requireNonNullElse(text, "");
        // The date part and the time part are counted differently
        return new StalwartDuration(parseDays(duration), parseTime(duration));
    }

    private static Period parseDays(String duration) {
        String days = duration;
        int timeStart = duration.indexOf('T');
        // The days stand before the time
        if (timeStart >= 0) {
            days = duration.substring(0, timeStart);
        }
        // Only a time, or nothing at all
        if (days.isEmpty() || (timeStart >= 0 && days.equals("P"))) {
            return Period.ZERO;
        }
        return Period.parse(days);
    }

    private static Duration parseTime(String duration) {
        int timeStart = duration.indexOf('T');
        // Whole days have no time
        if (timeStart < 0) {
            return Duration.ZERO;
        }
        return Duration.parse("P" + duration.substring(timeStart));
    }
}
