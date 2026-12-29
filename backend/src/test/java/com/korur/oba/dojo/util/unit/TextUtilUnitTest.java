package com.korur.oba.dojo.util.unit;

// 1. Framework-level
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

// 2. Third-party

// 3. Java SDK

// 4. Internal
import com.korur.oba.dojo.util.TextUtil;

/**
 * Purpose:
 * Pins how {@link TextUtil} normalises the free texts a client sends: a required text is stripped, an optional one is
 * stripped and turned into null when blank. Also pins how hidden characters are marked for a reader.
 *
 * Bigger picture:
 * Every write normalises its texts with these two rules before it checks and stores them, so a field has one empty
 * state and a pasted text is stored the same as a typed one.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-07
 * @updated 2026-12-29
 */
@DisplayName("Normalising the free texts a client sends")
class TextUtilUnitTest {

    /**
     * Purpose:
     * Pins how a required text is stripped.
     *
     * Bigger picture:
     * A required text is never blank once validated, so only its surrounding whitespace is removed.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-07
     * @updated 2026-12-07
     */
    @Nested
    @DisplayName("Stripping a required text")
    class Strip {

        /**
         * Purpose:
         * Checks that the spaces around a required text are removed.
         *
         * Bigger picture:
         * A name typed with stray spaces must be stored the same as one typed without them.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-07
         * @updated 2026-12-07
         */
        @Test
        @DisplayName("Spaces around a required text are removed")
        void paddedText_isStripped() {
            // Arrange: a name sent with spaces on both sides.

            // Act: the name is normalised before it is stored.
            String storedName = TextUtil.strip("  AKS production  ");

            // Assert: only the name itself is stored.
            assertEquals("AKS production", storedName);
        }

        /**
         * Purpose:
         * Checks that a required text without surrounding spaces is not changed.
         *
         * Bigger picture:
         * Normalising must never alter a text that is already clean.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-07
         * @updated 2026-12-07
         */
        @Test
        @DisplayName("A required text without surrounding spaces is stored as sent")
        void textWithoutPadding_isKept() {
            // Arrange: a name sent without spaces around it.

            // Act: the name is normalised before it is stored.
            String storedName = TextUtil.strip("AKS");

            // Assert: the name is stored as sent.
            assertEquals("AKS", storedName);
        }

        /**
         * Purpose:
         * Checks that only the outer spaces of a required text are removed.
         *
         * Bigger picture:
         * The spaces inside a text are part of what the user wrote, so they stay.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-07
         * @updated 2026-12-07
         */
        @Test
        @DisplayName("Spaces inside a required text are kept")
        void innerSpaces_areKept() {
            // Arrange: a title with a double space inside and spaces around it.

            // Act: the title is normalised before it is stored.
            String storedTitle = TextUtil.strip(" Lead  Engineer ");

            // Assert: the inner double space is kept.
            assertEquals("Lead  Engineer", storedTitle);
        }

        /**
         * Purpose:
         * Checks that Unicode whitespace around a required text is removed.
         *
         * Bigger picture:
         * A text pasted with an em space at its ends must be stored the same as a typed one.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-07
         * @updated 2026-12-07
         */
        @Test
        @DisplayName("An em space around a required text is removed like a plain space")
        void unicodeWhitespace_isStripped() {
            // Arrange: a title pasted with an em space on both sides.

            // Act: the title is normalised before it is stored.
            String storedTitle = TextUtil.strip("\u2003CTO\u2003");

            // Assert: only the title itself is stored.
            assertEquals("CTO", storedTitle);
        }

        /**
         * Purpose:
         * Checks that a required text of only spaces becomes empty.
         *
         * Bigger picture:
         * Bean validation refuses a blank required text first, so strip only has to remove the whitespace.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-07
         * @updated 2026-12-07
         */
        @Test
        @DisplayName("A blank required text becomes empty")
        void blankText_becomesEmpty() {
            // Arrange: a text of only spaces.

            // Act: the text is normalised.
            String storedText = TextUtil.strip("   ");

            // Assert: nothing is left of it.
            assertEquals("", storedText);
        }

        /**
         * Purpose:
         * Checks that a null text stays null.
         *
         * Bigger picture:
         * A missing value must stay missing, so validation can report it.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-07
         * @updated 2026-12-07
         */
        @Test
        @DisplayName("A missing required text stays missing")
        void nullText_staysNull() {
            // Arrange: no text is sent.

            // Act: the missing text is normalised.
            String storedText = TextUtil.strip(null);

            // Assert: it is still missing.
            assertNull(storedText);
        }
    }

