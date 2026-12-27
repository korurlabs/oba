package com.korur.oba.apps.otak.fact.dto.request;

// 1. Framework-level

// 2. Third-party
import static org.assertj.core.api.Assertions.assertThat;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

// 3. Java SDK
import java.time.LocalDate;
import java.util.UUID;

// 4. Internal
import static com.korur.oba.apps.otak.support.RequestValidationSupport.violations;
import static com.korur.oba.apps.otak.support.RequestValidationSupport.with;
import com.korur.oba.apps.otak.fact.constant.FactConstant;
import com.korur.oba.apps.otak.fact.enums.FactVisibility;

/**
 * Purpose:
 * Tests which bodies of a fact proposal are accepted, and which rule refuses the others.
 *
 * Bigger picture:
 * A person approves exactly what was sent, so a missing, malformed or hidden value has to stop here.
 *
 * @docType STANDARD
 * @author oba-agent-1
 * @since 2026-12-27
 * @updated 2026-12-27
 */
@DisplayName("Checking the body of a fact proposal")
class FactCreateRequestUnitTest {

    // A valid request in which one field has the given value.
    private static FactCreateRequest aRequestWith(String field, Object value) {
        FactCreateRequest validRequest = new FactCreateRequest("SAMPLE-KEY-1", "Sample text", "Sample source",
                LocalDate.of(2027, 12, 31), FactVisibility.INTERNAL, UUID.randomUUID());
        return with(validRequest, field, value);
    }

    @Test
    @DisplayName("A body with every field filled in correctly is accepted")
    void validBody_isAccepted() {
        // Arrange: every field holds a valid value.
        FactCreateRequest request = aRequestWith("key", "SAMPLE-KEY-1");
        // Act and assert: nothing is refused.
        assertThat(violations(request)).isEmpty();
    }

    // An empty column is a missing value; a quoted one is sent as written. A blank key also breaks the form of a key.
    @ParameterizedTest(name = "{0} = {1}")
    @CsvSource({"key, , " + FactConstant.KEY_REQUIRED_MESSAGE,
            "key, '', " + FactConstant.KEY_REQUIRED_MESSAGE + "; key: " + FactConstant.KEY_PATTERN_MESSAGE,
            "key, ' ', " + FactConstant.KEY_REQUIRED_MESSAGE + "; key: " + FactConstant.KEY_PATTERN_MESSAGE,
            "endDate, , " + FactConstant.END_DATE_REQUIRED_MESSAGE,
            "visibility, , " + FactConstant.VISIBILITY_REQUIRED_MESSAGE,
            "ownerUserId, , " + FactConstant.OWNER_REQUIRED_MESSAGE,
            "text, , " + FactConstant.TEXT_REQUIRED_MESSAGE, "text, '', " + FactConstant.TEXT_REQUIRED_MESSAGE,
            "text, ' ', " + FactConstant.TEXT_REQUIRED_MESSAGE, "source, , " + FactConstant.SOURCE_REQUIRED_MESSAGE,
            "source, '', " + FactConstant.SOURCE_REQUIRED_MESSAGE,
            "source, ' ', " + FactConstant.SOURCE_REQUIRED_MESSAGE})
    @DisplayName("Every field is required, and a blank key, text or source counts as missing")
    void missingOrBlankField_isRefused(String field, String missingOrBlank, String messages) {
        // Arrange: only this field is missing or blank.
        FactCreateRequest request = aRequestWith(field, missingOrBlank);
        // Act and assert: that field alone is refused, for exactly these reasons.
        assertThat(violations(request)).containsExactlyInAnyOrder((field + ": " + messages).split("; "));
    }

    @ParameterizedTest(name = "{0} of {1}")
    @CsvSource({"key, 100, " + FactConstant.KEY_SIZE_MESSAGE, "text, 4000, " + FactConstant.TEXT_SIZE_MESSAGE,
            "source, 500, " + FactConstant.SOURCE_SIZE_MESSAGE})
    @DisplayName("A value may be as long as its limit and not one character longer")
    void valueAroundItsLimit_isRefusedOnlyAboveIt(String field, int limit, String message) {
        // Arrange: one value at the limit, and one a character longer.
        FactCreateRequest atLimit = aRequestWith(field, "A".repeat(limit));
        FactCreateRequest aboveLimit = aRequestWith(field, "A".repeat(limit + 1));
        // Act and assert: only the longer one is refused, for its length.
        assertThat(violations(atLimit)).isEmpty();
        assertThat(violations(aboveLimit)).containsExactly(field + ": " + message);
    }

