package com.korur.oba.apps.skills.ingest.helper;

// 1. Framework-level
import org.junit.jupiter.api.Test;

// 3. Java SDK
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.skills.ingest.constant.IngestConstant;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class IngestRateLimiterUnitTest {

    /** A clock the test moves by hand. */
    private static final class MutableClock extends Clock {

        private Instant now = Instant.parse("2026-10-20T09:00:00Z");

        void advance(Duration duration) {
            now = now.plus(duration);
        }

        @Override
        public java.time.ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(java.time.ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return now;
        }
    }

    private final MutableClock clock = new MutableClock();
    private final IngestRateLimiter limiter = new IngestRateLimiter(clock);

    private void chargeBudget(UUID tokenId) {
        for (int charge = 0; charge < IngestConstant.BATCHES_PER_MINUTE; charge++) {
            assertTrue(limiter.tryCharge(tokenId).isEmpty(), "charge " + (charge + 1));
        }
    }

    @Test
    void tryCharge_withinTheBudget_allowsEveryBatch() {
        chargeBudget(UUID.randomUUID());
    }

    @Test
    void tryCharge_overTheBudget_refusesTheNextBatch() {
        UUID tokenId = UUID.randomUUID();
        chargeBudget(tokenId);

        assertTrue(limiter.tryCharge(tokenId).isPresent());
        assertTrue(limiter.tryCharge(tokenId).isPresent());
    }

    @Test
    void tryCharge_overTheBudget_namesTheTimeLeftInTheWindow() {
        // Arrange: the token used its whole budget, and twenty seconds of its window have passed.
        UUID tokenId = UUID.randomUUID();
        chargeBudget(tokenId);
        clock.advance(Duration.ofSeconds(20));

        // Act: the token sends one batch more.
        Optional<Duration> waitForTheNextWindow = limiter.tryCharge(tokenId);

        // Assert: the token is told to wait for the rest of its window.
        assertEquals(Optional.of(Duration.ofSeconds(IngestConstant.RATE_WINDOW_SECONDS - 20)), waitForTheNextWindow);
    }

    @Test
    void tryCharge_budgetOfOneToken_doesNotCountForAnother() {
        UUID busy = UUID.randomUUID();
        chargeBudget(busy);
        assertTrue(limiter.tryCharge(busy).isPresent());

        assertTrue(limiter.tryCharge(UUID.randomUUID()).isEmpty());
    }

    @Test
    void tryCharge_justBeforeTheWindowEnds_stillRefuses() {
        UUID tokenId = UUID.randomUUID();
        chargeBudget(tokenId);

        clock.advance(Duration.ofSeconds(IngestConstant.RATE_WINDOW_SECONDS - 1));

        assertTrue(limiter.tryCharge(tokenId).isPresent());
    }

    @Test
    void tryCharge_afterTheWindowEnds_startsAFreshBudget() {
        UUID tokenId = UUID.randomUUID();
        chargeBudget(tokenId);
        assertTrue(limiter.tryCharge(tokenId).isPresent());

        clock.advance(Duration.ofSeconds(IngestConstant.RATE_WINDOW_SECONDS));

        chargeBudget(tokenId);
        assertTrue(limiter.tryCharge(tokenId).isPresent());
    }
}
