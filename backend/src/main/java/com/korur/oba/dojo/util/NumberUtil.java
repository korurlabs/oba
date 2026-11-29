package com.korur.oba.dojo.util;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.Optional;

// 4. Internal

/**
 * Parses whole numbers that arrive as text a person or an agent wrote, such as a pull request
 * number typed in a search, the round at the end of a sprint name or a unit number in a plan.
 *
 * Text like that can hold a number too large for an int. Every caller then treats the text as
 * holding no number at all, so the parse reports it as an empty result instead of an exception.
 */
public final class NumberUtil {

    private NumberUtil() {
        throw new UnsupportedOperationException("Utility class should not be instantiated");
    }

    /**
     * Parses a decimal int.
     *
     * @param value the digits, optionally signed, may be null
     * @return the number, or empty when the value is null, not a decimal number or outside the int range
     */
    public static Optional<Integer> parseInt(String value) {
        if (value == null) {
            return Optional.empty();
        }
        try {
            return Optional.of(Integer.parseInt(value));
        } catch (NumberFormatException e) {
            // rule-10-no-op -- reason: the empty result tells every caller that the text holds no number
            return Optional.empty();
        }
    }
}
