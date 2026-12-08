package com.korur.oba.connect.azure.helper;

// 1. Framework-level
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;

// 2. Third-party

// 3. Java SDK
import java.time.Instant;
import java.time.LocalTime;

// 4. Internal

class AzureBackupValueParserUnitTest {

    @Nested
    @DisplayName("parseTime")
    class ParseTime {

        @Test
        @DisplayName("A moment written with Z and seven fraction digits is read as that instant")
        void zuluWithLongFraction_givesInstant() {
            // Arrange: a moment as Azure Backup writes it.
            String text = "2026-12-08T04:01:24.1373446Z";

            // Act: read it.
            Instant result = AzureBackupValueParser.parseTime(text);

            // Assert: the instant is the same moment.
            assertThat(result).isEqualTo(Instant.parse("2026-12-08T04:01:24.137344600Z"));
        }

        @Test
        @DisplayName("A moment with an offset is moved to UTC")
        void offsetMoment_isMovedToUtc() {
            // Arrange: a moment two hours ahead of UTC.
            String text = "2026-12-08T06:00:00+02:00";

            // Act: read it.
            Instant result = AzureBackupValueParser.parseTime(text);

            // Assert: it reads as 04:00 UTC.
            assertThat(result).isEqualTo(Instant.parse("2026-12-08T04:00:00Z"));
        }

        @ParameterizedTest
        @NullAndEmptySource
        @ValueSource(strings = {"   ", "yesterday", "2026-12-08"})
        @DisplayName("An absent or malformed moment reads as unknown")
        void absentOrMalformed_givesNull(String text) {
            // Arrange: the text comes from the parameter.

            // Act: read it.
            Instant result = AzureBackupValueParser.parseTime(text);

            // Assert: nothing is returned.
            assertThat(result).isNull();
        }
    }

    @Nested
    @DisplayName("parseDurationSeconds")
    class ParseDurationSeconds {

        @ParameterizedTest
        @CsvSource({
                "00:16:57.4551819, 1017",
                "00:00:05, 5",
                "01:02:03, 3723",
                "1.00:00:00, 86400",
                "2.03:00:10.5, 183610"
        })
        @DisplayName("A .NET time span is read as whole seconds and the fraction is dropped")
        void timeSpan_givesWholeSeconds(String text, long expected) {
            // Arrange: the time span comes from the parameter.

            // Act: read it.
            Long result = AzureBackupValueParser.parseDurationSeconds(text);

            // Assert: whole seconds.
            assertThat(result).isEqualTo(expected);
        }

        @ParameterizedTest
        @NullAndEmptySource
        @ValueSource(strings = {"   ", "PT5M", "16:57", "abc", "00:16:57:1"})
        @DisplayName("An absent or malformed duration reads as unknown")
        void absentOrMalformed_givesNull(String text) {
            // Arrange: the text comes from the parameter.

            // Act: read it.
            Long result = AzureBackupValueParser.parseDurationSeconds(text);

            // Assert: nothing is returned.
            assertThat(result).isNull();
        }

        @Test
        @DisplayName("A duration whose days part is too long to count reads as unknown")
        void daysPartTooLong_givesNull() {
            // Arrange: a time span with a days part of 20 digits.
            String text = "12345678901234567890.00:00:00";

            // Act: read it.
            Long result = AzureBackupValueParser.parseDurationSeconds(text);

            // Assert: nothing is returned.
            assertThat(result).isNull();
        }

        @Test
        @DisplayName("A days part that fits a long but overflows in seconds reads as unknown")
        void daysPartOverflowsInSeconds_givesNull() {
            // Arrange: a time span whose days part is the largest long.
            String text = "9223372036854775807.00:00:00";

            // Act: read it.
            Long result = AzureBackupValueParser.parseDurationSeconds(text);

            // Assert: nothing is returned.
            assertThat(result).isNull();
        }
    }

    @Nested
    @DisplayName("parseScheduleTimeUtc")
    class ParseScheduleTimeUtc {

        @Test
        @DisplayName("A schedule starting at 04:00 UTC runs at 04:00")
        void utcStart_givesTimeOfDay() {
            // Arrange: a daily schedule in UTC.
            String interval = "R/2025-10-07T04:00:00+00:00/P1D";

            // Act: read the time.
            LocalTime result = AzureBackupValueParser.parseScheduleTimeUtc(interval);

            // Assert: 04:00.
            assertThat(result).isEqualTo(LocalTime.of(4, 0));
        }

