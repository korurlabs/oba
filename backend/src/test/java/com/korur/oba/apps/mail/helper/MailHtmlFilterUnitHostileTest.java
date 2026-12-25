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
import org.jsoup.nodes.Attribute;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;

// 3. Java SDK
import java.util.List;
import java.util.Locale;
import java.util.Random;
import java.util.regex.Pattern;

// 4. Internal
import com.korur.oba.apps.mail.constant.MailHtmlConstant;
import com.korur.oba.apps.mail.dto.internal.FilteredHtml;
import com.korur.oba.dojo.logging.service.LoggingService;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Reads the filtered HTML again, as a browser does, and looks for anything that runs, loads or leads astray. The rules
 * are written down here a second time on purpose: a mistake in the constants of the filter must not hide itself.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-25
 * @updated 2026-12-25
 */
@DisplayName("Hostile HTML that was filtered, read once more")
class MailHtmlFilterUnitHostileTest {

    private static final List<String> TAGS_THAT_ACT = List.of("script", "style", "iframe", "frame", "object", "embed",
            "form", "input", "button", "textarea", "select", "meta", "link", "base", "svg", "math", "template",
            "noscript", "noembed", "noframes", "xmp", "plaintext", "title", "video", "audio", "source", "picture");
    private static final Pattern LINK = Pattern.compile("(https?|mailto):.*", Pattern.DOTALL);
    private static final Pattern EMBEDDED_IMAGE = Pattern.compile("data:image/(png|jpeg|gif);base64,.*",
            Pattern.DOTALL);

    private static final String IMAGE = "<img src=\"https://evil.test/a.png\" onerror=\"evil()\">";
    private static final List<String> PIECES = List.of("<b title=\"%s\">", "</b>", "<a href=\"https://ok.test/%s\">",
            "<a href=\"javascript:evil()\">", "</a>", "<div>", "</div>", "<p>", "</p>", "<table>", "<tr>", "<td>",
            "</table>", "<svg>", "</svg>", "<math>", "<mtext>", "<mglyph>", "</math>", "<style>", "</style>", "<xmp>",
            "</xmp>", "<noscript>", "</noscript>", "<title>", "</title>", "<textarea>", "</textarea>", "<template>",
            "</template>", "<noembed>", "</noembed>", "<select>", "<option>", "</select>", "<script>evil()</script>",
            "<!--", "-->", "--!>", "<![CDATA[", "]]>", "<?php", "<plaintext>", "<listing>", "<form>", "</form>",
            "<pre>", "<br/", "\"", "'", ">", "&lt;img src=x onerror=evil()&gt;", "words", IMAGE,
            "<img src=\"data:image/svg+xml,evil\">", "<font color=\"%s\">", "</font>", "<foreignObject>", "<desc>");

    private final MailHtmlFilter filter = new MailHtmlFilter(new LoggingService());

    private static void assertHarmless(String html, FilteredHtml filtered) {
        // The first reading gives what the browser gets, and a second one finds what changes its meaning on the way
        Document document = Jsoup.parse(filtered.html());
        assertThat(Jsoup.parse(document.body().html()).select(String.join(",", TAGS_THAT_ACT))).as(html).isEmpty();
        assertThat(document.body().select(String.join(",", TAGS_THAT_ACT))).as(html).isEmpty();
        for (Element element : document.body().children().select("*")) {
            for (Attribute attribute : element.attributes()) {
                String name = attribute.getKey().toLowerCase(Locale.ROOT);
                String value = attribute.getValue().trim().toLowerCase(Locale.ROOT);
                assertThat(name).as(html).doesNotStartWith("on").isNotIn("style", "id", "name", "class", "srcset");
                if (name.equals("href")) {
                    assertThat(value).as(html).matches(LINK);
                }
                if (name.equals("src")) {
                    assertThat(value).as(html).matches(EMBEDDED_IMAGE);
                }
            }
        }
    }

    // Open tags inside each other, on which the parser itself fails
    private static String unreadable(String unit) {
        return unit.repeat(520);
    }

    private static String withCopies(String tag, int length, int blocks, int ends, String end) {
        // Open blocks inside the tag, and then its end again and again
        return tag.replace("%s", "A".repeat(length)) + "<div>".repeat(blocks) + end.repeat(ends) + "x";
    }

    @Nested
    @DisplayName("Filtering it")
    class Filter {

