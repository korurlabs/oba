package com.korur.oba.apps.mail.helper;

// 1. Framework-level
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

// 3. Java SDK
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

// 4. Internal
import com.korur.oba.apps.mail.constant.MailHtmlConstant;
import com.korur.oba.apps.mail.constant.MailboxConstant;
import com.korur.oba.apps.mail.dto.internal.FilteredHtml;
import com.korur.oba.apps.mail.dto.internal.MailContent;
import com.korur.oba.connect.stalwart.dto.StalwartEmail;
import com.korur.oba.connect.stalwart.dto.StalwartEmailPart;
import com.korur.oba.connect.stalwart.dto.StalwartEmailText;
import com.korur.oba.dojo.logging.service.LoggingService;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

@DisplayName("Reading what a mail says")
class MailContentReaderUnitTest {

    private static final StalwartEmailPart PLAIN = new StalwartEmailPart("1", "b1", 10, null, "text/plain");
    private static final StalwartEmailPart HTML = new StalwartEmailPart("2", "b2", 10, null, "TEXT/HTML");

    private final MailContentReader reader = new MailContentReader(new MailHtmlFilter(new LoggingService()),
            new LoggingService());

    private StalwartEmail mail(List<StalwartEmailPart> textBody, List<StalwartEmailPart> htmlBody) {
        return new StalwartEmail("m1", null, null, null, null, null, null, null, null, "The beginning", null, null, textBody,
                htmlBody, null, null, null);
    }

    private Map<String, StalwartEmailText> texts(String plain, String html, boolean isTruncated) {
        return Map.of("1", new StalwartEmailText(plain, isTruncated), "2", new StalwartEmailText(html, false));
    }

    @Nested
    @DisplayName("Reading it")
    class Read {

        @Test
        @DisplayName("A mail with both kinds shows its own text and its filtered HTML")
        void bothKinds_readsEach() {
            // Arrange: a text, and an HTML with a script.
            StalwartEmail email = mail(List.of(PLAIN), List.of(HTML));

            // Act: read it.
            MailContent content = reader.read(email, texts("Hello\n\nBye", "<p>Hello</p><script>steal()</script>",
                    false), false);

            // Assert: both, without the script.
            assertThat(content).isEqualTo(new MailContent("Hello\n\nBye", "<p>Hello</p>\n", false, false));
        }

        @Test
        @DisplayName("A mail of HTML only gets its text from the HTML, without scripts and styles")
        void htmlOnly_readsItsText() {
            // Arrange: the server names the HTML as the text too, as JMAP does.
            StalwartEmail email = mail(List.of(HTML), List.of(HTML));
            Map<String, StalwartEmailText> texts = texts("", "<style>p{color:red}</style><p>Hello</p>"
                    + "<table><tr><td> </td></tr><tr><td> </td></tr></table><p>Bye<br>Selin</p><script>x()</script>",
                    false);

            // Act and Assert: the words only, with one empty line at most between two of them.
            assertThat(reader.read(email, texts, false).text()).isEqualTo("Hello\n\nBye\nSelin");
        }

        @Test
        @DisplayName("A plain note above the HTML and a plain footer below it are shown with it, in their order")
        void plainPartsBesideHtml_areShownWithIt() {
            // Arrange: a forwarded offer with a note, and the footer of a mailing list.
            StalwartEmailPart footer = new StalwartEmailPart("3", "b3", 10, null, "text/plain");
            List<StalwartEmailPart> parts = List.of(PLAIN, HTML, footer);
            Map<String, StalwartEmailText> texts = Map.of("1", new StalwartEmailText("Please sign\n<today>", false),
                    "2", new StalwartEmailText("<p>Offer</p>", false), "3", new StalwartEmailText("The list", false));

            // Act: read it.
            MailContent content = reader.read(mail(parts, parts), texts, false);

            // Assert: the sender's words are there, on their own lines and not taken for tags.
            assertThat(content.html()).isEqualTo(
                    "<div>Please sign<br>&lt;today&gt;</div>\n<p>Offer</p>\n<div>The list</div>\n");
            assertThat(content.isCut()).isFalse();
        }

