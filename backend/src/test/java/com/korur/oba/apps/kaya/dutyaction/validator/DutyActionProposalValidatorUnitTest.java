package com.korur.oba.apps.kaya.dutyaction.validator;

// 1. Framework-level
import org.springframework.http.HttpStatus;

// 2. Third-party
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Named;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Mockito;
import org.mockito.invocation.Invocation;
import org.mockito.junit.jupiter.MockitoExtension;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.MissingNode;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

// 3. Java SDK
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kaya.dutyaction.dto.internal.DutyActionProposalInternal;
import com.korur.oba.apps.kaya.dutyaction.enums.DutyActionKind;
import com.korur.oba.apps.kaya.dutyaction.support.DutyActionProposalFixture;
import com.korur.oba.dojo.exception.internal.business.ConflictException;
import com.korur.oba.dojo.exception.internal.business.ValidationException;
import com.korur.oba.dojo.logging.service.LoggingService;

/**
 * Purpose:
 * Proves the checks of a new proposed action: its kind, the shape of its values, its content, how many one agent run
 * may propose, and that a duty gets the same action only once.
 *
 * Bigger picture:
 * The agent corrects its proposal by the error code alone, so each part must be refused with its own code. The content
 * may repeat what a customer wrote, so a refused part must stay out of the logs and the answer.
 *
 * @docType STANDARD
 * @author oba-agent-1
 * @since 2026-12-31
 * @updated 2026-12-31
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("Rules of a new proposed action")
class DutyActionProposalValidatorUnitTest {

    private static final String EMOJI = "\uD83D\uDE00";
    private static final String HEART_WITH_VARIATION_SELECTOR = "\u2764\uFE0F";
    private static final String NO_BREAK_SPACE = "\u00A0";
    private static final String NUL = "\u0000";
    private static final String UNPAIRED_SURROGATE = "\uD83D";

    // Stands in for the words of a customer, which must not come back in a log line or an answer.
    private static final String RECOGNIZABLE_SENTENCE = "The purple teapot sings at noon";

    private final UUID runId = UUID.randomUUID();
    private final UUID dutyId = UUID.randomUUID();

    // Takes the refusal logs; the tests only check that no content is in them.
    @Mock
    private LoggingService loggingService;

    @InjectMocks
    private DutyActionProposalValidator dutyActionProposalValidator;

    @Nested
    @DisplayName("Checking the kind of a proposed action")
    class EnsureKindOnTheList {

        // Every way in which a kind can miss the list, with a name for the test report.
        private static List<Arguments> refusedKinds() {
            return List.of(
                    Arguments.of(Named.of("missing", null)),
                    Arguments.of(Named.of("empty", "")),
                    Arguments.of(Named.of("unknown", "ADS_CAMPAIGN_DELETE")),
                    Arguments.of(Named.of("lower case", "ads_campaign_pause")),
                    Arguments.of(Named.of("spaces between the words", "ADS CAMPAIGN PAUSE")),
                    Arguments.of(Named.of("a leading space", " ADS_CAMPAIGN_PAUSE")),
                    Arguments.of(Named.of("a trailing space", "ADS_CAMPAIGN_PAUSE ")));
        }

        @ParameterizedTest
        @EnumSource(DutyActionKind.class)
        @DisplayName("P1: Every kind on the list is found by its name")
        void kindOnTheList_isReturned(DutyActionKind kind) {
            // Act: the agent names the kind exactly.
            DutyActionKind kindOnTheList = dutyActionProposalValidator.ensureKindOnTheList(runId, kind.name());

            // Assert: the proposal is of that kind.
            assertThat(kindOnTheList).isEqualTo(kind);
        }

        @ParameterizedTest(name = "{0}")
        @MethodSource("refusedKinds")
        @DisplayName("P1: A kind that is missing, unknown or not spelled exactly is refused, without details")
        void kindNotOnTheList_isRefused(String kind) {
            // Act and Assert: the code names the kind, and the answer echoes nothing.
            assertThatThrownBy(() -> dutyActionProposalValidator.ensureKindOnTheList(runId, kind))
                    .isInstanceOfSatisfying(ValidationException.class, (ValidationException refusal) -> {
                        assertThat(refusal.getErrorCode()).isEqualTo("KAY_DTY_013");
                        assertThat(refusal.getStatusCode()).isEqualTo(HttpStatus.UNPROCESSABLE_ENTITY);
                        assertThat(refusal.getErrorValues()).isNull();
                    });
        }

        @ParameterizedTest
        @EnumSource(DutyActionKind.class)
        @DisplayName("P1: The refusal of an unknown kind names every kind that is allowed")
        void refusalOfAnUnknownKind_namesEveryAllowedKind(DutyActionKind allowedKind) {
            // Act and Assert: the agent can read in the message which kinds it may use.
            assertThatThrownBy(() -> dutyActionProposalValidator.ensureKindOnTheList(runId, "ADS_CAMPAIGN_DELETE"))
                    .isInstanceOf(ValidationException.class)
                    .hasMessageContaining(allowedKind.name());
        }

        @Test
        @DisplayName("P6: An unknown kind never reaches a log line or the answer")
        void unknownKind_staysOutOfTheLogsAndTheAnswer() {
            // Act and Assert: the message of the refusal does not repeat the kind.
            assertThatThrownBy(() -> dutyActionProposalValidator.ensureKindOnTheList(runId, RECOGNIZABLE_SENTENCE))
                    .isInstanceOfSatisfying(ValidationException.class, (ValidationException refusal) ->
                            assertThat(refusal.getMessage()).doesNotContain(RECOGNIZABLE_SENTENCE));

            // Assert: nothing handed to the log holds the kind.
            for (Invocation invocation : Mockito.mockingDetails(loggingService).getInvocations()) {
                for (Object argument : invocation.getArguments()) {
                    assertThat(String.valueOf(argument)).doesNotContain(RECOGNIZABLE_SENTENCE);
                }
            }
        }
    }

    @Nested
    @DisplayName("Checking that the values of a proposed action are an object of texts")
    class EnsureValuesAreTexts {

        private static final JsonMapper JSON_MAPPER = new JsonMapper();

        // Everything that is not an object of texts. In an object, a good text comes before the bad value.
        private static List<Arguments> wrongShapes() {
            return List.of(
                    Arguments.of(Named.of("nothing at all", null)),
                    Arguments.of(Named.of("a missing node", MissingNode.getInstance())),
                    Arguments.of(Named.of("a JSON null", JSON_MAPPER.readTree("null"))),
                    Arguments.of(Named.of("a text", JSON_MAPPER.readTree("\"Sample text\""))),
                    Arguments.of(Named.of("a list", JSON_MAPPER.readTree("[\"Sample text\"]"))),
                    Arguments.of(Named.of("a number", JSON_MAPPER.readTree("5"))),
                    Arguments.of(Named.of("a boolean", JSON_MAPPER.readTree("true"))),
                    Arguments.of(Named.of("an object inside", JSON_MAPPER.readTree("{\"a\":\"b\",\"c\":{}}"))),
                    Arguments.of(Named.of("a list inside", JSON_MAPPER.readTree("{\"a\":\"b\",\"c\":[]}"))),
                    Arguments.of(Named.of("a number inside", JSON_MAPPER.readTree("{\"a\":\"b\",\"c\":5}"))),
                    Arguments.of(Named.of("a null inside", JSON_MAPPER.readTree("{\"a\":\"b\",\"c\":null}"))),
                    Arguments.of(Named.of("a boolean inside", JSON_MAPPER.readTree("{\"a\":\"b\",\"c\":true}"))));
        }

        // Refused values that hold the recognizable sentence, each in another place.
        private static List<Arguments> valuesWithARefusedSentence() {
            return List.of(
                    Arguments.of(Named.of("instead of the object", JSON_MAPPER.valueToTree(RECOGNIZABLE_SENTENCE))),
                    Arguments.of(Named.of("in a name", JSON_MAPPER.valueToTree(Map.of(RECOGNIZABLE_SENTENCE, 5)))),
                    Arguments.of(Named.of("in a list",
                            JSON_MAPPER.valueToTree(Map.of("a", List.of(RECOGNIZABLE_SENTENCE))))));
        }

        @ParameterizedTest(name = "{0} values")
        @ValueSource(ints = {0, 1, 20})
        @DisplayName("P2: An object of up to 20 texts has the right shape, also when it is empty")
        void objectOfTexts_passes(int numberOfValues) {
            // Arrange: every value is a text.
            JsonNode values = JSON_MAPPER.valueToTree(someValues(numberOfValues));

            // Act and Assert: the values may be read as texts.
            assertThatCode(() -> dutyActionProposalValidator.ensureValuesAreTexts(runId, values))
                    .doesNotThrowAnyException();
        }

        @ParameterizedTest(name = "{0}")
        @MethodSource("wrongShapes")
        @DisplayName("P2: Values that are not an object of texts are refused, without details")
        void wrongShape_isRefused(JsonNode values) {
            // Act and Assert: the code names the values, and the answer echoes nothing.
            assertThatThrownBy(() -> dutyActionProposalValidator.ensureValuesAreTexts(runId, values))
                    .isInstanceOfSatisfying(ValidationException.class, (ValidationException refusal) -> {
                        assertThat(refusal.getErrorCode()).isEqualTo("KAY_DTY_014");
                        assertThat(refusal.getStatusCode()).isEqualTo(HttpStatus.UNPROCESSABLE_ENTITY);
                        assertThat(refusal.getErrorValues()).isNull();
                    });
        }

        @Test
        @DisplayName("P2: An object of more than 20 texts is refused")
        void moreThanTwentyEntries_areRefused() {
            // Arrange: every value is a text, but there is one too many.
            JsonNode values = JSON_MAPPER.valueToTree(someValues(21));

            // Act and Assert: the code names the values.
            assertThatThrownBy(() -> dutyActionProposalValidator.ensureValuesAreTexts(runId, values))
                    .isInstanceOfSatisfying(ValidationException.class, (ValidationException refusal) ->
                            assertThat(refusal.getErrorCode()).isEqualTo("KAY_DTY_014"));
        }

        @ParameterizedTest(name = "{0}")
        @MethodSource("valuesWithARefusedSentence")
        @DisplayName("P6: No part of refused values reaches a log line or the answer")
        void refusedValues_stayOutOfTheLogsAndTheAnswer(JsonNode values) {
            // Act and Assert: the message of the refusal does not repeat the sentence.
            assertThatThrownBy(() -> dutyActionProposalValidator.ensureValuesAreTexts(runId, values))
                    .isInstanceOfSatisfying(ValidationException.class, (ValidationException refusal) ->
                            assertThat(refusal.getMessage()).doesNotContain(RECOGNIZABLE_SENTENCE));

            // Assert: the refusal is logged, and nothing handed to the log holds the sentence.
            assertThat(Mockito.mockingDetails(loggingService).getInvocations()).isNotEmpty();
            for (Invocation invocation : Mockito.mockingDetails(loggingService).getInvocations()) {
                for (Object argument : invocation.getArguments()) {
                    assertThat(String.valueOf(argument)).doesNotContain(RECOGNIZABLE_SENTENCE);
                }
            }
        }
    }

    @Nested
    @DisplayName("Checking the values, the reason and the expectation of a proposed action")
    class EnsureContentStorable {

        // Every name a value may not have, with a name for the test report.
        private static List<Arguments> refusedNames() {
            return List.of(
                    Arguments.of(Named.of("missing", null)), Arguments.of(Named.of("empty", "")),
                    Arguments.of(Named.of("starts with a digit", "1campaign")),
                    Arguments.of(Named.of("starts with an underscore", "_campaign")),
                    Arguments.of(Named.of("a Cyrillic look-alike letter", "c\u0430mpaign")),
                    Arguments.of(Named.of("a space inside", "campaign name")),
                    Arguments.of(Named.of("a line break inside", "campaign\nname")),
                    Arguments.of(Named.of("a line break at the end", "campaign\n")),
                    Arguments.of(Named.of("101 characters", "a".repeat(101))));
        }

        // Names at the edge of what a value may have, with a name for the test report.
        private static List<Arguments> acceptedNames() {
            return List.of(
                    Arguments.of(Named.of("exactly 100 characters", "a".repeat(100))),
                    Arguments.of(Named.of("an underscore, a dot and a hyphen", "campaign_name.first-part")));
        }

        // Every kind of text a proposal may not hold, with a name for the test report.
        private static List<Arguments> refusedTexts() {
            return List.of(
                    Arguments.of(Named.of("missing", null)),
                    Arguments.of(Named.of("empty", "")),
                    Arguments.of(Named.of("only spaces", "   ")),
                    Arguments.of(Named.of("2000 spaces", " ".repeat(2000))),
                    Arguments.of(Named.of("only no-break spaces", NO_BREAK_SPACE.repeat(3))),
                    Arguments.of(Named.of("2001 characters", "a".repeat(2001))),
                    Arguments.of(Named.of("a NUL inside", "Sample" + NUL + "text")),
                    Arguments.of(Named.of("an unpaired surrogate", "Sample" + UNPAIRED_SURROGATE + "text")));
        }

        // Texts at the edge of what a proposal may hold, with a name for the test report.
        private static List<Arguments> acceptedTexts() {
            return List.of(
                    Arguments.of(Named.of("exactly 2000 characters", "a".repeat(2000))),
                    Arguments.of(Named.of("2000 emoji", EMOJI.repeat(2000))),
                    Arguments.of(Named.of("line breaks", "First line\nSecond line\r\nThird line")),
                    Arguments.of(Named.of("an emoji with a variation selector", "Sample " + HEART_WITH_VARIATION_SELECTOR)));
        }

        // Proposals with one refused part that holds the recognizable sentence, with a name for the test report.
        private static List<Arguments> proposalsWithARefusedSentence() {
            String refusedText = RECOGNIZABLE_SENTENCE + NUL;
            return List.of(
                    Arguments.of(Named.of("in a value", aProposalWithValues(Map.of("campaign", refusedText)))),
                    Arguments.of(Named.of("in a name", aProposalWithValues(Map.of(RECOGNIZABLE_SENTENCE, "sample-campaign")))),
                    Arguments.of(Named.of("in the reason", aProposalWithTexts(refusedText, DutyActionProposalFixture.EXPECTATION))),
                    Arguments.of(Named.of("in the expectation", aProposalWithTexts(DutyActionProposalFixture.REASON, refusedText))));
        }

        @Test
        @DisplayName("P2: A proposal without values is refused")
        void missingValues_areRefused() {
            // Arrange: the values are not there at all.
            DutyActionProposalInternal proposal = aProposalWithValues(null);

            // Act and Assert: the code names the values, and the answer echoes nothing.
            assertThatThrownBy(() -> dutyActionProposalValidator.ensureContentStorable(runId, proposal))
                    .isInstanceOfSatisfying(ValidationException.class, (ValidationException refusal) -> {
                        assertThat(refusal.getErrorCode()).isEqualTo("KAY_DTY_014");
                        assertThat(refusal.getStatusCode()).isEqualTo(HttpStatus.UNPROCESSABLE_ENTITY);
                        assertThat(refusal.getErrorValues()).isNull();
                    });
        }

        @ParameterizedTest(name = "{0} values")
        @ValueSource(ints = {0, 21})
        @DisplayName("P2: A proposal with no value or more than 20 values is refused")
        void numberOfValuesOutsideTheLimits_isRefused(int numberOfValues) {
            // Arrange: every value is fine, but there are too few or too many of them.
            DutyActionProposalInternal proposal = aProposalWithValues(someValues(numberOfValues));

            // Act and Assert: the code names the values, and the answer echoes nothing.
            assertThatThrownBy(() -> dutyActionProposalValidator.ensureContentStorable(runId, proposal))
                    .isInstanceOfSatisfying(ValidationException.class, (ValidationException refusal) -> {
                        assertThat(refusal.getErrorCode()).isEqualTo("KAY_DTY_014");
                        assertThat(refusal.getStatusCode()).isEqualTo(HttpStatus.UNPROCESSABLE_ENTITY);
                        assertThat(refusal.getErrorValues()).isNull();
                    });
        }

        @ParameterizedTest(name = "{0} values")
        @ValueSource(ints = {1, 20})
        @DisplayName("P4: A proposal with 1 value or with 20 values is accepted")
        void numberOfValuesAtTheLimits_passes(int numberOfValues) {
            // Arrange: the fewest and the most values a proposal may have.
            DutyActionProposalInternal proposal = aProposalWithValues(someValues(numberOfValues));

            // Act and Assert: the proposal may be stored.
            assertThatCode(() -> dutyActionProposalValidator.ensureContentStorable(runId, proposal))
                    .doesNotThrowAnyException();
        }

        @ParameterizedTest(name = "{0}")
        @MethodSource("refusedNames")
        @DisplayName("P2: A bad name is refused, also after good ones")
        void badName_isRefused(String name) {
            // Arrange: two good values come first, so the check has to read on to the bad name.
            Map<String, String> values = DutyActionProposalFixture.sampleValues();
            values.put(name, "Sample text");
            DutyActionProposalInternal proposal = aProposalWithValues(values);

            // Act and Assert: the code names the values, and the answer echoes nothing.
            assertThatThrownBy(() -> dutyActionProposalValidator.ensureContentStorable(runId, proposal))
                    .isInstanceOfSatisfying(ValidationException.class, (ValidationException refusal) -> {
                        assertThat(refusal.getErrorCode()).isEqualTo("KAY_DTY_014");
                        assertThat(refusal.getStatusCode()).isEqualTo(HttpStatus.UNPROCESSABLE_ENTITY);
                        assertThat(refusal.getErrorValues()).isNull();
                    });
        }

        @ParameterizedTest(name = "{0}")
        @MethodSource("acceptedNames")
        @DisplayName("P4: A name of up to 100 characters, with underscores, dots and hyphens, is accepted")
        void allowedName_passes(String name) {
            // Arrange: the only value has this name.
            DutyActionProposalInternal proposal = aProposalWithValues(Map.of(name, "Sample text"));

            // Act and Assert: the proposal may be stored.
            assertThatCode(() -> dutyActionProposalValidator.ensureContentStorable(runId, proposal))
                    .doesNotThrowAnyException();
        }

        @ParameterizedTest(name = "{0}")
        @MethodSource("refusedTexts")
        @DisplayName("P2: A value that is missing, blank, too long or not storable is refused, also after good ones")
        void badValue_isRefused(String text) {
            // Arrange: two good values come first, so the check has to read on to the bad one.
            Map<String, String> values = DutyActionProposalFixture.sampleValues();
            values.put("budget", text);
            DutyActionProposalInternal proposal = aProposalWithValues(values);

            // Act and Assert: the code names the values, and the answer echoes nothing.
            assertThatThrownBy(() -> dutyActionProposalValidator.ensureContentStorable(runId, proposal))
                    .isInstanceOfSatisfying(ValidationException.class, (ValidationException refusal) -> {
                        assertThat(refusal.getErrorCode()).isEqualTo("KAY_DTY_014");
                        assertThat(refusal.getStatusCode()).isEqualTo(HttpStatus.UNPROCESSABLE_ENTITY);
                        assertThat(refusal.getErrorValues()).isNull();
                    });
        }

        @ParameterizedTest(name = "{0}")
        @MethodSource("refusedTexts")
        @DisplayName("P3: A reason that is missing, blank, too long or not storable is refused with its own code")
        void badReason_isRefusedWithItsOwnCode(String reason) {
            // Arrange: only the reason is bad.
            DutyActionProposalInternal proposal = aProposalWithTexts(reason, DutyActionProposalFixture.EXPECTATION);

            // Act and Assert: the code names the reason, and the answer echoes nothing.
            assertThatThrownBy(() -> dutyActionProposalValidator.ensureContentStorable(runId, proposal))
                    .isInstanceOfSatisfying(ValidationException.class, (ValidationException refusal) -> {
                        assertThat(refusal.getErrorCode()).isEqualTo("KAY_DTY_015");
                        assertThat(refusal.getStatusCode()).isEqualTo(HttpStatus.UNPROCESSABLE_ENTITY);
                        assertThat(refusal.getErrorValues()).isNull();
                    });
        }

        @ParameterizedTest(name = "{0}")
        @MethodSource("refusedTexts")
        @DisplayName("P3: An expectation that is missing, blank, too long or not storable is refused with its own code")
        void badExpectation_isRefusedWithItsOwnCode(String expectation) {
            // Arrange: only the expectation is bad.
            DutyActionProposalInternal proposal = aProposalWithTexts(DutyActionProposalFixture.REASON, expectation);

            // Act and Assert: the code names the expectation, and the answer echoes nothing.
            assertThatThrownBy(() -> dutyActionProposalValidator.ensureContentStorable(runId, proposal))
                    .isInstanceOfSatisfying(ValidationException.class, (ValidationException refusal) -> {
                        assertThat(refusal.getErrorCode()).isEqualTo("KAY_DTY_016");
                        assertThat(refusal.getStatusCode()).isEqualTo(HttpStatus.UNPROCESSABLE_ENTITY);
                        assertThat(refusal.getErrorValues()).isNull();
                    });
        }

        @ParameterizedTest(name = "{0}")
        @MethodSource("acceptedTexts")
        @DisplayName("P4: Texts of up to 2000 characters, with line breaks and emoji, are accepted")
        void storableTexts_pass(String text) {
            // Arrange: the value, the reason and the expectation are all of this kind.
            DutyActionProposalInternal proposal = new DutyActionProposalInternal(
                    DutyActionKind.ADS_CAMPAIGN_PAUSE.name(), Map.of("campaign", text), text, text);

            // Act and Assert: the proposal may be stored.
            assertThatCode(() -> dutyActionProposalValidator.ensureContentStorable(runId, proposal))
                    .doesNotThrowAnyException();
        }

        @Test
        @DisplayName("P3: When the values, the reason and the expectation are all bad, the values decide the code")
        void everyPartBad_isRefusedWithTheCodeOfTheValues() {
            // Arrange: nothing but the kind is there.
            DutyActionProposalInternal proposal = new DutyActionProposalInternal(
                    DutyActionKind.ADS_CAMPAIGN_PAUSE.name(), null, null, null);

            // Act and Assert: the code names the values, which come first, and the answer echoes nothing.
            assertThatThrownBy(() -> dutyActionProposalValidator.ensureContentStorable(runId, proposal))
                    .isInstanceOfSatisfying(ValidationException.class, (ValidationException refusal) -> {
                        assertThat(refusal.getErrorCode()).isEqualTo("KAY_DTY_014");
                        assertThat(refusal.getStatusCode()).isEqualTo(HttpStatus.UNPROCESSABLE_ENTITY);
                        assertThat(refusal.getErrorValues()).isNull();
                    });
        }

        @Test
        @DisplayName("P3: A value that is there but bad decides the code before a bad reason and expectation")
        void badValueAndTexts_areRefusedWithTheCodeOfTheValues() {
            // Arrange: the only value is empty, and both texts are missing.
            DutyActionProposalInternal proposal = new DutyActionProposalInternal(
                    DutyActionKind.ADS_CAMPAIGN_PAUSE.name(), Map.of("campaign", ""), null, null);

            // Act and Assert: the code names the values, which are read before the texts.
            assertThatThrownBy(() -> dutyActionProposalValidator.ensureContentStorable(runId, proposal))
                    .isInstanceOfSatisfying(ValidationException.class, (ValidationException refusal) -> {
                        assertThat(refusal.getErrorCode()).isEqualTo("KAY_DTY_014");
                        assertThat(refusal.getStatusCode()).isEqualTo(HttpStatus.UNPROCESSABLE_ENTITY);
                        assertThat(refusal.getErrorValues()).isNull();
                    });
        }

        @Test
        @DisplayName("P3: When the reason and the expectation are both bad, the reason decides the code")
        void badReasonAndExpectation_areRefusedWithTheCodeOfTheReason() {
            // Arrange: the values are fine, and both texts are missing.
            DutyActionProposalInternal proposal = aProposalWithTexts(null, null);

            // Act and Assert: the code names the reason, which comes before the expectation.
            assertThatThrownBy(() -> dutyActionProposalValidator.ensureContentStorable(runId, proposal))
                    .isInstanceOfSatisfying(ValidationException.class, (ValidationException refusal) -> {
                        assertThat(refusal.getErrorCode()).isEqualTo("KAY_DTY_015");
                        assertThat(refusal.getStatusCode()).isEqualTo(HttpStatus.UNPROCESSABLE_ENTITY);
                        assertThat(refusal.getErrorValues()).isNull();
                    });
        }

        @ParameterizedTest(name = "{0}")
        @MethodSource("proposalsWithARefusedSentence")
        @DisplayName("P6: No content of a refused proposal reaches a log line or the answer")
        void refusedContent_staysOutOfTheLogsAndTheAnswer(DutyActionProposalInternal proposal) {
            // Act and Assert: the message of the refusal repeats no part of the proposal.
            assertThatThrownBy(() -> dutyActionProposalValidator.ensureContentStorable(runId, proposal))
                    .isInstanceOfSatisfying(ValidationException.class, (ValidationException refusal) ->
                            assertThat(refusal.getMessage()).doesNotContain(RECOGNIZABLE_SENTENCE, "sample-campaign",
                                    DutyActionProposalFixture.REASON, DutyActionProposalFixture.EXPECTATION));

            // Assert: nothing handed to the log holds the refused sentence or one of the other parts.
            for (Invocation invocation : Mockito.mockingDetails(loggingService).getInvocations()) {
                for (Object argument : invocation.getArguments()) {
                    assertThat(String.valueOf(argument)).doesNotContain(RECOGNIZABLE_SENTENCE, "sample-campaign",
                            DutyActionProposalFixture.REASON, DutyActionProposalFixture.EXPECTATION);
                }
            }
        }
    }

    @Nested
    @DisplayName("Checking whether an agent run may propose another action")
    class EnsureRunHasRoomForProposal {

        @Test
        @DisplayName("P5: A run with 19 proposals may make one more")
        void nineteenProposals_leaveRoom() {
            // Act and Assert: the twentieth proposal is allowed.
            assertThatCode(() -> dutyActionProposalValidator.ensureRunHasRoomForProposal(runId, 19L))
                    .doesNotThrowAnyException();
        }

        @ParameterizedTest(name = "{0} proposals")
        @ValueSource(longs = {20L, 21L})
        @DisplayName("P5: A run with 20 or more proposals is refused, without details")
        void twentyOrMoreProposals_areRefusedAsFull(long proposalsOfTheRun) {
            // Act and Assert: the proposal conflicts with those the run already made, and the answer echoes nothing.
            assertThatThrownBy(() -> dutyActionProposalValidator.ensureRunHasRoomForProposal(runId, proposalsOfTheRun))
                    .isInstanceOfSatisfying(ConflictException.class, (ConflictException refusal) -> {
                        assertThat(refusal.getErrorCode()).isEqualTo("KAY_DTY_018");
                        assertThat(refusal.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
                        assertThat(refusal.getErrorValues()).isNull();
                    });
        }
    }

    @Nested
    @DisplayName("Checking whether the duty already has the proposed action")
    class EnsureActionNotProposedYet {

        @Test
        @DisplayName("P5: An action that the duty does not have yet is accepted")
        void newAction_passes() {
            // Act and Assert: the action may be stored.
            assertThatCode(() -> dutyActionProposalValidator.ensureActionNotProposedYet(runId, dutyId, false))
                    .doesNotThrowAnyException();
        }

        @Test
        @DisplayName("P5: An action that the duty already has is refused, without details")
        void repeatedAction_isRefused() {
            // Act and Assert: the action conflicts with the one that is there, and the answer echoes nothing.
            assertThatThrownBy(() -> dutyActionProposalValidator.ensureActionNotProposedYet(runId, dutyId, true))
                    .isInstanceOfSatisfying(ConflictException.class, (ConflictException refusal) -> {
                        assertThat(refusal.getErrorCode()).isEqualTo("KAY_DTY_017");
                        assertThat(refusal.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
                        assertThat(refusal.getErrorValues()).isNull();
                    });
        }
    }

    // A campaign pause with these values, and with a good reason and expectation.
    private static DutyActionProposalInternal aProposalWithValues(Map<String, String> values) {
        return new DutyActionProposalInternal(DutyActionKind.ADS_CAMPAIGN_PAUSE.name(), values,
                DutyActionProposalFixture.REASON, DutyActionProposalFixture.EXPECTATION);
    }

    // A campaign pause with this reason and expectation, and with good values.
    private static DutyActionProposalInternal aProposalWithTexts(String reason, String expectation) {
        return new DutyActionProposalInternal(DutyActionKind.ADS_CAMPAIGN_PAUSE.name(),
                DutyActionProposalFixture.sampleValues(), reason, expectation);
    }

    // As many good values as asked, each with its own name.
    private static Map<String, String> someValues(int numberOfValues) {
        Map<String, String> values = new LinkedHashMap<>();
        // Add one value at a time, numbered so that no name comes twice.
        for (int number = 1; number <= numberOfValues; number++) {
            values.put("value" + number, "Sample text");
        }
        return values;
    }
}
