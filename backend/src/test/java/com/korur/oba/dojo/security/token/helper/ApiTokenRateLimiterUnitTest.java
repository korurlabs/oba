package com.korur.oba.dojo.security.token.helper;

// 1. Framework-level
import org.junit.jupiter.api.Test;

// 3. Java SDK
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.dojo.security.token.constant.ApiTokenConstant;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ApiTokenRateLimiterUnitTest {

    private static final int BUDGET = 5;

    /** A clock the test moves by hand. */
    private static final class MutableClock extends Clock {

        private Instant now = Instant.parse("2026-11-29T09:00:00Z");

        void advance(Duration duration) {
            now = now.plus(duration);
        }

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return now;
        }
    }

    private final MutableClock clock = new MutableClock();
    private final ApiTokenRateLimiter limiter = new ApiTokenRateLimiter(clock);

    private void chargeBudget(UUID tokenId) {
        for (int charge = 0; charge < BUDGET; charge++) {
            assertTrue(limiter.tryCharge(tokenId, BUDGET).isEmpty(), "charge " + (charge + 1));
        }
    }

    @Test
    void tryCharge_withinTheBudget_allowsEveryRequest() {
        chargeBudget(UUID.randomUUID());
    }

    @Test
    void tryCharge_overTheBudget_refusesTheNextRequests() {
        UUID tokenId = UUID.randomUUID();
        chargeBudget(tokenId);

        assertFalse(limiter.tryCharge(tokenId, BUDGET).isEmpty());
        assertFalse(limiter.tryCharge(tokenId, BUDGET).isEmpty());
    }

    @Test
    void tryCharge_overTheBudget_namesTheTimeUntilTheWindowEnds() {
        UUID tokenId = UUID.randomUUID();
        chargeBudget(tokenId);

        clock.advance(Duration.ofMillis(20_400));

        assertEquals(Optional.of(Duration.ofSeconds(ApiTokenConstant.RATE_WINDOW_SECONDS).minusMillis(20_400)),
                limiter.tryCharge(tokenId, BUDGET));
    }

    @Test
    void tryCharge_budgetOfOneToken_doesNotCountForAnother() {
        UUID busy = UUID.randomUUID();
        chargeBudget(busy);
        assertFalse(limiter.tryCharge(busy, BUDGET).isEmpty());

        assertTrue(limiter.tryCharge(UUID.randomUUID(), BUDGET).isEmpty());
    }

    @Test
    void tryCharge_justBeforeTheWindowEnds_stillRefuses() {
        UUID tokenId = UUID.randomUUID();
        chargeBudget(tokenId);

        clock.advance(Duration.ofSeconds(ApiTokenConstant.RATE_WINDOW_SECONDS - 1));

        assertFalse(limiter.tryCharge(tokenId, BUDGET).isEmpty());
    }

    @Test
    void tryCharge_afterTheWindowEnds_startsAFreshBudget() {
        UUID tokenId = UUID.randomUUID();
        chargeBudget(tokenId);
        assertFalse(limiter.tryCharge(tokenId, BUDGET).isEmpty());

        clock.advance(Duration.ofSeconds(ApiTokenConstant.RATE_WINDOW_SECONDS));

        chargeBudget(tokenId);
        assertFalse(limiter.tryCharge(tokenId, BUDGET).isEmpty());
    }
}
