package com.korur.oba.apps.skills.lesson.dto.internal;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.time.Duration;
import java.time.Instant;

// 4. Internal
import com.korur.oba.apps.skills.lesson.constant.LessonConstant;
import com.korur.oba.apps.skills.lesson.helper.LessonDeliveryRateLimiter;

/**
 * The lesson delivery requests one key made in its current rate window, which
 * {@link LessonDeliveryRateLimiter} charges against the key's budget.
 *
 * @param start when the window started
 * @param count the requests charged in the window
 */
public record LessonDeliveryRateWindowInternal(Instant start, int count) {

    /**
     * Tells whether the window is over, so the key starts a fresh one.
     *
     * @param now the current time
     * @return true once {@link LessonConstant#DELIVERY_RATE_WINDOW_SECONDS} have passed since the start
     */
    public boolean expired(Instant now) {
        return !now.isBefore(end());
    }

    /** The time until the window ends and its key starts a fresh one. */
    public Duration remaining(Instant now) {
        return Duration.between(now, end());
    }

    private Instant end() {
        return start.plusSeconds(LessonConstant.DELIVERY_RATE_WINDOW_SECONDS);
    }
}
