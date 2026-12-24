package com.korur.oba.connect.stalwart.dto;

// 3. Java SDK
import java.time.DateTimeException;
import java.time.Duration;
import java.time.Period;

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
    public static StalwartDuration parse(String text) {
        if (text == null || text.isEmpty()) {
            return new StalwartDuration(Period.ZERO, Duration.ZERO);
        }
        int timeStart = text.indexOf('T');
        if (timeStart < 0) {
            return new StalwartDuration(Period.parse(text), Duration.ZERO);
        }
        Duration time = Duration.parse("P" + text.substring(timeStart));
        if (timeStart == 1) {
            return new StalwartDuration(Period.ZERO, time);
        }
        return new StalwartDuration(Period.parse(text.substring(0, timeStart)), time);
    }
}
