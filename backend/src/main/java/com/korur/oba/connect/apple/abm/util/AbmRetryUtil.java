package com.korur.oba.connect.apple.abm.util;

// 3. Java SDK
import java.time.Duration;
import java.time.Instant;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;

// 4. Internal
import com.korur.oba.connect.apple.abm.constant.AbmConstant;

/**
 * Decides how long the ABM client waits before it retries a call Apple answered 429 or 503: the time
 * Apple's Retry-After asks for, in seconds or as an HTTP date, or else a doubling backoff. A wait
 * longer than the bound is not taken, so a request thread is never held for minutes.
 * Kept final with a private constructor to prevent instantiation or extension.
 */
public final class AbmRetryUtil {

    private AbmRetryUtil() {
        throw new UnsupportedOperationException("Utility class should not be instantiated");
    }

    /**
     * Finds the wait before the next attempt.
     *
     * @param retryAfter the Retry-After header, or null
     * @param attempt    the attempt that was throttled, the first being 1
     * @param now        the current time, for a Retry-After given as a date
     * @return the wait, or null when Apple asks for a wait beyond the bound
     */
    public static Duration findWait(String retryAfter, int attempt, Instant now) {
        // Without a usable Retry-After, wait one second, then two.
        Duration wait = AbmConstant.FIRST_BACKOFF.multipliedBy(1L << (attempt - 1));
        if (retryAfter != null && retryAfter.strip().matches("\\d{1,9}")) {
            wait = Duration.ofSeconds(Long.parseLong(retryAfter.strip()));
        } else if (retryAfter != null) {
            try {
                Instant retryAt = ZonedDateTime.parse(retryAfter.strip(), DateTimeFormatter.RFC_1123_DATE_TIME)
                        .toInstant();
                wait = Duration.between(now, retryAt);
            } catch (DateTimeParseException exception) {
                // rule-10-no-op -- reason: a Retry-After that is neither seconds nor a date is ignored and the
                // backoff applies, which still spaces the attempts.
                return wait;
            }
        }
        // A date in the past means retry now; a wait beyond the bound means do not retry at all.
        if (wait.isNegative()) {
            return Duration.ZERO;
        }
        if (wait.compareTo(AbmConstant.MAX_RETRY_AFTER) > 0) {
            return null;
        }
        return wait;
    }
}