    @ParameterizedTest
    @ValueSource(strings = {"sample-key", "SAMPLE-", "SAMPLE KEY", "SAMPLE\nKEY", "SAMPLE\n"})
    @DisplayName("A key is upper-case letters and digits in groups joined by single hyphens")
    void malformedKey_isRefused(String key) {
        // Arrange: the key breaks the form in one way.
        FactCreateRequest request = aRequestWith("key", key);
        // Act and assert: it is refused for its form.
        assertThat(violations(request)).containsExactly("key: " + FactConstant.KEY_PATTERN_MESSAGE);
    }

    @Test
    @DisplayName("A key of 100,000 groups is refused for its length and does not overflow the stack")
    void keyOfVeryManyGroups_isRefusedWithoutAnError() {
        // Arrange: the form is right, so the pattern has to read the whole key.
        FactCreateRequest request = aRequestWith("key", "A-".repeat(99_999) + "A");
        // Act and assert: the answer is an ordinary refusal.
        assertThat(violations(request)).containsExactly("key: " + FactConstant.KEY_SIZE_MESSAGE);
    }

    // NUL, a zero-width space, a right-to-left override and a Unicode tag character; then the grapheme joiner, the line
    // separator, the blank Braille cell, the Hangul and Khitan fillers, the null notehead, two variation selectors, a
    // private use character and an unpaired surrogate.
    @ParameterizedTest(name = "{0} with {1}")
    @CsvSource({"text, 0x0", "text, 0x200B", "text, 0x202E", "text, 0xE0041",
            "source, 0x0", "source, 0x200B", "source, 0x202E", "source, 0xE0041",
            "text, 0x34F", "text, 0x2028", "text, 0x2800", "text, 0x3164", "text, 0xFE0F",
            "text, 0x16FE4", "text, 0x1D159", "text, 0xE000", "text, 0xE0100", "text, 0xD800",
            "source, 0x34F", "source, 0x2028", "source, 0x2800", "source, 0x3164", "source, 0xFE0F",
            "source, 0x16FE4", "source, 0x1D159", "source, 0xE000", "source, 0xE0100", "source, 0xD800"})
    @DisplayName("A character a person cannot see is refused in text and in source")
    void invisibleCharacter_isRefused(String field, int codePoint) {
        // Arrange: the character hides between visible ones.
        FactCreateRequest request = aRequestWith(field, "Sample" + Character.toString(codePoint) + "value");
        // Act and assert: it is refused as invisible.
        assertThat(violations(request)).containsExactly(field + ": " + FactConstant.VISIBLE_TEXT_MESSAGE);
    }

    // The paragraph separator, then the remaining Hangul, Khmer and Mongolian code points and both ends of the ranges.
    @ParameterizedTest
    @ValueSource(ints = {0x2029, 0x115F, 0x1160, 0x17B4, 0x17B5, 0x180B, 0x180F, 0x2065, 0xFE00, 0xFFA0, 0xFFF0, 0xFFF8,
            0xE0000, 0xE0FFF})
    @DisplayName("Blank letters, selectors and unassigned ignorable code points are refused too")
    void blankOrIgnorableCodePoint_isRefused(int codePoint) {
        // Arrange: the code point hides between visible characters.
        FactCreateRequest request = aRequestWith("text", "Sample" + Character.toString(codePoint) + "text");
        // Act and assert: the text is refused.
        assertThat(violations(request)).containsExactly("text: " + FactConstant.VISIBLE_TEXT_MESSAGE);
    }

    // A plain emoji, one with a skin tone, an e with a combining accent, and Hangul as syllables and as single letters.
    @ParameterizedTest
    @ValueSource(strings = {"\uD83D\uDE00", "\uD83D\uDC4D\uD83C\uDFFD", "e\u0301", "\uD55C\uAE00",
            "\u1112\u1161\u11AB"})
    @DisplayName("Emoji, accents and Hangul are visible text and are accepted in text and in source")
    void visibleCharacter_isAccepted(String visible) {
        // Arrange: the same visible characters stand in the text of one request and the source of another.
        FactCreateRequest requestWithText = aRequestWith("text", "Sample " + visible);
        FactCreateRequest requestWithSource = aRequestWith("source", "Sample " + visible);
        // Act and assert: nothing is refused.
        assertThat(violations(requestWithText)).isEmpty();
        assertThat(violations(requestWithSource)).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(strings = {"text", "source"})
    @DisplayName("Tabs and line breaks are accepted in text and in source")
    void tabAndLineBreak_areAccepted(String field) {
        // Arrange: the value has a tab and both kinds of line break.
        FactCreateRequest request = aRequestWith(field, "First\tline\nSecond line\r\nThird line");
        // Act and assert: nothing is refused.
        assertThat(violations(request)).isEmpty();
    }
}
