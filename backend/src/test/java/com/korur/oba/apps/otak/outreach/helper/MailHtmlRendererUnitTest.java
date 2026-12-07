package com.korur.oba.apps.otak.outreach.helper;

// 1. Framework-level
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;

// 2. Third-party

// 3. Java SDK
import java.util.List;

// 4. Internal
import com.korur.oba.apps.otak.outreach.constant.OutreachConstant;
import com.korur.oba.apps.otak.outreach.dto.internal.RenderedMailBodyInternal;
import com.korur.oba.connect.notification.dto.AttachmentEmail;

class MailHtmlRendererUnitTest {

    private static final String P = OutreachConstant.PARAGRAPH_OPEN;
    private static final String P_END = OutreachConstant.PARAGRAPH_CLOSE;

    private final MailHtmlRenderer renderer = new MailHtmlRenderer();

    private static String body(String inner) {
        return OutreachConstant.BODY_OPEN + inner + OutreachConstant.DIV_CLOSE;
    }

    @Nested
    class Body {

        @Test
        void blankLines_separateParagraphsAndSingleBreaksBecomeLineBreaks() {
            // Act
            RenderedMailBodyInternal result = renderer.render("Hallo Jan,\n\nRegel 1\r\nRegel 2\n \n\n\nGroet,\rPiet", null);

            // Assert
            assertThat(result.html()).isEqualTo(body(P + "Hallo Jan," + P_END + P + "Regel 1<br>Regel 2" + P_END
                    + P + "Groet,<br>Piet" + P_END));
            assertThat(result.inlineImages()).isEmpty();
        }

        @Test
        void consecutiveDashLines_formOneListBetweenTheTextAroundThem() {
            // Act
            RenderedMailBodyInternal result = renderer.render("We bieden:\n- scans\n- training\nTot snel", null);

            // Assert
            assertThat(result.html()).isEqualTo(body(P + "We bieden:" + P_END + OutreachConstant.LIST_OPEN
                    + "<li>scans</li><li>training</li>" + OutreachConstant.LIST_CLOSE + P + "Tot snel" + P_END));
        }

        @Test
        void dashWithoutSpace_isText() {
            // Act
            RenderedMailBodyInternal result = renderer.render("-5 procent", null);

            // Assert
            assertThat(result.html()).isEqualTo(body(P + "-5 procent" + P_END));
        }

        @Test
        void markupInTheBody_isEscapedBeforeAnyTagIsAdded() {
            // Act
            RenderedMailBodyInternal result = renderer.render("<b>Hi</b> & \"you\"\n- <script>x</script>", null);

            // Assert
            assertThat(result.html()).isEqualTo(body(P + "&lt;b&gt;Hi&lt;/b&gt; &amp; &quot;you&quot;" + P_END
                    + OutreachConstant.LIST_OPEN + "<li>&lt;script&gt;x&lt;/script&gt;</li>"
                    + OutreachConstant.LIST_CLOSE));
        }

        @Test
        void nonAsciiLetters_areKeptAsTheyAre() {
            // Act
            RenderedMailBodyInternal result = renderer.render("Merhaba Ayşe, teşekkürler", null);

            // Assert
            assertThat(result.html()).isEqualTo(body(P + "Merhaba Ayşe, teşekkürler" + P_END));
        }
    }

    @Nested
    class Footer {

        @ParameterizedTest
        @ValueSource(strings = {
                "U ontvangt deze e-mail omdat u klant bent.",
                "Bu e-postayı müşterimiz olduğunuz için alıyorsunuz.",
                "You receive this e-mail because you are a customer."})
        void lastParagraphWithAFooterPrefix_isRenderedAsFinePrintAfterTheSignature(String note) {
            // Act
            RenderedMailBodyInternal result = renderer.render("Hallo\n\n" + note, "<table id=\"signature\"></table>");

            // Assert
            assertThat(result.html()).isEqualTo(body(P + "Hallo" + P_END) + "<table id=\"signature\"></table>"
                    + OutreachConstant.FOOTER_OPEN + note + OutreachConstant.DIV_CLOSE);
        }