        @Test
        @DisplayName("The page title of the HTML is not taken for words of the mail when a note stands above it")
        void pageTitleBelowNote_isNotShown() {
            // Arrange: a note above a whole page.
            StalwartEmail email = mail(List.of(PLAIN), List.of(PLAIN, HTML));
            String page = "<html><head><title>Offer 12</title></head><body><p>Hello</p></body></html>";

            // Act: read it.
            MailContent content = reader.read(email, texts("Please sign", page, false), false);

            // Assert: the note and the text of the page.
            assertThat(content.html()).contains("Please sign", "<p>Hello</p>").doesNotContain("Offer 12");
        }

        @Test
        @DisplayName("A plain part beside the HTML that the server cut says so")
        void plainPartBesideHtmlIsCut_isCut() {
            // Arrange: the note is longer than what was fetched, and is not part of the text body.
            StalwartEmail email = mail(List.of(), List.of(PLAIN, HTML));

            // Act and Assert: the reader is told.
            assertThat(reader.read(email, texts("Please", "<p>Offer</p>", true), false).isCut()).isTrue();
        }

        @Test
        @DisplayName("A mail too large to read shows its beginning, also with a plain part beside its HTML")
        void unreadableMailWithPlainPart_showsItsBeginning() {
            // Arrange: none of its parts was fetched.
            StalwartEmail email = mail(List.of(PLAIN), List.of(PLAIN, HTML));

            // Act and Assert: no empty box in the place of the first lines.
            assertThat(reader.read(email, Map.of(), false))
                    .isEqualTo(new MailContent("The beginning", null, false, true));
        }

        @Test
        @DisplayName("A mail of text only has no HTML")
        void textOnly_hasNoHtml() {
            // Arrange: JMAP names the plain part as the HTML body too.
            StalwartEmail email = mail(List.of(PLAIN), List.of(PLAIN));

            // Act and Assert: the text stays as it is and is not taken for HTML.
            assertThat(reader.read(email, texts("Hello <b>", "", false), false))
                    .isEqualTo(new MailContent("Hello <b>", null, false, false));
        }

        @Test
        @DisplayName("A text the server cut says so")
        void truncatedText_isCut() {
            // Arrange: the server stopped at the size asked for.
            StalwartEmail email = mail(List.of(PLAIN), List.of());

            // Act and Assert: the reader is told.
            assertThat(reader.read(email, texts("Hello", "", true), false).isCut()).isTrue();
        }

        @Test
        @DisplayName("Large parts are joined up to one limit for all of them")
        void largeParts_stopAtTheLimit() {
            // Arrange: two parts that fit by themselves and not together.
            String large = "a".repeat(MailboxConstant.TEXT_MAX_BYTES - 10);
            StalwartEmail email = mail(List.of(PLAIN, new StalwartEmailPart("2", "b2", 10, null, "text/plain")),
                    List.of());

            // Act: read it.
            MailContent content = reader.read(email, texts(large, large, false), false);

            // Assert: it stops at the limit, and says so.
            assertThat(content.text()).hasSize(MailboxConstant.TEXT_MAX_BYTES);
            assertThat(content.isCut()).isTrue();
        }

        @Test
        @DisplayName("HTML that would grow in memory is not parsed; the text is shown in its place")
        void htmlOfTooManyTags_showsTheText() {
            // Arrange: bold tags that are never closed, which a parser repeats in every paragraph after them.
            StringBuilder html = new StringBuilder();
            for (int number = 0; html.length() < MailboxConstant.TEXT_MAX_BYTES; number++) {
                html.append("<b a").append(number).append("><p>");
            }
            Map<String, StalwartEmailText> texts = texts("Hello", html.toString(), false);

            // Act and Assert: with a text of its own, and with the beginning when there is none.
            assertThat(reader.read(mail(List.of(PLAIN), List.of(HTML)), texts, false))
                    .isEqualTo(new MailContent("Hello", null, false, true));
            assertThat(reader.read(mail(List.of(HTML), List.of(HTML)), texts, false))
                    .isEqualTo(new MailContent("The beginning", null, false, true));
        }

