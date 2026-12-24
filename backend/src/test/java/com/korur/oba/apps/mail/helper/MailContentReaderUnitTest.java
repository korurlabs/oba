package com.korur.oba.apps.mail.helper;

// 1. Framework-level
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

// 3. Java SDK
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

// 4. Internal
import com.korur.oba.apps.mail.constant.MailboxConstant;
import com.korur.oba.apps.mail.dto.internal.MailContent;
import com.korur.oba.connect.stalwart.dto.StalwartEmail;
import com.korur.oba.connect.stalwart.dto.StalwartEmailPart;
import com.korur.oba.connect.stalwart.dto.StalwartEmailText;

import static org.assertj.core.api.Assertions.assertThat;

@DisplayName("Reading what a mail says")
class MailContentReaderUnitTest {

    private static final StalwartEmailPart PLAIN = new StalwartEmailPart("1", "b1", 10, null, "text/plain");
    private static final StalwartEmailPart HTML = new StalwartEmailPart("2", "b2", 10, null, "TEXT/HTML");

    private final MailContentReader reader = new MailContentReader(new MailHtmlFilter());

    private StalwartEmail mail(List<StalwartEmailPart> textBody, List<StalwartEmailPart> htmlBody, String plain,
                               String html, boolean isTruncated) {
        Map<String, StalwartEmailText> values = new HashMap<>();
        values.put("1", new StalwartEmailText(plain, isTruncated));
        values.put("2", new StalwartEmailText(html, false));
        return new StalwartEmail("m1", null, null, null, null, null, null, null, null, null, null, textBody,
                htmlBody, null, values, null, null);
    }

    @Nested
    @DisplayName("Reading it")
    class Read {

        @Test
        @DisplayName("A mail with both kinds shows its own text and its filtered HTML")
        void bothKinds_readsEach() {
            // Arrange: a text, and an HTML with a script.
            StalwartEmail email = mail(List.of(PLAIN), List.of(HTML), "Hello\n\nBye",
                    "<p>Hello</p><script>steal()</script>", false);

            // Act: read it.
            MailContent content = reader.read(email, false);

            // Assert: both, without the script.
            assertThat(content).isEqualTo(new MailContent("Hello\n\nBye", "<p>Hello</p>\n", false, false));
        }

        @Test
        @DisplayName("A mail of HTML only gets its text from the HTML, without scripts and styles")
        void htmlOnly_readsItsText() {
            // Arrange: the server names the HTML as the text too, as JMAP does.
            StalwartEmail email = mail(List.of(HTML), List.of(HTML), "", "<style>p{color:red}</style><p>Hello</p>"
                    + "<table><tr><td> </td></tr><tr><td> </td></tr></table><p>Bye<br>Selin</p><script>x()</script>",
                    false);

            // Act and Assert: the words only, with one empty line at most between two of them.
            assertThat(reader.read(email, false).text()).isEqualTo("Hello\n\nBye\nSelin");
        }

        @Test
        @DisplayName("A mail of text only has no HTML")
        void textOnly_hasNoHtml() {
            // Arrange: JMAP names the plain part as the HTML body too.
            StalwartEmail email = mail(List.of(PLAIN), List.of(PLAIN), "Hello <b>", "", false);

            // Act and Assert: the text stays as it is and is not taken for HTML.
            assertThat(reader.read(email, false)).isEqualTo(new MailContent("Hello <b>", null, false, false));
        }

        @Test
        @DisplayName("A text the server cut says so")
        void truncatedText_isCut() {
            // Arrange: the server stopped at the size asked for.
            StalwartEmail email = mail(List.of(PLAIN), List.of(), "Hello", "", true);

            // Act and Assert: the reader is told.
            assertThat(reader.read(email, false).isCut()).isTrue();
        }

        @Test
        @DisplayName("A mail of many large parts is not read beyond the limit")
        void manyLargeParts_stopsAtTheLimit() {
            // Arrange: twenty times the same part of half the limit.
            String half = "a".repeat(MailboxConstant.TEXT_MAX_BYTES / 2);
            List<StalwartEmailPart> parts = Collections.nCopies(20, PLAIN);
            StalwartEmail email = mail(parts, List.of(), half, "", false);

            // Act: read it.
            MailContent content = reader.read(email, false);

            // Assert: it stops, and says so.
            assertThat(content.text().length()).isLessThan(2 * MailboxConstant.TEXT_MAX_BYTES);
            assertThat(content.isCut()).isTrue();
        }
    }
}
