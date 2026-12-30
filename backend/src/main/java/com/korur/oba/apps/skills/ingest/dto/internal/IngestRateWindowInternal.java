package com.korur.oba.apps.skills.ingest.dto.internal;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.time.Duration;
import java.time.Instant;

// 4. Internal
import com.korur.oba.apps.skills.ingest.constant.IngestConstant;
import com.korur.oba.apps.skills.ingest.helper.IngestRateLimiter;

/**
 * The batches one ingest token sent in its current rate window, which {@link IngestRateLimiter}
 * charges against the token's budget.
 *
 * @param start when the window started
 * @param count the batches charged in the window
 */
public record IngestRateWindowInternal(Instant start, int count) {

    /**
     * Tells whether the window is over, so the token starts a fresh one.
     *
     * @param now the current time
     * @return true once {@link IngestConstant#RATE_WINDOW_SECONDS} have passed since the start
     */
    public boolean expired(Instant now) {
        return !now.isBefore(end());
    }

    /**
     * Tells how long until the window ends and its token starts a fresh one.
     *
     * @param now the current time
     * @return the time left in the window
     */
    public Duration remaining(Instant now) {
        return Duration.between(now, end());
    }

    private Instant end() {
        return start.plusSeconds(IngestConstant.RATE_WINDOW_SECONDS);
    }
}
