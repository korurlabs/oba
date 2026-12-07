package com.korur.oba.apps.kazan.compliance.helper;

// 1. Framework-level
import org.springframework.stereotype.Component;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.Map;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.constant.ComplianceRiskConstant;
import com.korur.oba.apps.kazan.compliance.constant.ComplianceRiskExceptionLogConstant;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceRiskLevel;
import com.korur.oba.dojo.exception.enums.ExceptionInternalError;
import com.korur.oba.dojo.exception.internal.infrastructure.InternalServerErrorException;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;

/**
 * Purpose:
 * Derives the level of a risk from its score.
 *
 * Bigger picture:
 * The score itself, likelihood x impact, is a generated column of the database; the
 * level is never stored, so it always agrees with the score. The risk mapper calls it
 * for the register and for every risk shown on an asset.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-06
 * @updated 2026-12-07
 */
@Component
@RequiredArgsConstructor
public class ComplianceRiskLevelCalculator {

    // Tags every log line of this helper with its class.
    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(ComplianceRiskLevelCalculator.class);

    // Records a score that falls in no level, so the programming error behind it can be found.
    private final LoggingService loggingService;

    /**
     * Purpose:
     * Maps a score to the level whose range holds it.
     *
     * Bigger picture:
     * The ranges live on {@link ComplianceRiskLevel}, so this is the one place that
     * reads them and every screen shows the same level for the same score. A score outside
     * every range cannot come from the two 1 to 5 scales, so it is logged and answered as
     * an internal error, never shown as a level.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-07
     * @param score likelihood x impact, from 1 to 25
     * @return the level of the score
     * @throws InternalServerErrorException with {@link ExceptionInternalError#UNREACHABLE_CODE_PATH} if the
     *         score is outside 1 to 25
     */
    public ComplianceRiskLevel levelOf(int score) {
        // Goal: every risk shows the level its score falls in, the same on every screen.
        // The levels are walked from low to high; their ranges do not overlap, so the first match is the only one.
        for (ComplianceRiskLevel level : ComplianceRiskLevel.values()) {
            // The score lies inside this level's range, so this is the risk's level and the walk stops.
            if (score >= level.getMinScore() && score <= level.getMaxScore()) {
                return level;
            }
        }
        loggingService.error(LOG_PREFIX, LogLayer.HELPER,
                ComplianceRiskExceptionLogConstant.COMPLIANCE_RISK_SCORE_OUT_OF_RANGE, score);
        throw new InternalServerErrorException(ExceptionInternalError.UNREACHABLE_CODE_PATH,
                Map.of(ComplianceRiskConstant.FIELD_SCORE, score));
    }
}
