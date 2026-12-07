package com.korur.oba.dojo.util.unit;

// 1. Framework-level
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

// 2. Third-party

// 3. Java SDK

// 4. Internal
import com.korur.oba.dojo.util.TextUtil;

class TextUtilUnitTest {

    @Nested
    class Strip {

        @Test
        void paddedText_isStripped() {
            assertEquals("AKS production", TextUtil.strip("  AKS production  "));
        }

        @Test
        void textWithoutPadding_isKept() {
            assertEquals("AKS", TextUtil.strip("AKS"));
        }

        @Test
        void innerSpaces_areKept() {
            assertEquals("Lead  Engineer", TextUtil.strip(" Lead  Engineer "));
        }

        @Test
        void unicodeWhitespace_isStripped() {
            assertEquals("CTO", TextUtil.strip(" CTO "));
        }

        @Test
        void blankText_becomesEmpty() {
            assertEquals("", TextUtil.strip("   "));
        }

        @Test
        void nullText_staysNull() {
            assertNull(TextUtil.strip(null));
        }
    }

    @Nested
    class BlankToNull {

        @Test
        void paddedText_isStripped() {
            assertEquals("Runs Oba", TextUtil.blankToNull("  Runs Oba  "));
        }

        @Test
        void textWithoutPadding_isKept() {
            assertEquals("West Europe", TextUtil.blankToNull("West Europe"));
        }

        @Test
        void blankText_becomesNull() {
            assertNull(TextUtil.blankToNull("   "));
        }

        @Test
        void unicodeWhitespaceOnly_becomesNull() {
            assertNull(TextUtil.blankToNull(" \t"));
        }

        @Test
        void emptyText_becomesNull() {
            assertNull(TextUtil.blankToNull(""));
        }

        @Test
        void nullText_staysNull() {
            assertNull(TextUtil.blankToNull(null));
        }
    }

    @Test
    void constructor_utilityClass_throwsUnsupportedOperation() throws Exception {
        java.lang.reflect.Constructor<TextUtil> constructor = TextUtil.class.getDeclaredConstructor();
        constructor.setAccessible(true);

        java.lang.reflect.InvocationTargetException exception =
                assertThrows(java.lang.reflect.InvocationTargetException.class, constructor::newInstance);
        assertTrue(exception.getCause() instanceof UnsupportedOperationException);
    }
}
