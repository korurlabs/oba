package com.korur.oba.connect.stalwart.dto;

// 1. Framework-level
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;

// 3. Java SDK
import java.time.DateTimeException;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@DisplayName("An event of a calendar")
class StalwartCalendarEventUnitTest {

    private StalwartCalendarEvent event(LocalDateTime start, String duration, Boolean showWithoutTime) {
        return new StalwartCalendarEvent("e1", "u1", "Demo", null, null, null, null, start,
                StalwartDuration.parse(duration), showWithoutTime, null, null, null, null, null);
    }

    private StalwartCalendarEvent timedEvent() {
        return new StalwartCalendarEvent("e1", "u1", "Demo", null, null, Instant.parse("2027-01-11T09:00:00Z"),
                Instant.parse("2027-01-11T10:00:00Z"), null, null, null, null, null, null, null, null);
    }

    @Nested
    @DisplayName("Creating one")
    class Create {

        @Test
        @DisplayName("What the server leaves out is empty")
        void missingFields_areEmpty() {
            // Act: an event with a title only.
            StalwartCalendarEvent event = event(null, null, null);

            // Assert: nothing to check for null.
            assertThat(event.locations()).isEmpty();
            assertThat(event.virtualLocations()).isEmpty();
            assertThat(event.participants()).isEmpty();
        }

        @Test
        @DisplayName("One that ends after all time is refused at once, not when its last day is shown")
        void endlessEvent_isRefused() {
            // Act and Assert: more years than a date can hold.
            assertThatThrownBy(() -> event(LocalDateTime.parse("2027-01-11T00:00:00"), "P2147483647Y", true))
                    .isInstanceOf(DateTimeException.class);
        }
    }

    @Nested
    @DisplayName("Whether it takes whole days")
    class IsAllDay {

        @Test
        @DisplayName("One shown without a time does")
        void withoutTime_isAllDay() {
            // Act and Assert: a date only.
            assertThat(event(LocalDateTime.parse("2027-01-11T00:00:00"), null, true).isAllDay()).isTrue();
        }

        @ParameterizedTest(name = "{0}")
        @NullSource
        @ValueSource(booleans = false)
        @DisplayName("One with a time does not, also when the server says nothing about it")
        void withTime_isNotAllDay(Boolean showWithoutTime) {
            // Act and Assert: it has a time.
            assertThat(event(LocalDateTime.parse("2027-01-11T10:00:00"), "PT1H", showWithoutTime).isAllDay())
                    .isFalse();
        }
    }

    @Nested
    @DisplayName("Its last day")
    class LastDay {

        @ParameterizedTest(name = "{0} ends on {1}")
        @CsvSource({",2027-01-11", "P1D,2027-01-11", "P1W,2027-01-17"})
        @DisplayName("The last day is part of the event")
        void lastDay_isPartOfTheEvent(String duration, String lastDay) {
            // Act and Assert: from the eleventh on.
            assertThat(event(LocalDateTime.parse("2027-01-11T00:00:00"), duration, true).lastDay())
                    .isEqualTo(lastDay);
        }
    }

    @Nested
    @DisplayName("When it starts for somebody")
    class StartsAt {

        @Test
        @DisplayName("A whole day starts at their own midnight")
        void wholeDay_startsAtMidnight() {
            // Act and Assert: three hours before midnight in UTC.
            assertThat(event(LocalDateTime.parse("2027-01-11T00:00:00"), "P1D", true)
                    .startsAt(ZoneId.of("Europe/Istanbul"))).isEqualTo("2027-01-10T21:00:00Z");
        }

        @Test
        @DisplayName("An event with a time starts at the same instant for everybody")
        void timedEvent_startsAtItsInstant() {
            // Act and Assert: whatever the zone.
            assertThat(timedEvent().startsAt(ZoneId.of("Europe/Istanbul"))).isEqualTo("2027-01-11T09:00:00Z");
        }
    }

    @Nested
    @DisplayName("When it ends for somebody")
    class EndsAt {

        @Test
        @DisplayName("A whole day ends at their midnight after its last day")
        void wholeDay_endsAtMidnight() {
            // Act and Assert: two days, three hours before midnight in UTC.
            assertThat(event(LocalDateTime.parse("2027-01-11T00:00:00"), "P2D", true)
                    .endsAt(ZoneId.of("Europe/Istanbul"))).isEqualTo("2027-01-12T21:00:00Z");
        }

        @Test
        @DisplayName("An event with a time ends at the same instant for everybody")
        void timedEvent_endsAtItsInstant() {
            // Act and Assert: whatever the zone.
            assertThat(timedEvent().endsAt(ZoneId.of("Europe/Istanbul"))).isEqualTo("2027-01-11T10:00:00Z");
        }
    }
}