        @Test
        @DisplayName("A start in another offset is moved to UTC")
        void offsetStart_isMovedToUtc() {
            // Arrange: a schedule starting at 06:30 two hours ahead of UTC.
            String interval = "R/2025-10-07T06:30:00+02:00/P1W";

            // Act: read the time.
            LocalTime result = AzureBackupValueParser.parseScheduleTimeUtc(interval);

            // Assert: 04:30 UTC.
            assertThat(result).isEqualTo(LocalTime.of(4, 30));
        }

        @ParameterizedTest
        @NullAndEmptySource
        @ValueSource(strings = {"P1D", "R/P1D", "R/nonsense/P1D", "R/2025-10-07T04:00:00+00:00/P1D/extra"})
        @DisplayName("An absent or malformed schedule says no time")
        void absentOrMalformed_givesNull(String interval) {
            // Arrange: the interval comes from the parameter.

            // Act: read the time.
            LocalTime result = AzureBackupValueParser.parseScheduleTimeUtc(interval);

            // Assert: nothing is returned.
            assertThat(result).isNull();
        }
    }

    @Nested
    @DisplayName("parseSchedulePeriod")
    class ParseSchedulePeriod {

        @ParameterizedTest
        @ValueSource(strings = {"P1D", "P1W", "PT6H"})
        @DisplayName("The period of a schedule is returned as Azure writes it")
        void period_isReturnedAsWritten(String period) {
            // Arrange: a schedule with the period from the parameter.
            String interval = "R/2025-10-07T04:00:00+00:00/" + period;

            // Act: read the period.
            String result = AzureBackupValueParser.parseSchedulePeriod(interval);

            // Assert: the period as written.
            assertThat(result).isEqualTo(period);
        }

        @Test
        @DisplayName("A period that does not start as ISO 8601 says no period")
        void notAnIsoPeriod_givesNull() {
            // Arrange: a schedule whose last part is not a period.
            String interval = "R/2025-10-07T04:00:00+00:00/daily";

            // Act: read the period.
            String result = AzureBackupValueParser.parseSchedulePeriod(interval);

            // Assert: nothing is returned.
            assertThat(result).isNull();
        }

        @Test
        @DisplayName("A period too long for the stored column says no period")
        void tooLong_givesNull() {
            // Arrange: a period of more than 16 characters.
            String interval = "R/2025-10-07T04:00:00+00:00/P1Y2M3DT4H5M6S7890";

            // Act: read the period.
            String result = AzureBackupValueParser.parseSchedulePeriod(interval);

            // Assert: nothing is returned.
            assertThat(result).isNull();
        }

        @ParameterizedTest
        @NullAndEmptySource
        @ValueSource(strings = {"P1D", "R/only"})
        @DisplayName("An absent or malformed schedule says no period")
        void absentOrMalformed_givesNull(String interval) {
            // Arrange: the interval comes from the parameter.

            // Act: read the period.
            String result = AzureBackupValueParser.parseSchedulePeriod(interval);

            // Assert: nothing is returned.
            assertThat(result).isNull();
        }
    }

    @Nested
    @DisplayName("parseRetentionDays")
    class ParseRetentionDays {

        @ParameterizedTest
        @CsvSource({
                "P90D, 90",
                "P1W, 7",
                "P2W, 14",
                "P1M, 30",
                "P1Y, 365",
                "P1Y2M3D, 428"
        })
        @DisplayName("A retention period is read as days, a month as 30 and a year as 365")
        void period_givesDays(String text, int expected) {
            // Arrange: the period comes from the parameter.

            // Act: read it.
            Integer result = AzureBackupValueParser.parseRetentionDays(text);

            // Assert: the days.
            assertThat(result).isEqualTo(expected);
        }

        @ParameterizedTest
        @NullAndEmptySource
        @ValueSource(strings = {"   ", "90 days", "PT5M", "forever"})
        @DisplayName("An absent or malformed period reads as unknown")
        void absentOrMalformed_givesNull(String text) {
            // Arrange: the text comes from the parameter.

            // Act: read it.
            Integer result = AzureBackupValueParser.parseRetentionDays(text);

            // Assert: nothing is returned.
            assertThat(result).isNull();
        }
    }
}