        @Test
        void footerPrefixInAnEarlierParagraph_staysBodyText() {
            // Act
            RenderedMailBodyInternal result = renderer.render("U ontvangt deze e-mail van ons.\n\nGroet", null);

            // Assert
            assertThat(result.html()).isEqualTo(body(P + "U ontvangt deze e-mail van ons." + P_END
                    + P + "Groet" + P_END));
        }

        @Test
        void urlsInTheFooter_becomeEscapedLinksWithoutTheClosingPunctuation() {
            // Act
            RenderedMailBodyInternal result = renderer.render("Hallo\n\nU ontvangt deze e-mail van ons. Afmelden: "
                    + "https://example.com/af?a=1&b=2.\nPrivacy: \"http://example.com/privacy\"", null);

            // Assert
            assertThat(result.html()).isEqualTo(body(P + "Hallo" + P_END) + OutreachConstant.FOOTER_OPEN
                    + "U ontvangt deze e-mail van ons. Afmelden: "
                    + "<a href=\"https://example.com/af?a=1&amp;b=2\" style=\"color:#6b7280;\">"
                    + "https://example.com/af?a=1&amp;b=2</a>.<br>Privacy: &quot;"
                    + "<a href=\"http://example.com/privacy\" style=\"color:#6b7280;\">http://example.com/privacy</a>"
                    + "&quot;" + OutreachConstant.DIV_CLOSE);
        }

        @Test
        void markupInTheFooter_isEscaped() {
            // Act
            RenderedMailBodyInternal result = renderer.render("You receive this e-mail <img src=x onerror=alert(1)>", null);

            // Assert
            assertThat(result.html()).isEqualTo(body("") + OutreachConstant.FOOTER_OPEN
                    + "You receive this e-mail &lt;img src=x onerror=alert(1)&gt;" + OutreachConstant.DIV_CLOSE);
        }
    }

    @Nested
    class Signature {

        @Test
        void signature_isPlacedBetweenTheBodyAndTheFooter() {
            // Act
            RenderedMailBodyInternal result = renderer.render("Hallo\n\nYou receive this e-mail as a test.",
                    "<table id=\"signature\"><tr><td>Jan</td></tr></table>");

            // Assert
            String html = result.html();
            assertThat(html.indexOf("Hallo")).isLessThan(html.indexOf("<table"));
            assertThat(html.indexOf("</table>")).isLessThan(html.indexOf("You receive this e-mail"));
        }

        @Test
        void dataUrlPictures_becomeInlineAttachmentsReferencedByContentId() {
            // Arrange
            String signature = "<table id=\"signature\"><tr><td>"
                    + "<img src=\"data:image/png;base64,AQID\" width=\"10\">"
                    + "<img src=\"https://example.com/logo.png\">"
                    + "<img src=\"data:image/JPEG;base64,BAU G\">"
                    + "</td></tr></table>";

            // Act
            RenderedMailBodyInternal result = renderer.render("Hallo", signature);

            // Assert
            List<AttachmentEmail> images = result.inlineImages();
            assertThat(images).extracting(AttachmentEmail::filename).containsExactly("signature-1.png", "signature-2.jpeg");
            assertThat(images).extracting(AttachmentEmail::contentType).containsExactly("image/png", "image/jpeg");
            assertThat(images.get(0).content()).containsExactly(1, 2, 3);
            assertThat(images.get(1).content()).containsExactly(4, 5, 6);
            assertThat(images.get(0).contentId()).isNotEqualTo(images.get(1).contentId());
            assertThat(result.html())
                    .contains("<img src=\"cid:" + images.get(0).contentId() + "\" width=\"10\">")
                    .contains("<img src=\"cid:" + images.get(1).contentId() + "\">")
                    .contains("<img src=\"https://example.com/logo.png\">")
                    .doesNotContain("data:image");
        }

        @Test
        void signatureWithoutDataUrls_hasNoInlineImagesAndIsKeptCompact() {
            // Arrange
            String signature = "<table id=\"signature\"><tr><td>Jan</td><td>Jansen</td></tr></table>";

            // Act
            RenderedMailBodyInternal result = renderer.render("Hallo", signature);

            // Assert
            assertThat(result.inlineImages()).isEmpty();
            assertThat(result.html()).endsWith("<table id=\"signature\"><tbody><tr><td>Jan</td><td>Jansen</td></tr>"
                    + "</tbody></table>");
        }
    }
}
