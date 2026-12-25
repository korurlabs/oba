package com.korur.oba.apps.mail.util;

// 1. Framework-level
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

// 2. Third-party
import org.jsoup.Jsoup;
import org.jsoup.nodes.CDataNode;
import org.jsoup.nodes.Comment;
import org.jsoup.nodes.DataNode;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.DocumentType;
import org.jsoup.nodes.Element;
import org.jsoup.nodes.Node;
import org.jsoup.nodes.XmlDeclaration;

// 3. Java SDK
import java.util.List;

// 4. Internal
import com.korur.oba.apps.mail.constant.MailHtmlConstant;

import static org.assertj.core.api.Assertions.assertThat;

@DisplayName("The last look at the HTML of a mail")
class MailHtmlOutputUtilUnitTest {

    private static Element bodyOf(String html) {
        Document document = Jsoup.parse(html);
        document.outputSettings(new Document.OutputSettings().prettyPrint(false));
        return document.body();
    }

    @Nested
    @DisplayName("Whether it is safe")
    class IsSafe {

        @Test
        @DisplayName("Content that is written as it is, and not as words, is never safe")
        void contentThatIsNoText_isUnsafe() {
            // Arrange: every kind the parser knows, below a tag that is allowed.
            List<Node> contents = List.of(new DataNode("<img src=x>"), new Comment("x"), new CDataNode("<img src=x>"),
                    new XmlDeclaration("xml", false), new DocumentType("html", "", ""));
            for (Node content : contents) {
                Element body = bodyOf("<div></div>");
                body.child(0).appendChild(content);

                // Act and Assert: one of it is enough.
                assertThat(MailHtmlOutputUtil.isSafe(body, true)).as(content.nodeName()).isFalse();
            }
        }

        @ParameterizedTest
        @ValueSource(strings = {"<form>x</form>", "<svg><a>x</a></svg>", "<b onclick=\"x\">x</b>",
                "<b style=\"x\">x</b>", "<a href=\"javascript:x\">x</a>", "<a href=\"data:text/html,x\">x</a>",
                "<a target=\"_self\">x</a>",
                "<b href=\"https://ok.test\">x</b>", "<img src=\"http://t.test/a.png\">",
                "<img src=\"data:image/svg+xml,x\">"})
        @DisplayName("A tag, an attribute or an address that is not named is not safe")
        void unnamedMarkup_isUnsafe(String html) {
            // Act and Assert: also for a reader who wants pictures.
            assertThat(MailHtmlOutputUtil.isSafe(bodyOf(html), true)).isFalse();
        }

        @Test
        @DisplayName("What a mail is made of is safe")
        void namedMarkup_isSafe() {
            // Arrange: words, a link as Oba writes it, and a picture that came with the mail.
            Element body = bodyOf("<div align=\"left\">1 &lt; 2 <a href=\"https://ok.test\" target=\"_blank\" "
                    + "rel=\"noopener noreferrer nofollow\">x</a>"
                    + "<img src=\"data:image/png;base64,iVBO\" alt=\"x\"></div>");

            // Act and Assert: it can be shown.
            assertThat(MailHtmlOutputUtil.isSafe(body, false)).isTrue();
        }

        @ParameterizedTest(name = "wanted={0}")
        @CsvSource({"true,true", "false,false"})
        @DisplayName("A picture on another server is safe for a reader who asked for it")
        void remotePicture_needsTheReader(boolean isWanted, boolean isSafe) {
            // Act and Assert: its owner learns that the mail was opened.
            assertThat(MailHtmlOutputUtil.isSafe(bodyOf("<img src=\"https://t.test/a.png\">"), isWanted))
                    .isEqualTo(isSafe);
        }
    }

    @Nested
    @DisplayName("Whether it is too long")
    class IsTooLong {

        @ParameterizedTest(name = "{0} characters too many: {1}")
        @CsvSource({"0,false", "1,true"})
        @DisplayName("Words, tags and attributes count together")
        void everything_isCounted(int extra, boolean isTooLong) {
            // Arrange: a tag of one letter with a title of five, and half of the rest on each side.
            int rest = MailHtmlConstant.DOCUMENT_MAX_LENGTH - "body".length() - "b".length() - "title".length();
            Element body = bodyOf("<b title=\"" + "A".repeat(rest / 2) + "\">" + "x".repeat(rest - rest / 2 + extra)
                    + "</b>");

            // Act and Assert: the limit itself still passes.
            assertThat(MailHtmlOutputUtil.isTooLong(body)).isEqualTo(isTooLong);
        }
    }

    @Nested
    @DisplayName("Measuring one tag")
    class Measure {

        @ParameterizedTest(name = "{0}: {1}")
        @CsvSource({"<b>words</b>,1", "'<b title=\"abc\">words</b>',9", "<b a1 a2>words</b>,5"})
        @DisplayName("Its name counts, with the names and values of its attributes, but not the words inside")
        void tag_countsWithItsAttributes(String html, long length) {
            // Act and Assert: also an attribute without a value.
            assertThat(MailHtmlOutputUtil.measure(bodyOf(html).child(0))).isEqualTo(length);
        }
    }

    @Nested
    @DisplayName("Writing it")
    class Write {

        @Test
        @DisplayName("Words are escaped")
        void words_areEscaped() {
            // Act and Assert: a tag that the sender wrote as words stays words.
            assertThat(MailHtmlOutputUtil.write(bodyOf("<p>&lt;script&gt;</p>"))).contains("<p>&lt;script&gt;</p>");
        }

        @ParameterizedTest(name = "{0} characters too many: {1}")
        @CsvSource({"0,true", "1,false"})
        @DisplayName("It stops at the limit, whatever the checks before it let through")
        void longOutput_isStopped(int extra, boolean isWritten) {
            // Arrange: a document that nobody measured.
            Element body = bodyOf("x".repeat(MailHtmlConstant.OUTPUT_MAX_LENGTH + extra));

            // Act and Assert: nothing at all instead of the first part, which could end inside a tag.
            assertThat(MailHtmlOutputUtil.write(body).isPresent()).isEqualTo(isWritten);
        }
    }
}
