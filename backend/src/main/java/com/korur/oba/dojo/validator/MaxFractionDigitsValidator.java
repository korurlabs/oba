package com.korur.oba.dojo.validator;

// 2. Third-party
import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;

// 3. Java SDK
import java.math.BigDecimal;

// 4. Internal
import com.korur.oba.dojo.annotation.MaxFractionDigits;

/**
 * Validates that a BigDecimal value has at most {@link MaxFractionDigits#value()} decimals once its
 * trailing zeros are removed, so the check depends on the number and not on the scale the client
 * sent.
 *
 * Null values are considered valid (use NotNull for null checks).
 */
public class MaxFractionDigitsValidator implements ConstraintValidator<MaxFractionDigits, BigDecimal> {

    private int maxFractionDigits;

    @Override
    public void initialize(MaxFractionDigits constraint) {
        maxFractionDigits = constraint.value();
    }

    @Override
    public boolean isValid(BigDecimal value, ConstraintValidatorContext context) {
        if (value == null) {
            return true;
        }
        return value.stripTrailingZeros().scale() <= maxFractionDigits;
    }
}
