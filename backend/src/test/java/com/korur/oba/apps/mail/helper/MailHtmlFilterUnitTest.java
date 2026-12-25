package com.korur.oba.apps.mail.helper;

// 1. Framework-level
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

// 2. Third-party
import org.jsoup.Jsoup;

// 3. Java SDK
import java.util.Locale;

// 4. Internal
import com.korur.oba.apps.mail.constant.MailHtmlConstant;
import com.korur.oba.apps.mail.dto.internal.FilteredHtml;
import com.korur.oba.dojo.logging.service.LoggingService;

import static org.assertj.core.api.Assertions.assertThat;

@DisplayName("Making the HTML of a received mail safe")
class MailHtmlFilterUnitTest {

    private final MailHtmlFilter filter = new MailHtmlFilter(new LoggingService());

    @Nested
    @DisplayName("Filtering it")
    class Filter {

        @ParameterizedTest(name = "wanted={0}")
        @CsvSource({"false,true,''", "true,false,https://t.test/a.png"})
        @DisplayName("A picture whose address has no protocol is one on another server too")
        void pictureWithoutProtocol_isRemote(boolean isWanted, boolean hasBlockedImages, String address) {
            // Act: a browser would take the protocol of the page.
            FilteredHtml filtered = filter.filter("<img src=\" //t.test/a.png\">", isWanted);

            // Assert: the reader is told, and gets it when they ask.
            assertThat(filtered.hasBlockedImages()).isEqualTo(hasBlockedImages);
            assertThat(Jsoup.parse(filtered.html()).select("img").attr("src")).isEqualTo(address);
        }

        @ParameterizedTest(name = "{0}")
        @DisplayName("Words that a browser does not show stay unseen, also after other text")
        @ValueSource(strings = {
                "<html><head><title>unseen</title></head><body></body></html>",
                "<template><p>unseen</p></template>",
                "<iframe><p>unseen</p></iframe>",
                "<noframes>unseen</noframes>",
                "<noembed>unseen</noembed>",
                "<xmp>unseen</xmp>",
                "<datalist><option>unseen</option></datalist>",
                "<video>unseen</video>",
                "<svg><title>unseen</title><style>unseen</style></svg>",
                "<p hidden>unseen</p>",
                "<div style=\"color:red; DISPLAY : none\">unseen</div>"})
        void unseenWords_areLeftOut(String html) {
            // Act: filter it below a note, where the head of a page is no head any more.
            String filtered = filter.filter("<div>Note</div>" + html + "<p>Hello</p>", false).html();

            // Assert: only what a browser shows.
            assertThat(filtered).contains("Note", "Hello").doesNotContain("unseen");
        }

        @ParameterizedTest
        @DisplayName("Nothing that runs, loads, asks or covers the page gets through")
        @ValueSource(strings = {
                "<script>evil()</script>",
                "<img src=x onerror=evil()>",
                "<svg onload=evil()><script>evil()</script></svg>",
                "<math><mtext><table><mglyph><style><img src=x onerror=evil()></style></mglyph></table></mtext></math>",
                "<noscript><p title=\"</noscript><img src=x onerror=evil()>\"></noscript>",
                "<a href=\"javascript:evil()\">x</a>",
                "<a href=\" java\nscript:evil()\">x</a>",
                "<a href=\"data:text/html,<script>evil()</script>\">x</a>",
                "<iframe src=\"https://evil.test\"></iframe>",
                "<object data=\"https://evil.test\"></object><embed src=\"https://evil.test\">",
                "<form action=\"https://evil.test\"><input name=password><button>Sign in</button></form>",
                "<meta http-equiv=refresh content=\"0;url=https://evil.test\">",
                "<base href=\"https://evil.test/\"><p>x</p>",
                "<link rel=stylesheet href=\"https://evil.test/a.css\"><style>@import 'https://evil.test'</style>",
                "<div style=\"position:fixed;background:url(https://evil.test/a.png)\">x</div>",
                "<table background=\"https://evil.test/a.png\"><tr><td>x</td></tr></table>",
                "<video poster=\"https://evil.test/a.png\"></video><audio src=\"https://evil.test\"></audio>",
                "<img srcset=\"https://evil.test/a.png 2x\">",
                "<img src=\"data:image/svg+xml;base64,ZXZpbA==\">",
                "<!--[if mso]><img src=\"https://evil.test/a.png\"><![endif]-->"})
        void hostileHtml_isDisarmed(String html) {
            // Act: filter it, even for a reader who wants pictures.
            String filtered = filter.filter(html, true).html().toLowerCase(Locale.ROOT);

            // Assert: no trace of what it tried.
            assertThat(filtered).doesNotContain("evil", "script", "style=", "<form", "<input", "<iframe", "svg", "on");
        }