    /**
     * Purpose:
     * Pins how an optional text is stripped and a blank one turned into null.
     *
     * Bigger picture:
     * An optional field has one empty state, null, whatever the client sent to clear it.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-07
     * @updated 2026-12-07
     */
    @Nested
    @DisplayName("Normalising an optional text")
    class BlankToNull {

        /**
         * Purpose:
         * Checks that the spaces around an optional text are removed.
         *
         * Bigger picture:
         * An optional text typed with stray spaces must be stored the same as one typed without them.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-07
         * @updated 2026-12-07
         */
        @Test
        @DisplayName("Spaces around an optional text are removed")
        void paddedText_isStripped() {
            // Arrange: a description sent with spaces on both sides.

            // Act: the description is normalised before it is stored.
            String storedDescription = TextUtil.blankToNull("  Runs Oba  ");

            // Assert: only the description itself is stored.
            assertEquals("Runs Oba", storedDescription);
        }

        /**
         * Purpose:
         * Checks that an optional text without surrounding spaces is not changed.
         *
         * Bigger picture:
         * Normalising must never alter a text that is already clean.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-07
         * @updated 2026-12-07
         */
        @Test
        @DisplayName("An optional text without surrounding spaces is stored as sent")
        void textWithoutPadding_isKept() {
            // Arrange: a location sent without spaces around it.

            // Act: the location is normalised before it is stored.
            String storedLocation = TextUtil.blankToNull("West Europe");

            // Assert: the location is stored as sent.
            assertEquals("West Europe", storedLocation);
        }

        /**
         * Purpose:
         * Checks that an optional text of only spaces becomes null.
         *
         * Bigger picture:
         * A client clearing a field with spaces must store the same empty state as a client leaving it out.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-07
         * @updated 2026-12-07
         */
        @Test
        @DisplayName("A blank optional text is stored as no value")
        void blankText_becomesNull() {
            // Arrange: an optional text of only spaces.

            // Act: the text is normalised before it is stored.
            String storedText = TextUtil.blankToNull("   ");

            // Assert: no value is stored.
            assertNull(storedText);
        }

        /**
         * Purpose:
         * Checks that an optional text of only Unicode whitespace becomes null.
         *
         * Bigger picture:
         * A pasted em space must not count as content.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-07
         * @updated 2026-12-07
         */
        @Test
        @DisplayName("An optional text of only an em space and a tab is stored as no value")
        void unicodeWhitespaceOnly_becomesNull() {
            // Arrange: an optional text of an em space and a tab.

            // Act: the text is normalised before it is stored.
            String storedText = TextUtil.blankToNull("\u2003\t");

            // Assert: no value is stored.
            assertNull(storedText);
        }

        /**
         * Purpose:
         * Checks that an empty optional text becomes null.
         *
         * Bigger picture:
         * An optional field has one empty state, so an empty text and a missing one are stored the same.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-07
         * @updated 2026-12-07
         */
        @Test
        @DisplayName("An empty optional text is stored as no value")
        void emptyText_becomesNull() {
            // Arrange: an empty optional text.

            // Act: the text is normalised before it is stored.
            String storedText = TextUtil.blankToNull("");

            // Assert: no value is stored.
            assertNull(storedText);
        }

        /**
         * Purpose:
         * Checks that a null optional text stays null.
         *
         * Bigger picture:
         * A field the client left out must stay empty.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-07
         * @updated 2026-12-07
         */
        @Test
        @DisplayName("A missing optional text stays missing")
        void nullText_staysNull() {
            // Arrange: no text is sent.

            // Act: the missing text is normalised.
            String storedText = TextUtil.blankToNull(null);

            // Assert: it is still missing.
            assertNull(storedText);
        }
    }

    /**
     * Purpose:
     * Pins which characters become a visible marker and which stay.
     *
     * Bigger picture:
     * A reader must see that a text holds a hidden character, without losing any visible one.
     *
     * @docType STANDARD
     * @author oba-agent-1
     * @since 2026-12-29
     * @updated 2026-12-29
     */
    @Nested
    @DisplayName("Showing the hidden characters of a text")
    class ShowHiddenCharacters {

