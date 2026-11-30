package com.korur.oba.dojo.annotation;

// 2. Third-party
import jakarta.validation.Constraint;
import jakarta.validation.Payload;

// 3. Java SDK
import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

// 4. Internal
import com.korur.oba.dojo.validator.MaxFractionDigitsValidator;

/**
 * Validates that a BigDecimal value has at most the given number of decimals, counted on the value
 * itself and not on how the client wrote it.
 *
 * Jackson keeps the scale of the sent text, so "9.70" arrives with two decimals although it is the
 * same number as "9.7". {@link jakarta.validation.constraints.Digits} counts that scale and refuses
 * it; this constraint ignores trailing zeros, so "9.70" passes a limit of one and "9.75" does not.
 * Null passes, so the field needs NotNull when it is required. The check is done by
 * {@link MaxFractionDigitsValidator}.
 *
 * @see MaxFractionDigitsValidator
 */
@Target({ElementType.FIELD})
@Retention(RetentionPolicy.RUNTIME)
@Documented
@Constraint(validatedBy = MaxFractionDigitsValidator.class)
public @interface MaxFractionDigits {

    /**
     * Highest number of decimals the value may have after trailing zeros are removed.
     */
    int value();

    String message() default "must have at most {value} decimals";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};
}
