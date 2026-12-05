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
 * Implements the day-by-day compliance score trend.
 *
 * Days are business days of {@link BusinessCalendar}, so a change late in the
 * evening lands on the day the team saw it.
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class ComplianceScoreTrendServiceImpl implements ComplianceScoreTrendService {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(ComplianceScoreTrendServiceImpl.class);

    private final ComplianceScoreRepository complianceScoreRepository;
    private final ComplianceScoreSnapshotRepository complianceScoreSnapshotRepository;
    private final BusinessCalendar businessCalendar;
    private final LoggingService loggingService;

    @Override
    public List<ComplianceScoreTrendPoint> buildTrend(UUID organizationId, int days) {
        Optional<ComplianceScore> row = complianceScoreRepository.findByOrganizationId(organizationId);
        if (row.isEmpty() || !isScored(row.get())) {
            loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, COMPLIANCE_SCORE_TREND_SKIPPED_NOT_SCORED, organizationId);
            return List.of();
        }
        ComplianceScore complianceScore = row.get();

        int boundedDays = Math.clamp(days, ComplianceScoreConstant.MIN_TREND_DAYS, ComplianceScoreConstant.MAX_TREND_DAYS);
        LocalDate today = businessCalendar.today();
        LocalDate windowStart = today.minusDays(boundedDays - 1L);
        Instant windowStartInstant = businessCalendar.startOfDay(windowStart);

        // One point per day; a later put for the same day replaces the earlier
        // one, so the last snapshot of a day wins.
        TreeMap<LocalDate, ComplianceScoreTrendPoint> pointsByDay = new TreeMap<>();

        // The score held when the window opens, so the chart does not start empty
        // when nothing changed on its first day.
        complianceScoreSnapshotRepository
                .findFirstByOrganizationIdAndTakenAtBeforeOrderByTakenAtDesc(organizationId, windowStartInstant)
                .filter(ComplianceScoreTrendServiceImpl::hasScoreBand)
                .ifPresent(snapshot -> pointsByDay.put(windowStart, toPoint(windowStart, snapshot)));

        List<ComplianceScoreSnapshot> snapshots = complianceScoreSnapshotRepository
                .findByOrganizationIdAndTakenAtGreaterThanEqualOrderByTakenAtAsc(organizationId, windowStartInstant);
        for (ComplianceScoreSnapshot snapshot : snapshots) {
            if (hasScoreBand(snapshot)) {
                LocalDate day = businessCalendar.dayOf(snapshot.getTakenAt());
                pointsByDay.put(day, toPoint(day, snapshot));
            }
        }

        // The row is the current score, also after a recalculation that wrote no snapshot.
        pointsByDay.put(today, new ComplianceScoreTrendPoint(today, complianceScore.getScorePercentage(),
                complianceScore.getScoreLevel()));

        List<ComplianceScoreTrendPoint> trend = new ArrayList<>(pointsByDay.values());
        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, COMPLIANCE_SCORE_TREND_BUILT,
                organizationId, windowStart, boundedDays, trend.size());
        return trend;
    }

    /**
     * A row is scored when it was calculated at least once and carries a score
     * band; otherwise there is no score to draw.
     */
    private static boolean isScored(ComplianceScore complianceScore) {
        return complianceScore.getLastCalculatedAt() != null && complianceScore.getScoreLevel() != ComplianceScoreLevel.UNKNOWN;
    }

    /**
     * A snapshot taken while no control was scorable has the UNKNOWN band and a 0
     * score; drawing it would look like a critical score, so it is left out.
     */
    private static boolean hasScoreBand(ComplianceScoreSnapshot snapshot) {
        return snapshot.getScoreLevel() != ComplianceScoreLevel.UNKNOWN;
    }

    private static ComplianceScoreTrendPoint toPoint(LocalDate day, ComplianceScoreSnapshot snapshot) {
        return new ComplianceScoreTrendPoint(day, snapshot.getScorePercentage(), snapshot.getScoreLevel());
    }
}
