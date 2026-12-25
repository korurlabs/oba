package com.korur.oba.connect.stalwart.dto;

// 1. Framework-level
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

// 3. Java SDK
import java.time.DateTimeException;
import java.time.Duration;
import java.time.Period;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@DisplayName("How long an event takes")
class StalwartDurationUnitTest {

    @Nested
    @DisplayName("Reading a duration")
    class Parse {

        @ParameterizedTest(name = "{0}")
        @CsvSource({",P0D,PT0S", "'',P0D,PT0S", "P1W,P7D,PT0S", "P2D,P2D,PT0S", "PT30M,P0D,PT30M", "P1DT2H,P1D,PT2H"})
        @DisplayName("The days are kept apart from the hours")
        void duration_isSplit(String text, Period days, Duration time) {
            // Act and Assert: both parts.
            assertThat(StalwartDuration.parse(text)).isEqualTo(new StalwartDuration(days, time));
        }

        @ParameterizedTest(name = "{0}")
        @ValueSource(strings = {"long", "P", "PT", "1 hour"})
        @DisplayName("Anything else is refused")
        void otherText_isRefused(String text) {
            // Act and Assert: no duration.
            assertThatThrownBy(() -> StalwartDuration.parse(text)).isInstanceOf(DateTimeException.class);
        }
    }
}
