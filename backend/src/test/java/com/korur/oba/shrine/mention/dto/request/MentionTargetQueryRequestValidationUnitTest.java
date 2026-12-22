package com.korur.oba.shrine.mention.dto.request;

// 1. Framework-level
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.format.support.DefaultFormattingConversionService;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.web.bind.ServletRequestDataBinder;

import static org.assertj.core.api.Assertions.assertThat;

// 2. Third-party
import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import jakarta.validation.ValidatorFactory;

// 3. Java SDK
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Set;

// 4. Internal
import com.korur.oba.dojo.constant.CommonConstant;
import com.korur.oba.shrine.mention.constant.MentionConstant;
import com.korur.oba.shrine.mention.enums.MentionEntityType;

/**
 * Purpose:
 * Pins what a search for mention targets may ask for: a text of 2 to 100 characters without control characters,
 * 1 to 20 results per type, and no empty type.
 *
 * Bigger picture:
 * The text is untrusted and a text that ends up blank would match everything, so each way of sending one is
 * refused. The types are also bound from query parameters, because only binding shows how empty entries
 * collapse before {@link MentionTargetQueryRequest} is validated.
 *
 * @docType STANDARD
 * @author Kadir Kara
 * @since 2026-12-22
 * @updated 2026-12-22
 */
@DisplayName("Shape of a search for mention targets")
class MentionTargetQueryRequestValidationUnitTest {

    private static final String EMPTY_TYPE_REFUSAL =
            "types[].<iterable element>: " + MentionConstant.TARGETS_TYPE_EMPTY_MESSAGE;

    // Builds the validator once for the class.
    private static ValidatorFactory factory;

    // Checks the request the way a controller's @Valid does.
    private static Validator validator;

    @BeforeAll
    static void startValidator() {
        factory = Validation.buildDefaultValidatorFactory();
        validator = factory.getValidator();
    }

    @AfterAll
    static void stopValidator() {
        factory.close();
    }

    private static MentionTargetQueryRequest aRequestSearching(String search) {
        MentionTargetQueryRequest request = new MentionTargetQueryRequest();
        request.setSearch(search);
        return request;
    }

    // Lists every refusal as "field: message", so a test sees both and any refusal it did not expect.
    private static List<String> findRefusals(MentionTargetQueryRequest request) {
        Set<ConstraintViolation<MentionTargetQueryRequest>> violations = validator.validate(request);
        List<String> refusals = new ArrayList<>();
        for (ConstraintViolation<MentionTargetQueryRequest> violation : violations) {
            refusals.add(violation.getPropertyPath() + ": " + violation.getMessage());
        }
        return refusals;
    }

    private static List<Arguments> acceptedTexts() {
        return List.of(
                Arguments.of("ab", "ab"),
                Arguments.of("a".repeat(100), "a".repeat(100)),
                Arguments.of("  " + "a".repeat(100) + "  ", "a".repeat(100)),
                Arguments.of("\u2003ab\u2003", "ab"));
    }

    private static List<Arguments> refusedTexts() {
        String required = "search: " + MentionConstant.TARGETS_SEARCH_REQUIRED_MESSAGE;
        String size = "search: " + MentionConstant.TARGETS_SEARCH_SIZE_MESSAGE;
        String controlCharacter = "search: " + MentionConstant.TARGETS_SEARCH_CONTROL_CHARACTER_MESSAGE;
        return List.of(
                Arguments.of("a missing text", null, List.of(required)),
                Arguments.of("spaces only", "   ", List.of(required, size)),
                Arguments.of("two em spaces", "\u2003\u2003", List.of(required, size)),
                Arguments.of("one character", "a", List.of(size)),
                Arguments.of("one character after a space", " a", List.of(size)),
                Arguments.of("101 characters", "a".repeat(101), List.of(size)),
                Arguments.of("a NUL inside the text", "on\0boarding", List.of(controlCharacter)),
                Arguments.of("a U+0001 inside the text", "on\1boarding", List.of(controlCharacter)));
    }