        @ParameterizedTest
        @ValueSource(strings = {
                "<xmp>" + IMAGE + "</xmp>",
                "<xmp><script>evil()</script></xmp>",
                "<form><xmp>" + IMAGE + "</xmp></form>",
                "<plaintext>" + IMAGE,
                "<listing>" + IMAGE + "</listing>",
                "<noembed>" + IMAGE + "</noembed>",
                "<noframes>" + IMAGE + "</noframes>",
                "<noscript>" + IMAGE + "</noscript>",
                "<noscript><p title=\"</noscript>" + IMAGE + "\"></noscript>",
                "<textarea>" + IMAGE + "</textarea>",
                "<textarea></textarea " + IMAGE,
                "<title>" + IMAGE + "</title>",
                "<template>" + IMAGE + "</template>",
                "<iframe>" + IMAGE + "</iframe>",
                "<svg><![CDATA[" + IMAGE + "]]></svg>",
                "<svg><style><!--</style>" + IMAGE + "--></svg>",
                "<svg></p><style><a title=\"</style>" + IMAGE + "\">",
                "<svg><desc><xmp>" + IMAGE + "</xmp></desc></svg>",
                "<svg><a xlink:href=\"javascript:evil()\"><text>x</text></a></svg>",
                "<math><annotation-xml encoding=\"text/html\"><xmp>" + IMAGE + "</xmp></annotation-xml></math>",
                "<form><math><mtext></form><form><mglyph><style></math>" + IMAGE,
                "<math><mtext><table><mglyph><style><!--</style><img title=\"--&gt;&lt;img src=1 onerror=evil()&gt;\">",
                "<b title=\"</xmp><script>evil()</script>\">x</b>",
                "<!--><script>evil()</script>-->",
                "<!--" + IMAGE + "--!>" + IMAGE,
                "<![CDATA[" + IMAGE + "]]>",
                "<?xml " + IMAGE + "?>",
                "<img src=\"https://evil.test/a.png\"/onerror=evil()//",
                "<img/src=x/onerror=evil()>",
                "<a href=\"&#106;avascript:evil()\">x</a>",
                "<a href=\"\u0001javascript:evil()\">x</a>",
                "<a href=\"vbscript:evil()\">x</a><a href=\"//evil.test\">x</a>",
                "<select><template><style><!--</style>" + IMAGE + "--></template></select>",
                "<table><td><xmp></table>" + IMAGE + "</xmp>",
                "<p>\u0000<scr\u0000ipt>evil()</scr\u0000ipt>"})
        @DisplayName("No trick known from a browser gets through")
        void knownTrick_isHarmless(String html) {
            // Act and Assert: read again, it holds nothing that acts.
            assertHarmless(html, filter.filter(html, false));
        }

        @Test
        @DisplayName("A picture in a tag that is not read is not loaded either")
        void pictureInUnreadTag_isLeftOut() {
            // Act and Assert: neither as a picture nor as words.
            assertThat(filter.filter("<p>Hi</p><xmp>" + IMAGE + "</xmp>", true).html()).isEqualTo("<p>Hi</p>");
        }

        @Test
        @Timeout(60)
        @DisplayName("Thousands of random mixes of tags, broken ends and long attributes are harmless")
        void randomMixes_areHarmless() {
            // Arrange: always the same mixes, so a failure can be repeated.
            Random random = new Random(20261225);
            for (int round = 0; round < 5_000; round++) {
                StringBuilder html = new StringBuilder();
                int pieces = 1 + random.nextInt(40);
                for (int piece = 0; piece < pieces; piece++) {
                    String attribute = "A".repeat(random.nextInt(200));
                    html.append(PIECES.get(random.nextInt(PIECES.size())).replace("%s", attribute));
                }

                // Act: filter it for a reader who does not want pictures.
                FilteredHtml filtered = filter.filter(html.toString(), false);

                // Assert: it is shown, so the filter itself removed everything, and it holds nothing that acts.
                assertThat(filtered.html()).as(html.toString()).isNotNull();
                assertHarmless(html.toString(), filtered);
            }
        }

        @Test
        @Timeout(60)
        @DisplayName("One mix repeated hundreds of times is harmless, or not shown at all")
        void repeatedMixes_areHarmless() {
            // Arrange: always the same mixes, so a failure can be repeated.
            Random random = new Random(20261226);
            for (int round = 0; round < 1_000; round++) {
                StringBuilder unit = new StringBuilder();
                int pieces = 1 + random.nextInt(6);
                for (int piece = 0; piece < pieces; piece++) {
                    unit.append(PIECES.get(random.nextInt(PIECES.size())).replace("%s", "A".repeat(random.nextInt(9))));
                }
                String html = unit.toString().repeat(300 + random.nextInt(500));

                // Act: only what is not too complex is filtered, as for a real mail.
                if (!filter.isTooComplex(html)) {
                    FilteredHtml filtered = filter.filter(html, false);

                    // Assert: nothing at all, or nothing that acts.
                    if (filtered.html() != null) {
                        assertHarmless(unit.toString(), filtered);
                    }
                }
            }
        }

