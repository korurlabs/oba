package com.korur.oba.apps.mail.util;

// 1. Framework-level
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

// 2. Third-party
import org.jsoup.nodes.Attribute;

import static org.assertj.core.api.Assertions.assertThat;

@DisplayName("What a tag of a mail may carry")
class MailHtmlAttributeUtilUnitTest {

    @Nested
    @DisplayName("Whether an attribute is allowed")
    class IsAllowed {

        @ParameterizedTest(name = "{0} {1}={2}: {3}")
        @CsvSource({
                "b, title, x, true",
                "b, onclick, x, false",
                "b, href, https://ok.test, false",
                "b, src, 'data:image/png;base64,x', false",
                "img, src, 'data:image/png;base64,x', true",
                "img, src, http://t.test/a.png, false",
                "img, href, https://ok.test, false",
                "img, srcset, 'data:image/png;base64,x', false",
                "a, href, https://ok.test, true",
                "a, href, MAILTO:x@ok.test, true",
                "a, href, javascript:x, false",
                "a, href, //ok.test, false",
                "a, src, https://ok.test, false",
                "a, target, _blank, true",
                "a, target, _self, false"})
        @DisplayName("Only a link leads somewhere, only a picture loads something, and nothing runs")
        void attribute_isChecked(String tag, String name, String value, boolean isAllowed) {
            // Act and Assert: for a reader who wants pictures from other servers.
            assertThat(MailHtmlAttributeUtil.isAllowed(tag, new Attribute(name, value), true)).isEqualTo(isAllowed);
        }
    }

    @Nested
    @DisplayName("Whether a picture is shown")
    class IsShownImage {

        @ParameterizedTest(name = "{0}, wanted={1}: {2}")
        @CsvSource({
                "'data:image/png;base64,x', false, true",
                "'data:image/jpeg;base64,x', false, true",
                "'data:image/gif;base64,x', false, true",
                "' DATA:image/PNG;base64,x', false, true",
                "'data:image/svg+xml,x', true, false",
                "https://t.test/a.png, true, true",
                "https://t.test/a.png, false, false",
                "http://t.test/a.png, true, false"})
        @DisplayName("One that came with the mail always, one on another server only when it is wanted")
        void picture_isChecked(String address, boolean isWanted, boolean isShown) {
            // Act and Assert: a drawing can hold a script, and without encryption everybody on the way sees it.
            assertThat(MailHtmlAttributeUtil.isShownImage(address, isWanted)).isEqualTo(isShown);
        }
    }
}