        /**
         * Purpose:
         * Checks that each kind of hidden character becomes the marker of its code point.
         *
         * Bigger picture:
         * Bidi, zero-width, blank, tag, private use and control characters can all hide or reorder words.
         *
         * @docType STANDARD
         * @author oba-agent-1
         * @since 2026-12-29
         * @updated 2026-12-29
         */
        @ParameterizedTest(name = "{1}")
        @CsvSource({
                "0x202E, U+202E", "0x2066, U+2066", "0x200B, U+200B", "0x200D, U+200D", "0xFEFF, U+FEFF",
                "0x00AD, U+00AD", "0x034F, U+034F", "0x3164, U+3164", "0x2800, U+2800", "0xE0041, U+E0041",
                "0xE0FFF, U+E0FFF", "0xE000, U+E000", "0x001B, U+001B", "0x0085, U+0085", "0x2028, U+2028"
        })
        @DisplayName("A hidden character is shown as its code point, in its own place")
        void hiddenCharacter_becomesItsMarker(int hiddenCharacter, String codePointName) {
            // Arrange: a hidden character between two visible letters.

            // Act: the text is prepared for its reader.
            String shownText = TextUtil.showHiddenCharacters("a" + Character.toString(hiddenCharacter) + "b");

            // Assert: the marker stands where the character was.
            assertEquals("a\u27E8" + codePointName + "\u27E9b", shownText);
        }

        /**
         * Purpose:
         * Checks that the variation selector of an emoji is marked and the emoji itself stays.
         *
         * Bigger picture:
         * A run of selectors can carry a hidden message, so even the usual one after a heart is shown.
         *
         * @docType STANDARD
         * @author oba-agent-1
         * @since 2026-12-29
         * @updated 2026-12-29
         */
        @Test
        @DisplayName("The variation selector after a heart is shown, and the heart stays")
        void variationSelectorAfterHeart_becomesItsMarker() {
            // Arrange: a heart followed by a variation selector.

            // Act: the text is prepared for its reader.
            String shownText = TextUtil.showHiddenCharacters("\u2764\uFE0F");

            // Assert: the heart is kept and the selector is named.
            assertEquals("\u2764\u27E8U+FE0F\u27E9", shownText);
        }

        /**
         * Purpose:
         * Checks that half of a surrogate pair is marked.
         *
         * Bigger picture:
         * Such a half is no character, and an encoder would turn it into a question mark without notice.
         *
         * @docType STANDARD
         * @author oba-agent-1
         * @since 2026-12-29
         * @updated 2026-12-29
         */
        @Test
        @DisplayName("An unpaired surrogate is shown as its code point")
        void unpairedSurrogate_becomesItsMarker() {
            // Arrange: a text with the first half of a pair only.

            // Act: the text is prepared for its reader.
            String shownText = TextUtil.showHiddenCharacters("a\uD83Db");

            // Assert: the half is named.
            assertEquals("a\u27E8U+D83D\u27E9b", shownText);
        }

        /**
         * Purpose:
         * Checks that a text without hidden characters is not changed.
         *
         * Bigger picture:
         * Layout, accents, plain emoji and markers are visible, so a second pass changes nothing either.
         *
         * @docType STANDARD
         * @author oba-agent-1
         * @since 2026-12-29
         * @updated 2026-12-29
         */
        @ParameterizedTest
        @ValueSource(strings = {"one\ttwo", "one\ntwo", "one\rtwo", "caf\u00E9 na\u00EFve", "done \uD83D\uDE00", "", "a\u27E8U+202E\u27E9b"})
        @DisplayName("Tabs, line breaks, accents, a plain emoji, an empty text and a marked text stay as they are")
        void visibleText_isKept(String visibleText) {
            // Arrange: a text that holds only what a reader can see.

            // Act: the text is prepared for its reader.
            String shownText = TextUtil.showHiddenCharacters(visibleText);

            // Assert: the text is unchanged.
            assertEquals(visibleText, shownText);
        }

        /**
         * Purpose:
         * Checks that a null text stays null.
         *
         * Bigger picture:
         * A missing text must not turn into an empty one or fail the read.
         *
         * @docType STANDARD
         * @author oba-agent-1
         * @since 2026-12-29
         * @updated 2026-12-29
         */
        @Test
        @DisplayName("A missing text stays missing")
        void nullText_staysNull() {
            // Arrange: there is no text.

            // Act: the text is prepared for its reader.
            String shownText = TextUtil.showHiddenCharacters(null);

            // Assert: it is still missing.
            assertNull(shownText);
        }
    }
}
