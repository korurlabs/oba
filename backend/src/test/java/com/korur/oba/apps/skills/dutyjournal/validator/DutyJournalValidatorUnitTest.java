package com.korur.oba.apps.skills.dutyjournal.validator;

// 1. Framework-level

// 2. Third-party
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Mockito;
import org.mockito.invocation.Invocation;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

// 3. Java SDK
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.skills.dutyjournal.dto.internal.DutyJournalTextsInternal;
import com.korur.oba.apps.skills.dutyjournal.support.DutyJournalFixture;
import com.korur.oba.dojo.exception.internal.business.ConflictException;
import com.korur.oba.dojo.exception.internal.business.ValidationException;
import com.korur.oba.dojo.logging.service.LoggingService;

/**
 * Purpose:
 * Proves the checks of a new journal entry: which texts it may hold and how many entries one agent run may add.
 *
 * Bigger picture:
 * The agent corrects its entry by the error code alone, so each text must be refused with its own code. The texts may
 * repeat what a customer wrote, so a refused one must stay out of the logs.
 *
 * @docType STANDARD
 * @author oba-agent-1
 * @since 2026-12-29
 * @updated 2026-12-29
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("Rules of a new journal entry")
class DutyJournalValidatorUnitTest {

    private static final String EMOJI = "\uD83D\uDE00";
    private static final String HEART_WITH_VARIATION_SELECTOR = "\u2764\uFE0F";
    private static final String NO_BREAK_SPACE = "\u00A0";
    private static final String NUL = "\u0000";
    private static final String UNPAIRED_SURROGATE = "\uD83D";

    private final UUID runId = UUID.randomUUID();

    // Takes the refusal logs; the tests only check that no text is in them.
    @Mock
    private LoggingService loggingService;

    @InjectMocks
    private DutyJournalValidator dutyJournalValidator;

    @Nested
    @DisplayName("Checking the three texts of a new entry")
    class EnsureTextsStorable {

        // Every kind of text an entry may not hold, with a name for the test report.
        private static List<Arguments> refusedTexts() {
            return List.of(
                    Arguments.of("missing", null),
                    Arguments.of("empty", ""),
                    Arguments.of("only spaces", "   "),
                    Arguments.of("2000 spaces", " ".repeat(2000)),
                    Arguments.of("only no-break spaces", NO_BREAK_SPACE.repeat(3)),
                    Arguments.of("2001 characters", "a".repeat(2001)),
                    Arguments.of("a NUL inside", "Sample" + NUL + "text"),
                    Arguments.of("an unpaired surrogate", "Sample" + UNPAIRED_SURROGATE + "text"));
        }

        // Texts at the edge of what an entry may hold, with a name for the test report.
        private static List<Arguments> acceptedTexts() {
            return List.of(
                    Arguments.of("exactly 2000 characters", "a".repeat(2000)),
                    Arguments.of("2000 emoji", EMOJI.repeat(2000)),
                    Arguments.of("line breaks", "First line\nSecond line\r\nThird line"),
                    Arguments.of("an emoji with a variation selector", "Sample " + HEART_WITH_VARIATION_SELECTOR));
        }

        // Refused texts that hold a recognizable sentence, with a name for the test report.
        private static List<Arguments> refusedTextsWithASentence() {
            return List.of(
                    Arguments.of("too long", DutyJournalFixture.OBSERVATION + "a".repeat(2000)),
                    Arguments.of("a NUL inside", DutyJournalFixture.OBSERVATION + NUL),
                    Arguments.of("an unpaired surrogate", DutyJournalFixture.OBSERVATION + UNPAIRED_SURROGATE));
        }

        @ParameterizedTest(name = "{0}")
        @MethodSource("refusedTexts")
        @DisplayName("An observation that is missing, blank, too long or not storable is refused with its own code")
        void badObservation_isRefusedWithItsOwnCode(String kindOfText, String observation) {
            // Arrange: only the observation is bad.
            DutyJournalTextsInternal texts = new DutyJournalTextsInternal(observation, DutyJournalFixture.ACTION,
                    DutyJournalFixture.REASON);

            // Act and Assert: the code names the observation, and the answer echoes nothing.
            assertThatThrownBy(() -> dutyJournalValidator.ensureTextsStorable(runId, texts))
                    .isInstanceOfSatisfying(ValidationException.class, (ValidationException refusal) -> {
                        assertThat(refusal.getErrorCode()).isEqualTo("KAY_DTY_005");
                        assertThat(refusal.getErrorValues()).isNull();
                    });
        }

        @ParameterizedTest(name = "{0}")
        @MethodSource("refusedTexts")
        @DisplayName("An action that is missing, blank, too long or not storable is refused with its own code")
        void badAction_isRefusedWithItsOwnCode(String kindOfText, String action) {
            // Arrange: only the action is bad.
            DutyJournalTextsInternal texts = new DutyJournalTextsInternal(DutyJournalFixture.OBSERVATION, action,
                    DutyJournalFixture.REASON);

            // Act and Assert: the code names the action, and the answer echoes nothing.
            assertThatThrownBy(() -> dutyJournalValidator.ensureTextsStorable(runId, texts))
                    .isInstanceOfSatisfying(ValidationException.class, (ValidationException refusal) -> {
                        assertThat(refusal.getErrorCode()).isEqualTo("KAY_DTY_006");
                        assertThat(refusal.getErrorValues()).isNull();
                    });
        }

        @ParameterizedTest(name = "{0}")
        @MethodSource("refusedTexts")
        @DisplayName("A reason that is missing, blank, too long or not storable is refused with its own code")
        void badReason_isRefusedWithItsOwnCode(String kindOfText, String reason) {
            // Arrange: only the reason is bad.
            DutyJournalTextsInternal texts = new DutyJournalTextsInternal(DutyJournalFixture.OBSERVATION,
                    DutyJournalFixture.ACTION, reason);

            // Act and Assert: the code names the reason, and the answer echoes nothing.
            assertThatThrownBy(() -> dutyJournalValidator.ensureTextsStorable(runId, texts))
                    .isInstanceOfSatisfying(ValidationException.class, (ValidationException refusal) -> {
                        assertThat(refusal.getErrorCode()).isEqualTo("KAY_DTY_007");
                        assertThat(refusal.getErrorValues()).isNull();
                    });
        }

        @Test
        @DisplayName("When several texts are bad, the first one decides the code")
        void severalBadTexts_areRefusedWithTheCodeOfTheFirst() {
            // Arrange: the action and the reason are both missing.
            DutyJournalTextsInternal texts = new DutyJournalTextsInternal(DutyJournalFixture.OBSERVATION, null, null);

            // Act and Assert: the code names the action, which comes before the reason.
            assertThatThrownBy(() -> dutyJournalValidator.ensureTextsStorable(runId, texts))
                    .isInstanceOfSatisfying(ValidationException.class, (ValidationException refusal) ->
                            assertThat(refusal.getErrorCode()).isEqualTo("KAY_DTY_006"));
        }

        @ParameterizedTest(name = "{0}")
        @MethodSource("acceptedTexts")
        @DisplayName("Texts of up to 2000 characters, with line breaks and emoji, are accepted")
        void storableTexts_pass(String kindOfText, String text) {
            // Arrange: all three texts are of this kind.
            DutyJournalTextsInternal texts = new DutyJournalTextsInternal(text, text, text);

            // Act and Assert: the entry may be stored.
            assertThatCode(() -> dutyJournalValidator.ensureTextsStorable(runId, texts)).doesNotThrowAnyException();
        }

        @ParameterizedTest(name = "{0}")
        @MethodSource("refusedTextsWithASentence")
        @DisplayName("A refused text never reaches a log line")
        void refusedText_staysOutOfTheLogs(String kindOfText, String observation) {
            // Arrange: the observation is bad, and the other two texts are fine.
            DutyJournalTextsInternal texts = new DutyJournalTextsInternal(observation, DutyJournalFixture.ACTION,
                    DutyJournalFixture.REASON);

            // Act: the entry is refused.
            assertThatThrownBy(() -> dutyJournalValidator.ensureTextsStorable(runId, texts))
                    .isInstanceOf(ValidationException.class);

            // Assert: nothing handed to the log holds the sentence of the refused text or one of the other texts.
            for (Invocation invocation : Mockito.mockingDetails(loggingService).getInvocations()) {
                for (Object argument : invocation.getArguments()) {
                    assertThat(String.valueOf(argument)).doesNotContain(DutyJournalFixture.OBSERVATION,
                            DutyJournalFixture.ACTION, DutyJournalFixture.REASON);
                }
            }
        }
    }

    @Nested
    @DisplayName("Checking whether an agent run may add another entry")
    class EnsureRunHasRoomForEntry {

        @Test
        @DisplayName("A run with 19 entries may add one more")
        void nineteenEntries_leaveRoom() {
            // Act and Assert: the twentieth entry is allowed.
            assertThatCode(() -> dutyJournalValidator.ensureRunHasRoomForEntry(runId, 19L)).doesNotThrowAnyException();
        }

        @ParameterizedTest
        @ValueSource(longs = {20L, 21L})
        @DisplayName("A run with 20 or more entries is refused, without details")
        void twentyOrMoreEntries_areRefusedAsFull(long entriesOfTheRun) {
            // Act and Assert: the entry conflicts with the full journal of the run, and the answer echoes nothing.
            assertThatThrownBy(() -> dutyJournalValidator.ensureRunHasRoomForEntry(runId, entriesOfTheRun))
                    .isInstanceOfSatisfying(ConflictException.class, (ConflictException refusal) -> {
                        assertThat(refusal.getErrorCode()).isEqualTo("KAY_DTY_008");
                        assertThat(refusal.getErrorValues()).isNull();
                    });
        }
    }
}
