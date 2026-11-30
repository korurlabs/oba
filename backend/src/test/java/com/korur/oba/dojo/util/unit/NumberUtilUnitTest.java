package com.korur.oba.dojo.util.unit;

// 1. Framework-level
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

// 2. Third-party

// 3. Java SDK
import java.util.Optional;

// 4. Internal
import com.korur.oba.dojo.util.NumberUtil;

class NumberUtilUnitTest {

    @Test
    void parseInt_nullValue_returnsEmpty() {
        // Act
        Optional<Integer> result = NumberUtil.parseInt(null);

        // Assert
        assertTrue(result.isEmpty());
    }

    @Test
    void parseInt_digits_returnsNumber() {
        // Act
        Optional<Integer> result = NumberUtil.parseInt("42");

        // Assert
        assertEquals(Optional.of(42), result);
    }

    @Test
    void parseInt_largestInt_returnsNumber() {
        // Act
        Optional<Integer> result = NumberUtil.parseInt("2147483647");

        // Assert
        assertEquals(Optional.of(Integer.MAX_VALUE), result);
    }

    @Test
    void parseInt_numberAboveTheIntRange_returnsEmpty() {
        // Act
        Optional<Integer> result = NumberUtil.parseInt("99999999999");

        // Assert
        assertTrue(result.isEmpty());
    }

    @Test
    void parseInt_notANumber_returnsEmpty() {
        // Act
        Optional<Integer> result = NumberUtil.parseInt("seven");

        // Assert
        assertTrue(result.isEmpty());
    }
}