        @Test
        @DisplayName("A picture on another server is left out and its description stays")
        void remoteImage_isBlocked() {
            // Act: filter a mail with a tracking picture.
            FilteredHtml filtered = filter.filter(
                    "<p>Hi<img src=\"https://t.test/open?id=1\" alt=\"Logo\"></p>", false);

            // Assert: no address left, and the reader is told.
            assertThat(filtered.html()).isEqualTo("<p>Hi<img alt=\"Logo\"></p>");
            assertThat(filtered.hasBlockedImages()).isTrue();
        }

        @Test
        @DisplayName("A reader who asks for pictures gets those over https only")
        void remoteImagesAskedFor_keepsHttpsOnly() {
            // Act: filter one picture of each kind.
            FilteredHtml filtered = filter.filter("<img src=\"https://t.test/a.png\"><img src=\"http://t.test/b.png\">"
                    + "<img src=\"cid:logo\">", true);

            // Assert: the first stays.
            assertThat(filtered.html()).contains("https://t.test/a.png").doesNotContain("b.png", "cid:");
            assertThat(filtered.hasBlockedImages()).isTrue();
        }

        @Test
        @DisplayName("A picture inside the mail itself is shown")
        void embeddedImage_stays() {
            // Act: filter an embedded picture.
            FilteredHtml filtered = filter.filter("<img src=\"data:image/png;base64,iVBORw0KGgo=\">", false);

            // Assert: it is there, and nothing was blocked.
            assertThat(filtered.html()).contains("data:image/png;base64,iVBORw0KGgo=");
            assertThat(filtered.hasBlockedImages()).isFalse();
        }

        @Test
        @DisplayName("A link opens beside Oba and does not tell where it was opened from")
        void link_opensElsewhere() {
            // Act and Assert: whatever the sender wrote, Oba's own attributes win.
            assertThat(filter.filter("<a href=\"https://ok.test\" target=\"_self\" rel=\"opener\">x</a>", false).html())
                    .isEqualTo("<a href=\"https://ok.test\" rel=\"noopener noreferrer nofollow\" "
                            + "target=\"_blank\">x</a>");
        }

        @Test
        // Seconds on a busy machine; work that grows with the square of the tags takes minutes.
        @Timeout(60)
        @DisplayName("A mail made to be slow is filtered in time")
        void deeplyNestedHtml_isFilteredInTime() {
            // Arrange: a hundred thousand open tags, and a long run of spaces.
            String html = "<div>".repeat(100_000) + " ".repeat(400_000) + "x";

            // Act and Assert: both ways of reading it end.
            assertThat(filter.filter(html, false).html()).contains("x");
            assertThat(filter.toText(html)).isEqualTo("x");
        }

        @ParameterizedTest
        @ValueSource(strings = {"section", "article", "header", "footer", "main", "address", "figure", "figcaption",
                "nav", "aside", "details", "summary", "fieldset", "legend", "hgroup", "search"})
        @DisplayName("Blocks that only group words stay, so the words of two do not run together")
        void groupingTags_stay(String tag) {
            // Arrange: two blocks beside each other.
            String html = "<%1$s>Hello</%1$s><%1$s>Bye</%1$s>".formatted(tag);

            // Act and Assert: as the sender wrote it.
            assertThat(filter.filter(html, false).html()).isEqualTo(html);
        }

        @ParameterizedTest
        @ValueSource(strings = {"form", "menu", "dir", "listing", "marquee"})
        @DisplayName("A block that is left out is replaced by a plain one, and loses its attributes")
        void otherBlocks_becomePlainOnes(String tag) {
            // Act and Assert: the words stand apart.
            assertThat(filter.filter("<%1$s action=x>Hello</%1$s><%1$s>Bye</%1$s>".formatted(tag), false).html())
                    .isEqualTo("<div>Hello</div><div>Bye</div>");
        }
    }

    @Nested
    @DisplayName("Counting its tags")
    class IsTooComplex {

        @ParameterizedTest(name = "{0} tags: {1}")
        @CsvSource({"0,false", "20000,false", "20001,true"})
        @DisplayName("HTML with more tags than a person writes is too much")
        void tags_areCounted(int tags, boolean isTooComplex) {
            // Act and Assert: the limit itself still passes.
            assertThat(filter.isTooComplex("<b>".repeat(tags))).isEqualTo(isTooComplex);
        }