        @Test
        @DisplayName("HTML on which the parser fails does not keep the reader from the text")
        void unreadableHtml_showsTheText() {
            // Arrange: hundreds of open tags inside each other.
            Map<String, StalwartEmailText> texts = texts("Hello", "<div><p><font><b>".repeat(520), false);

            // Act and Assert: with a text of its own, and with the beginning when there is none.
            assertThat(reader.read(mail(List.of(PLAIN), List.of(HTML)), texts, false))
                    .isEqualTo(new MailContent("Hello", null, false, true));
            assertThat(reader.read(mail(List.of(HTML), List.of(HTML)), texts, false))
                    .isEqualTo(new MailContent("The beginning", null, false, true));
        }

        @Test
        @DisplayName("The most tags that are parsed keep the result small")
        void htmlAtTheTagLimit_staysSmall() {
            // Arrange: the same mail, just within the limit.
            StringBuilder html = new StringBuilder();
            for (int number = 0; number < MailHtmlConstant.TAGS_MAX / 2; number++) {
                html.append("<b a").append(number).append("><p>");
            }

            // Act: read it.
            MailContent content = reader.read(mail(List.of(HTML), List.of(HTML)), texts("", html.toString(), false),
                    false);

            // Assert: a few megabytes, not hundreds.
            assertThat(content.isCut()).isFalse();
            assertThat(content.html().length()).isLessThan(8 * 1024 * 1024);
        }

        @Test
        @DisplayName("HTML that the filter does not let out is missing, and the reader is told")
        void refusedHtml_isCut() {
            // Arrange: a filter that found something in its own result that is not allowed.
            MailHtmlFilter refusing = mock(MailHtmlFilter.class);
            when(refusing.toText(anyString())).thenReturn("");
            when(refusing.filter(anyString(), anyBoolean())).thenReturn(new FilteredHtml(null, false));
            StalwartEmail email = mail(List.of(PLAIN), List.of(HTML));

            // Act: read a mail with both kinds.
            MailContent content = new MailContentReader(refusing, new LoggingService())
                    .read(email, texts("Hello", "<p>Hello</p>", false), false);

            // Assert: the text alone, and it says that something is missing.
            assertThat(content).isEqualTo(new MailContent("Hello", null, false, true));
        }
    }

    @Nested
    @DisplayName("Deciding whether to fetch the text")
    class IsReadable {

        @Test
        @DisplayName("A part that is both the text and the HTML counts once, and many parts are added up")
        void sizes_areAddedUp() {
            // Arrange: one part of the whole limit, and five parts of half of it.
            StalwartEmailPart whole = new StalwartEmailPart("1", "b1", MailboxConstant.TEXT_TOTAL_MAX_BYTES, null,
                    "text/plain");
            List<StalwartEmailPart> halves = new ArrayList<>();
            for (int number = 0; number < 5; number++) {
                halves.add(new StalwartEmailPart(String.valueOf(number), "b" + number,
                        MailboxConstant.TEXT_TOTAL_MAX_BYTES / 2, null, "text/plain"));
            }

            // Act and Assert: the first is read, the second shows its beginning.
            assertThat(reader.isReadable(mail(List.of(whole), List.of(whole)))).isTrue();
            assertThat(reader.isReadable(mail(halves, List.of()))).isFalse();
            assertThat(reader.read(mail(halves, List.of()), Map.of(), false))
                    .isEqualTo(new MailContent("The beginning", null, false, true));
        }

        @Test
        @DisplayName("A photo between two paragraphs is no text, however large it is")
        void largePhoto_isNotCounted() {
            // Arrange: a short text and a photo.
            StalwartEmailPart photo = new StalwartEmailPart("3", "b3", Integer.MAX_VALUE, null, "image/jpeg");

            // Act and Assert: the text is read.
            assertThat(reader.isReadable(mail(List.of(PLAIN, photo), List.of()))).isTrue();
        }
    }
}
