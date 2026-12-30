package com.korur.oba.dojo.security.token.helper;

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
import com.korur.oba.dojo.security.token.constant.ApiTokenConstant;

/**
 * The request budget of each API token whose kind has one: a fixed one-minute window per token, held in
 * memory, as the Skills ingest budget of a machine token is. A token over its budget is a runaway or
 * steered sender, and refusing it keeps one credential from loading the API for every other caller.
 *
 * The budget is per backend instance, with no shared store: each instance grants the whole budget, so
 * the most a token may send in a minute is the limit times the API replicas (the chart's api.replicas,
 * one by default).
 */
@Component
@RequiredArgsConstructor
public class ApiTokenRateLimiter {

    private final Clock clock;
    private final ConcurrentMap<UUID, Window> windows = new ConcurrentHashMap<>();

    /**
     * Charges one request to the token.
     *
     * @param tokenId           the token that sent the request
     * @param requestsPerMinute the budget of the token's kind
     * @return empty when the request is within the budget; when the token exhausted it, how long until
     *         its window ends and the budget is whole again
     */
    public Optional<Duration> tryCharge(UUID tokenId, int requestsPerMinute) {
        Instant now = Instant.now(clock);
        if (windows.size() > ApiTokenConstant.RATE_TABLE_PRUNE_SIZE) {
            windows.values().removeIf(window -> window.expired(now));
        }
        Window charged = windows.compute(tokenId, (id, window) ->
                window == null || window.expired(now) ? new Window(now, 1) : new Window(window.start, window.count + 1));
        return charged.count <= requestsPerMinute ? Optional.empty() : Optional.of(charged.remaining(now));
    }

    private record Window(Instant start, int count) {

        boolean expired(Instant now) {
            return !now.isBefore(end());
        }

        /** The time until the window ends and its token starts a fresh one. */
        Duration remaining(Instant now) {
            return Duration.between(now, end());
        }

        private Instant end() {
            return start.plusSeconds(ApiTokenConstant.RATE_WINDOW_SECONDS);
        }
    }
}
