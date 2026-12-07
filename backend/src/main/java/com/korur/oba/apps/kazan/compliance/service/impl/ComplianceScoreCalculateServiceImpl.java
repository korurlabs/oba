package com.korur.oba.apps.kazan.compliance.service.impl;

// 1. Framework-level
import org.springframework.stereotype.Service;

// 2. Third-party

// 3. Java SDK
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.OptionalDouble;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.dto.derived.ComplianceScoreCalculation;
import com.korur.oba.apps.kazan.compliance.dto.derived.ComplianceScoreWeightTally;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceControl;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceControlCategory;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceScoreLevel;
import com.korur.oba.apps.kazan.compliance.service.ComplianceScoreCalculateService;

/**
 * Purpose:
 * Implements {@link ComplianceScoreCalculateService}: the weighted compliance score formula.
 *
 * Bigger picture:
 * A control counts with its weight times its outcome factor
 * ({@link com.korur.oba.apps.kazan.compliance.enums.ComplianceControlOutcome#scoreFactor});
 * outcomes without a factor (no license, not applicable) are left out of both the
 * achieved and the possible weight, so they neither raise nor lower the score. The
 * class holds no state and reads nothing, so the stored score and the breakdown shown
 * on the Compliance Score page always come from the same formula.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-05
 * @updated 2026-12-06
 */
@Service
public class ComplianceScoreCalculateServiceImpl implements ComplianceScoreCalculateService {

    /**
     * Scores the controls overall and per category with the weighted formula.
     *
     * Step 1 - Tally the weights:
     * Each control whose outcome has a factor adds its weight to the possible weight
     * and weight times factor to the achieved weight, through
     * {@link ComplianceScoreWeightTally#add}. The overall tally takes every scorable
     * control; a control with a category also feeds that category's tally, and one
     * without a category counts only overall.
     *
     * Step 2 - Turn the overall tally into the score:
     * When at least one control is scorable ({@link ComplianceScoreWeightTally#hasWeight}),
     * the percentage is the rounded ratio of {@link ComplianceScoreWeightTally#toPercentage}
     * and the level comes from {@link ComplianceScoreLevel#fromPercentage}. Otherwise the
     * score is 0 with {@link ComplianceScoreLevel#UNKNOWN}, so "nothing to score" is never
     * shown as a critical score.
     *
     * Step 3 - Build the breakdown per category:
     * Each category's tally becomes its percentage, in the declaration order of
     * {@link ComplianceControlCategory}, which is the display order of the page.
     *
     * @docType GUIDE
     * @author Merthan Tukus
     * @since 2026-12-05
     * @updated 2026-12-07
     * @param controls the controls of one organization
     * @return the score, {@link ComplianceScoreLevel#UNKNOWN} with 0 when no control is scorable
     */
    @Override
    public ComplianceScoreCalculation calculate(List<ComplianceControl> controls) {
        // 1. Tally the weights
        ComplianceScoreWeightTally overall = ComplianceScoreWeightTally.EMPTY;
        Map<ComplianceControlCategory, ComplianceScoreWeightTally> byCategory = new EnumMap<>(ComplianceControlCategory.class);

        // Goal: the Compliance Score weighs each control by how important it is. We walk every control
        // and add its weight to the overall tally and to its category's tally.
        for (ComplianceControl control : controls) {
            OptionalDouble factor = control.getOutcome().scoreFactor();
            // No license or not applicable: the control cannot be judged, so it neither raises nor lowers the score.
            if (factor.isEmpty()) {
                // Move on to the next control; this one adds nothing to the achieved or the possible weight.
                continue;
            }
            double outcomeFactor = factor.getAsDouble();
            int weight = control.getWeight();

            overall = overall.add(weight, outcomeFactor);
            ComplianceControlCategory category = control.getCategory();
            // A control without a category counts only overall; one with a category also feeds its category's tally.
            if (category != null) {
                ComplianceScoreWeightTally categoryTally = byCategory.get(category);
                // The first control of a category we meet finds no tally yet, so it starts from the empty tally.
                if (categoryTally == null) {
                    categoryTally = ComplianceScoreWeightTally.EMPTY;
                }
                byCategory.put(category, categoryTally.add(weight, outcomeFactor));
            }
        }

        // 2. Turn the overall tally into the score

        // A score needs at least one scorable control; without one there is no weight to divide by.
        boolean scorable = overall.hasWeight();
        // The score is the achieved share of the weight, or 0 when nothing is scorable.
        int scorePercentage = computeTheScorePercentage(overall);
        // The band follows from the percentage, or is UNKNOWN when nothing is scorable.
        ComplianceScoreLevel scoreLevel = pickTheScoreBand(overall, scorePercentage);

        // 3. Build the breakdown per category

        // The enum map iterates in declaration order, which is the display order of the categories.
        Map<String, Integer> breakdownByCategory = new LinkedHashMap<>();
        // Goal: the page shows one percentage per category. Each category tally becomes its percentage, keyed by name.
        for (Map.Entry<ComplianceControlCategory, ComplianceScoreWeightTally> entry : byCategory.entrySet()) {
            breakdownByCategory.put(entry.getKey().name(), entry.getValue().toPercentage());
        }

        return new ComplianceScoreCalculation(scorable, scorePercentage, scoreLevel, breakdownByCategory);
    }

    /**
     * Purpose:
     * Computes the score percentage from the overall weight tally.
     *
     * Bigger picture:
     * The page always gets a score it can show: with at least one scorable control the
     * score is the achieved share of the weight, and without one {@link #calculate}
     * shows 0 instead of failing on a division by zero weight.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-07
     * @updated 2026-12-07
     * @param overall the tally of every scorable control
     * @return the score, 0 to 100
     */
    private static int computeTheScorePercentage(ComplianceScoreWeightTally overall) {
        // Nothing is scorable, so the page shows 0%.
        if (!overall.hasWeight()) {
            return 0;
        }
        // Otherwise the score is the achieved share of the weight.
        return overall.toPercentage();
    }

    /**
     * Purpose:
     * Picks the score band of a percentage.
     *
     * Bigger picture:
     * A score over no scorable control has no band, so {@link #calculate} answers
     * {@link ComplianceScoreLevel#UNKNOWN}; otherwise the band follows from the percentage
     * through {@link ComplianceScoreLevel#fromPercentage}.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-07
     * @updated 2026-12-07
     * @param overall         the tally of every scorable control
     * @param scorePercentage the score, 0 to 100
     * @return the band of the score
     */
    private static ComplianceScoreLevel pickTheScoreBand(ComplianceScoreWeightTally overall, int scorePercentage) {
        // Nothing is scorable, so the score has no band.
        if (!overall.hasWeight()) {
            return ComplianceScoreLevel.UNKNOWN;
        }
        // Otherwise the band follows from the percentage.
        return ComplianceScoreLevel.fromPercentage(scorePercentage);
    }
}
