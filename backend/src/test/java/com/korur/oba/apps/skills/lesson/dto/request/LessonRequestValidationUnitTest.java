package com.korur.oba.apps.skills.lesson.dto.request;

// 1. Framework-level
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

// 2. Third-party
import jakarta.validation.Validation;
import jakarta.validation.Validator;

// 3. Java SDK
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;

// 4. Internal
import com.korur.oba.apps.skills.lesson.enums.LessonEvidenceSource;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * The characters a lesson's title and body and an evidence excerpt may hold, which the API answers as
 * 422 GEN_VAL_001. A lesson reaches every member's session as written, so a reviewer must see every
 * character of it: characters that show as nothing or reorder the text in a browser are refused, and
 * markdown's tabs and line breaks still pass.
 */
class LessonRequestValidationUnitTest {

    private static final String HIDDEN_CHARACTERS =
            "com.korur.oba.apps.skills.lesson.dto.request.LessonRequestValidationUnitTest#hiddenCharacters";
    private static final String PLAIN_TITLE = "Run the migration\tbefore the entity change";
    private static final String PLAIN_TEXT = "The context failed schema validation.\n\n- Migrate first.\r\n"
            + "\tThen change the entity: é, 中文 and 😀 are fine,\n"
            + "and so are a skin tone \uD83D\uDC4D\uD83C\uDFFD, a combining accent e\u0301 and Hangul \uD55C\uAE00.";
    private static final String REMOTE = "git@github.com:korurlabs/oba.git";
    private static final String URL = "https://github.com/korurlabs/oba/pull/42";

    private final Validator validator = Validation.buildDefaultValidatorFactory().getValidator();

    private Set<String> invalidFields(Object request) {
        return validator.validate(request).stream()
                .map(violation -> violation.getPropertyPath().toString())
                .collect(Collectors.toSet());
    }

    /** One hidden character of each kind, inside otherwise plain text. */
    static Stream<Arguments> hiddenCharacters() {
        return Stream.of(
                Arguments.of("bidi override U+202E", "Approve ‮sterces tnirp"),
                Arguments.of("tag character U+E0041", "Approve it" + new String(Character.toChars(0xE0041))),
                Arguments.of("zero-width space U+200B", "Approve​it"),
                Arguments.of("escape U+001B", "Approve \u001B[2Jit"),
                Arguments.of("grapheme joiner U+034F", "Approve" + Character.toString(0x34F) + "it"),
                Arguments.of("line separator U+2028", "Approve" + Character.toString(0x2028) + "it"),
                Arguments.of("blank Braille cell U+2800", "Approve" + Character.toString(0x2800) + "it"),
                Arguments.of("Hangul filler U+3164", "Approve" + Character.toString(0x3164) + "it"),
                Arguments.of("variation selector U+FE0F", "Approve" + Character.toString(0xFE0F) + "it"),
                Arguments.of("Khitan filler U+16FE4", "Approve" + Character.toString(0x16FE4) + "it"),
                Arguments.of("null notehead U+1D159", "Approve" + Character.toString(0x1D159) + "it"),
                Arguments.of("private use character U+E000", "Approve" + Character.toString(0xE000) + "it"),
                Arguments.of("second variation selector U+E0100", "Approve" + Character.toString(0xE0100) + "it"),
                Arguments.of("unpaired surrogate U+D800", "Approve" + Character.toString(0xD800) + "it"));
    }

    @Nested
    class UserChain {

        @Test
        void plainTextWithLineBreaksAndTabs_isValid() {
            assertEquals(Set.of(), invalidFields(new LessonRequest(PLAIN_TITLE, PLAIN_TEXT, null)));
        }

        @ParameterizedTest(name = "{0}")
        @MethodSource(HIDDEN_CHARACTERS)
        void hiddenCharacterInTitle_isInvalid(String name, String text) {
            assertEquals(Set.of("title"), invalidFields(new LessonRequest(text, PLAIN_TEXT, null)));
        }

        @ParameterizedTest(name = "{0}")
        @MethodSource(HIDDEN_CHARACTERS)
        void hiddenCharacterInBody_isInvalid(String name, String text) {
            assertEquals(Set.of("body"), invalidFields(new LessonRequest(PLAIN_TITLE, text, null)));
        }
    }

    @Nested
    class MachineChain {

        private LessonDeliveryRequest lesson(String title, String body, String excerpt) {
            return new LessonDeliveryRequest(REMOTE, title, body, false, null, LessonEvidenceSource.PR_REVIEW, URL,
                    excerpt);
        }

        @Test
        void plainTextWithLineBreaksAndTabs_isValid() {
            assertEquals(Set.of(), invalidFields(lesson(PLAIN_TITLE, PLAIN_TEXT, PLAIN_TEXT)));
        }

        @ParameterizedTest(name = "{0}")
        @MethodSource(HIDDEN_CHARACTERS)
        void hiddenCharacterInTitle_isInvalid(String name, String text) {
            assertEquals(Set.of("title"), invalidFields(lesson(text, PLAIN_TEXT, PLAIN_TEXT)));
        }

        @ParameterizedTest(name = "{0}")
        @MethodSource(HIDDEN_CHARACTERS)
        void hiddenCharacterInBody_isInvalid(String name, String text) {
            assertEquals(Set.of("body"), invalidFields(lesson(PLAIN_TITLE, text, PLAIN_TEXT)));
        }

        @ParameterizedTest(name = "{0}")
        @MethodSource(HIDDEN_CHARACTERS)
        void hiddenCharacterInExcerpt_isInvalid(String name, String text) {
            assertEquals(Set.of("excerpt"), invalidFields(lesson(PLAIN_TITLE, PLAIN_TEXT, text)));
        }
    }

    @Nested
    class Recurrence {

        @Test
        void plainTextWithLineBreaksAndTabs_isValid() {
            assertEquals(Set.of(),
                    invalidFields(new LessonEvidenceRequest(LessonEvidenceSource.CI_FAILURE, URL, PLAIN_TEXT, null)));
        }

        @ParameterizedTest(name = "{0}")
        @MethodSource(HIDDEN_CHARACTERS)
        void hiddenCharacterInExcerpt_isInvalid(String name, String text) {
            assertEquals(Set.of("excerpt"),
                    invalidFields(new LessonEvidenceRequest(LessonEvidenceSource.CI_FAILURE, URL, text, null)));
        }
    }
}
