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
 * Implements the weighted compliance score formula.
 *
 * A control counts with its weight times its outcome factor; outcomes without a
 * factor (no license, not applicable) are left out of both the achieved and the
 * possible weight, so they neither raise nor lower the score.
 */
@Service
public class ComplianceScoreCalculateServiceImpl implements ComplianceScoreCalculateService {

    @Override
    public ComplianceScoreCalculation calculate(List<ComplianceControl> controls) {
        ComplianceScoreWeightTally overall = ComplianceScoreWeightTally.EMPTY;
        Map<ComplianceControlCategory, ComplianceScoreWeightTally> byCategory = new EnumMap<>(ComplianceControlCategory.class);

        for (ComplianceControl control : controls) {
            OptionalDouble factor = control.getOutcome().scoreFactor();
            if (factor.isEmpty()) {
                continue;
            }
            double outcomeFactor = factor.getAsDouble();
            int weight = control.getWeight();

            overall = overall.add(weight, outcomeFactor);
            ComplianceControlCategory category = control.getCategory();
            if (category != null) {
                ComplianceScoreWeightTally categoryTally = byCategory.get(category);
                if (categoryTally == null) {
                    categoryTally = ComplianceScoreWeightTally.EMPTY;
                }
                byCategory.put(category, categoryTally.add(weight, outcomeFactor));
            }
        }

        boolean scorable = overall.hasWeight();
        int scorePercentage = scorable ? overall.toPercentage() : 0;
        ComplianceScoreLevel scoreLevel = scorable
                ? ComplianceScoreLevel.fromPercentage(scorePercentage)
                : ComplianceScoreLevel.UNKNOWN;

        // The enum map iterates in declaration order, which is the display order of the categories.
        Map<String, Integer> breakdownByCategory = new LinkedHashMap<>();
        for (Map.Entry<ComplianceControlCategory, ComplianceScoreWeightTally> entry : byCategory.entrySet()) {
            breakdownByCategory.put(entry.getKey().name(), entry.getValue().toPercentage());
        }

        return new ComplianceScoreCalculation(scorable, scorePercentage, scoreLevel, breakdownByCategory);
    }
}