        @ParameterizedTest
        @ValueSource(strings = {"<div><p><font><b>", "<div><p><code><s>"})
        @DisplayName("HTML on which the parser fails is not shown, and is no error")
        void unreadableHtml_isNotShown(String unit) {
            // Act and Assert: also when nobody asked first whether it is too complex.
            assertThat(filter.filter(unreadable(unit), false).html()).isNull();
        }

        @ParameterizedTest(name = "{0} with {1} characters, {2} blocks and {3} ends")
        @CsvSource(delimiter = '|', textBlock = """
                <b title="%s">                    | 400000 | 5000 | 5000 | </b>
                <b title="%s">                    | 20000  | 800  | 100  | </b>
                <a href="https://ok.test/%s">     | 400000 | 5000 | 5000 | </a>
                <font color="%s"><i title="%s">   | 200000 | 600  | 600  | </i></font>
                """)
        @DisplayName("A tag that its end repeats in every open block is never written, also when nobody asked first")
        void copiesOfAnEndTag_areNotWritten(String tag, int length, int blocks, int ends, String end) {
            // Act and Assert: the text is shown instead.
            assertThat(filter.filter(withCopies(tag, length, blocks, ends, end), false).html()).isNull();
        }

        @Test
        @DisplayName("HTML that grows too much when it is escaped is not written")
        void tooLongOutput_isNotShown() {
            // Arrange: short enough to be read, and five times as long when it is written.
            String html = "&".repeat(MailHtmlConstant.OUTPUT_MAX_LENGTH / 5 + 1);

            // Act and Assert: the text is shown instead.
            assertThat(filter.filter(html, false).html()).isNull();
        }
    }

    @Nested
    @DisplayName("Whether it is too complex to read")
    class IsTooComplex {

        @ParameterizedTest
        @ValueSource(strings = {"<div><p><font><b>", "<div><p><code><s>"})
        @DisplayName("HTML on which the parser fails is too much")
        void unreadableHtml_isTooMuch(String unit) {
            // Act and Assert: the text of the mail is shown instead.
            assertThat(filter.isTooComplex(unreadable(unit))).isTrue();
        }

        @ParameterizedTest(name = "{0} with {1} characters, {2} blocks and {3} ends")
        @CsvSource(delimiter = '|', textBlock = """
                <b title="%s">                    | 400000 | 5000 | 5000 | </b>
                <b title="%s">                    | 20000  | 800  | 100  | </b>
                <a href="https://ok.test/%s">     | 400000 | 5000 | 5000 | </a>
                <font color="%s"><i title="%s">   | 200000 | 600  | 600  | </i></font>
                """)
        @DisplayName("A tag that its end repeats in every open block is too much")
        void copiesOfAnEndTag_areTooMuch(String tag, int length, int blocks, int ends, String end) {
            // Act and Assert: the parser would write each copy with everything the tag carries.
            assertThat(filter.isTooComplex(withCopies(tag, length, blocks, ends, end))).isTrue();
        }

        @ParameterizedTest(name = "{0}: {1}")
        @CsvSource({"64,false", "65,true"})
        @DisplayName("One tag with more attributes than a person writes is too much")
        void attributesOfOneTag_areCounted(int attributes, boolean isTooComplex) {
            // Arrange: short ones without a value.
            StringBuilder html = new StringBuilder("<b");
            for (int number = 0; number < attributes; number++) {
                html.append(" a").append(number);
            }

            // Act and Assert: the limit itself still passes.
            assertThat(filter.isTooComplex(html.append(">x</b>").toString())).isEqualTo(isTooComplex);
        }
    }

    @Nested
    @DisplayName("Reading it as plain text")
    class ToText {

        @ParameterizedTest
        @ValueSource(strings = {"<div><p><font><b>", "<div><p><code><s>"})
        @DisplayName("HTML on which the parser fails has no text, and is no error")
        void unreadableHtml_hasNoText(String unit) {
            // Act and Assert: also when nobody asked first whether it is too complex.
            assertThat(filter.toText(unreadable(unit) + "words")).isEmpty();
        }
    }
}