    @ParameterizedTest
    @MethodSource("acceptedTexts")
    @DisplayName("A text of 2 to 100 characters is accepted, without the spaces around it")
    void textWithinBounds_isAcceptedWithoutSurroundingSpaces(String sent, String searched) {
        // Arrange: a request with a text of an allowed length.
        MentionTargetQueryRequest request = aRequestSearching(sent);

        // Act: the request is checked.
        List<String> refusals = findRefusals(request);

        // Assert: nothing is refused, and the surrounding spaces are gone.
        assertThat(refusals).isEmpty();
        assertThat(request.getSearch()).isEqualTo(searched);
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("refusedTexts")
    @DisplayName("A missing, too short, too long or unprintable text is refused")
    void textOutsideRules_isRefused(String situation, String sent, List<String> expectedRefusals) {
        // Arrange: a request with the text under test.
        MentionTargetQueryRequest request = aRequestSearching(sent);

        // Act: the request is checked.
        List<String> refusals = findRefusals(request);

        // Assert: only the text is refused, for the expected reasons.
        assertThat(refusals).containsExactlyInAnyOrderElementsOf(expectedRefusals);
    }

    @Test
    @DisplayName("A request with only a text asks for 10 results of every type")
    void onlyText_takesTheDefaults() {
        // Arrange: neither types nor amount are sent.
        MentionTargetQueryRequest request = aRequestSearching("onboarding");

        // Act: the request is checked.
        List<String> refusals = findRefusals(request);

        // Assert: it is accepted, names no type and asks for 10 per type.
        assertThat(refusals).isEmpty();
        assertThat(request.getTypes()).isNull();
        assertThat(request.getAmount()).isEqualTo(10);
    }

    @ParameterizedTest
    @ValueSource(ints = {1, 20})
    @DisplayName("From 1 to 20 results per type may be asked for")
    void amountWithinBounds_isAccepted(int amount) {
        // Arrange: an amount on a bound.
        MentionTargetQueryRequest request = aRequestSearching("onboarding");
        request.setAmount(amount);

        // Act: the request is checked.
        List<String> refusals = findRefusals(request);

        // Assert: nothing is refused.
        assertThat(refusals).isEmpty();
    }

    @Test
    @DisplayName("Asking for no result per type is refused")
    void amountOfZero_isRefused() {
        // Arrange: one below the lowest amount.
        MentionTargetQueryRequest request = aRequestSearching("onboarding");
        request.setAmount(0);

        // Act: the request is checked.
        List<String> refusals = findRefusals(request);

        // Assert: only the amount is refused.
        assertThat(refusals).containsExactly("amount: " + CommonConstant.AMOUNT_MIN_MESSAGE);
    }

    @Test
    @DisplayName("Asking for more than 20 results per type is refused")
    void amountOfTwentyOne_isRefused() {
        // Arrange: one past the highest amount.
        MentionTargetQueryRequest request = aRequestSearching("onboarding");
        request.setAmount(21);

        // Act: the request is checked.
        List<String> refusals = findRefusals(request);

        // Assert: only the amount is refused.
        assertThat(refusals).containsExactly("amount: " + MentionConstant.TARGETS_AMOUNT_MAX_MESSAGE);
    }

    @Test
    @DisplayName("An empty entry in the types is refused")
    void nullType_isRefused() {
        // Arrange: the types hold a null.
        MentionTargetQueryRequest request = aRequestSearching("onboarding");
        request.setTypes(Collections.singleton(null));

        // Act: the request is checked.
        List<String> refusals = findRefusals(request);

        // Assert: only the entry is refused.
        assertThat(refusals).containsExactly(EMPTY_TYPE_REFUSAL);
    }

    @Nested
    @DisplayName("Binding the types from query parameters")
    class BindingTypes {

        // Binds a valid text and the types the way Spring binds the query string of a request.
        private MentionTargetQueryRequest bindTypes(String types) {
            MockHttpServletRequest parameters = new MockHttpServletRequest();
            parameters.setParameter("search", "onboarding");
            parameters.setParameter("types", types);
            MentionTargetQueryRequest request = new MentionTargetQueryRequest();
            ServletRequestDataBinder binder = new ServletRequestDataBinder(request);
            binder.setConversionService(new DefaultFormattingConversionService());
            binder.bind(parameters);
            assertThat(binder.getBindingResult().hasErrors()).isFalse();
            return request;
        }

        @Test
        @DisplayName("Thousands of empty types are refused once, not once each")
        void thousandsOfEmptyTypes_areRefusedOnce() {
            // Arrange: a types value of 5,000 commas.
            MentionTargetQueryRequest request = bindTypes(",".repeat(5_000));

            // Act: the request is checked.
            List<String> refusals = findRefusals(request);

            // Assert: there is exactly one refusal, on the types.
            assertThat(refusals).containsExactly(EMPTY_TYPE_REFUSAL);
        }

        @Test
        @DisplayName("A trailing comma after a type is refused once")
        void trailingComma_isRefusedOnce() {
            // Arrange: one type followed by an empty entry.
            MentionTargetQueryRequest request = bindTypes("TICKET,");

            // Act: the request is checked.
            List<String> refusals = findRefusals(request);

            // Assert: only the empty entry is refused.
            assertThat(refusals).containsExactly(EMPTY_TYPE_REFUSAL);
        }

        @Test
        @DisplayName("An empty types value names no type and is accepted")
        void emptyValue_bindsToNoType() {
            // Arrange: types is sent without a value.
            MentionTargetQueryRequest request = bindTypes("");

            // Act: the request is checked.
            List<String> refusals = findRefusals(request);

            // Assert: the set is empty and nothing is refused.
            assertThat(request.getTypes()).isEmpty();
            assertThat(refusals).isEmpty();
        }

        @Test
        @DisplayName("A repeated type counts once")
        void repeatedType_bindsOnce() {
            // Arrange: TICKET is named twice.
            MentionTargetQueryRequest request = bindTypes("TICKET,USER,TICKET");

            // Act: the request is checked.
            List<String> refusals = findRefusals(request);

            // Assert: two types remain and nothing is refused.
            assertThat(request.getTypes())
                    .containsExactlyInAnyOrder(MentionEntityType.TICKET, MentionEntityType.USER);
            assertThat(refusals).isEmpty();
        }
    }
}
