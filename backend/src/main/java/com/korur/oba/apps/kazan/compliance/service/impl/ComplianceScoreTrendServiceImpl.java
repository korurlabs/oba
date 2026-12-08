package com.korur.oba.apps.kazan.compliance.service.impl;

// 1. Framework-level
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.TreeMap;
import java.util.UUID;

// 4. Internal
import static com.korur.oba.apps.kazan.compliance.constant.service.ComplianceScoreServiceLogConstant.*;

import com.korur.oba.apps.kazan.compliance.constant.ComplianceScoreConstant;
import com.korur.oba.apps.kazan.compliance.dto.derived.ComplianceScoreTrendPoint;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceScore;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceScoreSnapshot;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceScoreLevel;
import com.korur.oba.apps.kazan.compliance.repository.ComplianceScoreRepository;
import com.korur.oba.apps.kazan.compliance.repository.ComplianceScoreSnapshotRepository;
import com.korur.oba.apps.kazan.compliance.service.ComplianceScoreTrendService;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.dojo.time.BusinessCalendar;

/**
 * Purpose:
 * Implements {@link ComplianceScoreTrendService}: the day-by-day compliance score trend.
 *
 * Bigger picture:
 * Days are business days of {@link BusinessCalendar}, so a change late in the
 * evening lands on the day the team saw it. The trend feeds the chart of the
 * Compliance Score page, which shows whether the organization's work moves the score.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-11-25
 * @updated 2026-12-06
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class ComplianceScoreTrendServiceImpl implements ComplianceScoreTrendService {

    // Tags every log line of this service with its class.
    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(ComplianceScoreTrendServiceImpl.class);

    // Reads the organization's current score row, which is today's point.
    private final ComplianceScoreRepository complianceScoreRepository;

    // Reads the snapshots before and inside the window.
    private final ComplianceScoreSnapshotRepository complianceScoreSnapshotRepository;

    // Gives today and the business day of each snapshot.
    private final BusinessCalendar businessCalendar;

    // Records skipped and built trends for troubleshooting.
    private final LoggingService loggingService;

    /**
     * Builds one point per business day that has a score, oldest first.
     *
     * Step 1 - Check that the organization has a score:
     * Without a scored row (see {@link #isScored}) there is nothing to draw, and an
     * empty trend is returned.
     *
     * Step 2 - Work out the window:
     * The requested length is clamped between {@link ComplianceScoreConstant#MIN_TREND_DAYS}
     * and {@link ComplianceScoreConstant#MAX_TREND_DAYS}, and the window starts that many
     * business days before today, today included.
     *
     * Step 3 - Seed the first day:
     * The last snapshot before the window gives the score held when the window opens, so
     * the chart does not start empty when nothing changed on its first day. A snapshot
     * without a score band (see {@link #hasScoreBand}) seeds nothing.
     *
     * Step 4 - Add the snapshots of the window:
     * Every snapshot with a score band (see {@link #hasScoreBand}) is put on its business
     * day; a later snapshot of the same day replaces the earlier one, so the last one wins.
     *
     * Step 5 - Put today's point and answer:
     * The current score row is today's point, also after a recalculation that wrote no
     * snapshot. The points come out of the sorted map oldest first.
     *
     * @docType GUIDE
     * @author Merthan Tukus
     * @since 2026-11-25
     * @updated 2026-12-06
     * @param organizationId the organization of the request
     * @param days           window length in days, clamped to 1 to 365
     * @return the trend; empty when the organization has no scored row
     */
    @Override
    public List<ComplianceScoreTrendPoint> buildTrend(UUID organizationId, int days) {
        // 1. Check that the organization has a score
        Optional<ComplianceScore> row = complianceScoreRepository.findByOrganizationId(organizationId);
        // No row, or a row that was never scored, has no score to draw, so the chart gets no points at all.
        if (row.isEmpty() || !isScored(row.get())) {
            loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, COMPLIANCE_SCORE_TREND_SKIPPED_NOT_SCORED, organizationId);
            return List.of();
        }
        ComplianceScore complianceScore = row.get();

        // 2. Work out the window
        int boundedDays = Math.clamp(days, ComplianceScoreConstant.MIN_TREND_DAYS, ComplianceScoreConstant.MAX_TREND_DAYS);
        LocalDate today = businessCalendar.today();
        LocalDate windowStart = today.minusDays(boundedDays - 1L);
        Instant windowStartInstant = businessCalendar.startOfDay(windowStart);

        // 3. Seed the first day

        // One point per day; a later put for the same day replaces the earlier
        // one, so the last snapshot of a day wins.
        TreeMap<LocalDate, ComplianceScoreTrendPoint> pointsByDay = new TreeMap<>();

        // The last snapshot before the window holds the score when the window opens.
        Optional<ComplianceScoreSnapshot> scoreBeforeWindow = complianceScoreSnapshotRepository
                .findFirstByOrganizationIdAndTakenAtBeforeOrderByTakenAtDesc(organizationId, windowStartInstant);
        // The chart does not start empty when nothing changed on its first day: that score becomes the first point.
        seedTheFirstDay(pointsByDay, windowStart, scoreBeforeWindow);

        // 4. Add the snapshots of the window
        List<ComplianceScoreSnapshot> snapshots = complianceScoreSnapshotRepository
                .findByOrganizationIdAndTakenAtGreaterThanEqualOrderByTakenAtAsc(organizationId, windowStartInstant);
        // Goal: the chart shows one score per day. We walk the snapshots oldest first, so a later one of the same day
        // overwrites the earlier one and the day ends on its last score.
        for (ComplianceScoreSnapshot snapshot : snapshots) {
            // A snapshot without a score band (nothing was scorable) would draw as 0 and look critical: leave it out.
            if (hasScoreBand(snapshot)) {
                LocalDate day = businessCalendar.dayOf(snapshot.getTakenAt());
                pointsByDay.put(day, toPoint(day, snapshot));
            }
        }

        // 5. Put today's point and answer

        // The row is the current score, also after a recalculation that wrote no snapshot.
        pointsByDay.put(today, new ComplianceScoreTrendPoint(today, complianceScore.getScorePercentage(),
                complianceScore.getScoreLevel()));

        List<ComplianceScoreTrendPoint> trend = new ArrayList<>(pointsByDay.values());
        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, COMPLIANCE_SCORE_TREND_BUILT,
                organizationId, windowStart, boundedDays, trend.size());
        return trend;
    }

    /**
     * Purpose:
     * Puts the score held when the window opens on the window's first day.
     *
     * Bigger picture:
     * Without this point the chart of {@link #buildTrend} would start empty whenever
     * nothing changed on its first day. A snapshot without a score band (see
     * {@link #hasScoreBand}) would draw as 0 and look critical, so it seeds nothing.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-07
     * @updated 2026-12-07
     * @param pointsByDay       the points of the trend, one per business day
     * @param windowStart       the first business day of the window
     * @param scoreBeforeWindow the last snapshot taken before the window, if any
     */
    private static void seedTheFirstDay(TreeMap<LocalDate, ComplianceScoreTrendPoint> pointsByDay, LocalDate windowStart,
            Optional<ComplianceScoreSnapshot> scoreBeforeWindow) {
        // Seed only from a snapshot that exists and has a score band; otherwise the first day stays empty.
        if (scoreBeforeWindow.isPresent() && hasScoreBand(scoreBeforeWindow.get())) {
            pointsByDay.put(windowStart, toPoint(windowStart, scoreBeforeWindow.get()));
        }
    }

    /**
     * Purpose:
     * Tells whether the organization's score row holds a score to draw.
     *
     * Bigger picture:
     * A row is scored when it was calculated at least once and carries a score band
     * other than {@link ComplianceScoreLevel#UNKNOWN}; otherwise {@link #buildTrend}
     * returns an empty trend.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-11-25
     * @updated 2026-12-06
     * @param complianceScore the organization's score row
     * @return true when the row holds a score
     */
    private static boolean isScored(ComplianceScore complianceScore) {
        return complianceScore.getLastCalculatedAt() != null && complianceScore.getScoreLevel() != ComplianceScoreLevel.UNKNOWN;
    }

    /**
     * Purpose:
     * Tells whether a snapshot carries a real score band.
     *
     * Bigger picture:
     * A snapshot taken while no control was scorable has the
     * {@link ComplianceScoreLevel#UNKNOWN} band and a 0 score; drawing it would look like
     * a critical score, so {@link #buildTrend} leaves it out.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-11-25
     * @updated 2026-12-06
     * @param snapshot the snapshot
     * @return true when the snapshot has a band other than UNKNOWN
     */
    private static boolean hasScoreBand(ComplianceScoreSnapshot snapshot) {
        return snapshot.getScoreLevel() != ComplianceScoreLevel.UNKNOWN;
    }

    /**
     * Purpose:
     * Turns a snapshot into the trend point of a day.
     *
     * Bigger picture:
     * Used by {@link #buildTrend} for the seed of the first day and for each snapshot
     * of the window; the day is passed in because the seed belongs to the window's
     * first day, not to the day it was taken.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-11-25
     * @updated 2026-12-06
     * @param day      the business day the point belongs to
     * @param snapshot the snapshot that holds the score
     * @return the point of that day
     */
    private static ComplianceScoreTrendPoint toPoint(LocalDate day, ComplianceScoreSnapshot snapshot) {
        return new ComplianceScoreTrendPoint(day, snapshot.getScorePercentage(), snapshot.getScoreLevel());
    }
}