        @ParameterizedTest
        @ValueSource(strings = {"<b title=\"%s\">", "<a href=\"https://ok.test/%s\">", "<i style=\"%s\">",
                "<b title=\"%1$s\" lang=\"%1$s\">"})
        @DisplayName("A long attribute that every later paragraph repeats is too much, on whichever tag")
        void longRepeatedAttribute_isTooMuch(String tag) {
            // Arrange: a tag that is never closed, and a thousand paragraphs after it.
            String html = "<p>" + tag.formatted("A".repeat(20_000)) + "<p>x".repeat(1_000);

            // Act and Assert: it would become tens of megabytes.
            assertThat(filter.isTooComplex(html)).isTrue();
        }

        @Test
        @DisplayName("Many short attributes that every later paragraph repeats are too much")
        void manyRepeatedAttributes_areTooMuch() {
            // Arrange: a tag of five hundred attributes without a value.
            StringBuilder html = new StringBuilder("<p><b");
            for (int number = 0; number < 500; number++) {
                html.append(" a").append(number);
            }
            html.append('>').append("<p>x".repeat(10_000));

            // Act and Assert: each of them takes memory in each paragraph.
            assertThat(filter.isTooComplex(html.toString())).isTrue();
        }

        @Test
        @DisplayName("A long attribute that nothing repeats is fine")
        void longSingleAttribute_isFine() {
            // Arrange: a picture that came with the mail, as long as a mail may be, among closed paragraphs.
            String html = "<p>x</p>".repeat(1_000) + "<img src=\"data:image/png;base64,"
                    + "A".repeat(MailHtmlConstant.DOCUMENT_MAX_LENGTH / 2) + "\">" + "<p>x</p>".repeat(1_000);

            // Act and Assert: it takes no more memory than the mail itself.
            assertThat(filter.isTooComplex(html)).isFalse();
        }
    }

    @Nested
    @DisplayName("Writing plain text as HTML")
    class ToHtml {

        @Test
        @DisplayName("Its lines stay, and what looks like a tag is shown as it was written")
        void plainText_keepsItsLinesAndCharacters() {
            // Act and Assert: a line break, and no tag of the sender's.
            assertThat(filter.toHtml("Hi <b>\n1 & 2")).isEqualTo("<div>Hi &lt;b&gt;<br>1 &amp; 2</div>");
        }

        @ParameterizedTest
        @ValueSource(strings = {"", " \n "})
        @DisplayName("A text without words gives no HTML, not an empty box")
        void emptyText_givesNothing(String text) {
            // Act and Assert: nothing to show.
            assertThat(filter.toHtml(text)).isEmpty();
        }
    }

    @Nested
    @DisplayName("Reading it as text")
    class ToText {

        @Test
        @DisplayName("Each paragraph gets a line, and scripts are no text")
        void paragraphs_getALineEach() {
            // Act and Assert: two paragraphs, a line break and a script.
            assertThat(filter.toText("<p>Hello</p><script>evil()</script><p>Bye<br>Selin</p>"))
                    .isEqualTo("Hello\nBye\nSelin");
        }

        @ParameterizedTest(name = "{1}")
        @CsvSource(delimiter = '|', textBlock = """
                '<p>Thank you for\n  your order</p>'                    | 'Thank you for your order'
                '<p>Thank</p>\n\n<p>you</p>'                            | 'Thank\nyou'
                'Thank <b> you</b>'                                     | 'Thank you'
                'Thank<div>you</div>'                                   | 'Thank\nyou'
                '<pre>Thank  you\nAyla</pre>'                           | 'Thank  you\nAyla'
                '<p>If:</p><pre>if ready:\n    send()\n\n\nend</pre>'  | 'If:\nif ready:\n    send()\n\n\nend'
                '<pre>a<br><br><br>  b</pre><p>c</p>'                   | 'a\n\n\n  b\nc'
                '<br><br><p>a </p><br><br><br><p>b</p><br>'             | 'a\n\nb'
                '<section>Hello</section><section>Bye</section>'        | 'Hello\nBye'
                '<form>Hello</form><form>Bye</form>'                    | 'Hello\nBye'
                '<header>Offer</header>Hello<footer>Ayla</footer>'      | 'Offer\nHello\nAyla'
                '<table><tr><td>Total</td><td>100</td></tr></table>'    | 'Total 100'
                '<table><tr><th>A</th>\n<th>B</th></tr>\n<tr><td>1</td><td><p>2</p></td></tr></table>' | 'A B\n1\n2'
                """)
        @DisplayName("White space, paragraphs and cells are read as a browser shows them")
        void sourceLayout_isReadAsShown(String html, String text) {
            // Act and Assert: the lines of the source are not those of the reader.
            assertThat(filter.toText(html)).isEqualTo(text);
        }
    }
}
