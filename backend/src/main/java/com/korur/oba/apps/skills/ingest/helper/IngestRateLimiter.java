package com.korur.oba.apps.skills.ingest.helper;

// 1. Framework-level
import org.springframework.stereotype.Component;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;

// 4. Internal
import com.korur.oba.apps.skills.ingest.constant.IngestConstant;
import com.korur.oba.apps.skills.ingest.dto.internal.IngestRateWindowInternal;

/**
 * The batch budget of each machine token: a fixed one-minute window per token, held in memory. A
 * recorder sends a batch every few seconds at most, so a token over the budget is a runaway
 * sender, and refusing it keeps one machine from filling the session tables. The budget is per
 * backend instance; Traefik's per-IP limit in front of the ingest path bounds the total.
 */
@Component
@RequiredArgsConstructor
public class IngestRateLimiter {

    private final Clock clock;
    private final ConcurrentMap<UUID, IngestRateWindowInternal> windows = new ConcurrentHashMap<>();

    /**
     * Charges one batch to the token.
     *
     * @param tokenId the token that sent the batch
     * @return empty when the batch is within the budget; when the token exhausted it, how long until its
     *         window ends and the budget is whole again
     */
    public Optional<Duration> tryCharge(UUID tokenId) {
        Instant now = Instant.now(clock);
        if (windows.size() > IngestConstant.RATE_TABLE_PRUNE_SIZE) {
            windows.values().removeIf(window -> window.expired(now));
        }
        // Charged atomically per token, so two batches sent at once cannot both take the last place.
        IngestRateWindowInternal charged = windows.compute(tokenId, (id, window) -> {
            if (window == null || window.expired(now)) {
                return new IngestRateWindowInternal(now, 1);
            }
            return new IngestRateWindowInternal(window.start(), window.count() + 1);
        });
        return waitWhenOverTheBudget(charged, now);
    }

    /**
     * The wait a token over its budget is told, so its recorder retries once the window ends.
     */
    private static Optional<Duration> waitWhenOverTheBudget(IngestRateWindowInternal charged, Instant now) {
        // Within the budget the batch goes through and no wait is named.
        if (charged.count() <= IngestConstant.BATCHES_PER_MINUTE) {
            return Optional.empty();
        }
        return Optional.of(charged.remaining(now));
    }
}
