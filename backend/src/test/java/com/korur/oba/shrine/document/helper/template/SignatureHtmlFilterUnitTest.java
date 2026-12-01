package com.korur.oba.shrine.document.helper.template;

// 1. Framework-level
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

// 2. Third-party

// 3. Java SDK
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

// 4. Internal
import com.korur.oba.dojo.exception.internal.business.ValidationException;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.document.exception.ExceptionDomainDocumentError;

@ExtendWith(MockitoExtension.class)
class SignatureHtmlFilterUnitTest {

    /**
     * Directory with signature files exported by the signature generator. Those files hold real
     * contact details, so they stay out of the repository; the test over them runs only when
     * this system property names their directory.
     */
    private static final String SAMPLES_PROPERTY = "oba.signature.samples";

    private static final String PNG = "data:image/png;base64,iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR42mNk"
            + "YPhfDwAChwGA60e6kgAAAABJRU5ErkJggg==";

    @Mock
    private LoggingService loggingService;

    private SignatureHtmlFilter filter() {
        return new SignatureHtmlFilter(loggingService);
    }

    private static String page(String cell) {
        return "<html><body><p>Preview</p><table id=\"signature\"><tr><td>" + cell
                + "</td></tr></table></body></html>";
    }

    private static String resource(String name) throws IOException {
        try (InputStream stream = SignatureHtmlFilterUnitTest.class.getResourceAsStream(name)) {
            return new String(stream.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    @Test
    void filter_generatedSignaturePage_keepsOnlyTheTableWithoutComments() throws IOException {
        // Act
        String result = filter().filter(resource("/signature/signature-page.html"));

        // Assert
        assertThat(result).startsWith("<table id=\"signature\"").endsWith("</table>");
        assertThat(result).doesNotContain("<script", "@import", "<button", "<h1", "<!--", "Preview");
        assertThat(result).contains("data:image/png;base64,", "href=\"tel:+31201234567\"",
                "href=\"mailto:jan@example.com\"", "Jan Jansen", "mso-line-height-rule:exactly");
    }

    @Test
    void filter_filteredSignature_passesAgainUnchanged() throws IOException {
        // Arrange
        String once = filter().filter(resource("/signature/signature-page.html"));

        // Act
        String twice = filter().filter(once);

        // Assert
        assertThat(twice).isEqualTo(once);
    }

    @ParameterizedTest
    @ValueSource(strings = {"handtekening_merthan_tukus.html", "imza_merthan_tukus.html"})
    void filter_realGeneratedSignatures_areAccepted(String fileName) throws IOException {
        // Arrange
        String directory = System.getProperty(SAMPLES_PROPERTY);
        assumeTrue(directory != null, "set -D" + SAMPLES_PROPERTY + " to the signature directory to run this test");
        String html = Files.readString(Path.of(directory, fileName), StandardCharsets.UTF_8);

        // Act
        String result = filter().filter(html);

        // Assert
        assertThat(result).startsWith("<table id=\"signature\"").doesNotContain("<script", "@import", "<!--");
        assertThat(result).contains("data:image/png;base64,");
    }

    @Test
    void filter_allowedLinksAndPictures_areKept() {
        // Arrange
        String html = page("<a href=\"https://example.com\">Web</a><a href=\"http://example.com\">Old</a>"
                + "<a href=\"mailto:jan@example.com\">Mail</a><a href=\"tel:+31201234567\">Phone</a>"
                + "<img src=\"" + PNG + "\"><img src=\"https://example.com/logo.png\">"
                + "<span style=\"background:url('https://example.com/bg.png')\">x</span>");

        // Act
        String result = filter().filter(html);

        // Assert
        assertThat(result).contains("https://example.com/logo.png", PNG, "tel:+31201234567");
    }

    @Test
    void filter_noSignatureTable_throwsRefused() {
        assertRefused("<html><body><table id=\"other\"><tr><td>Jan</td></tr></table></body></html>");
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "<script>alert(1)</script>",
            "<iframe src=\"https://example.com\"></iframe>",
            "<object data=\"https://example.com/x.swf\"></object>",
            "<embed src=\"https://example.com/x.swf\">",
            "<form action=\"https://example.com\"><input name=\"q\"></form>",
            "<svg><circle r=\"1\"></circle></svg>",
            "<style>@import url(https://example.com/x.css);</style>",
            "<style>@IMPORT 'x.css';</style>",
            "<span style=\"background:url(javascript:alert(1))\">x</span>",
            "<span style=\"width:expression(alert(1))\">x</span>",
            "<span style=\"color:\\72 ed\">x</span>",
            "<img src=\"x.png\" onerror=\"alert(1)\">",
            "<a href=\"https://example.com\" ONCLICK=\"alert(1)\">x</a>",
            "<a href=\"javascript:alert(1)\">x</a>",
            "<a href=\"java&#9;script:alert(1)\">x</a>",
            "<a href=\" JavaScript:alert(1)\">x</a>",
            "<a href=\"vbscript:msgbox(1)\">x</a>",
            "<a href=\"/relative/path\">x</a>",
            "<a href=\"file:///etc/passwd\">x</a>",
            "<img src=\"data:text/html;base64,PHNjcmlwdD4=\">",
            "<img src=\"data:image/svg+xml;base64,PHN2Zz4=\">",
            "<img src=\"data:image/png;base64,A\">",
            "<img srcset=\"https://example.com/a.png 1x\">",
            "<td background=\"javascript:alert(1)\">x</td>"
    })
    void filter_forbiddenContentInTheTable_throwsRefused(String cell) {
        assertRefused(page(cell));
    }

    /**
     * Only an img src becomes an inline attachment at send time; a data URL picture anywhere else
     * would go out as a data: URI and escape the attachment size cap.
     */
    @ParameterizedTest
    @ValueSource(strings = {
            "<td background=\"" + PNG + "\">x</td>",
            "<span style=\"background-image:url(" + PNG + ")\">x</span>",
            "<span style=\"background-image:url('" + PNG + "')\">x</span>",
            "<a href=\"" + PNG + "\">x</a>",
            "<video poster=\"" + PNG + "\"></video>"
    })
    void filter_dataImageOutsideImgSrc_throwsRefused(String cell) {
        assertRefused(page(cell));
    }

    /**
     * CSS that would carry a picture past the url() scheme check: a url() whose quote spans into
     * the next declaration and hides a second url() there, and the image functions that take a
     * plain string instead of url().
     */
    @ParameterizedTest
    @ValueSource(strings = {
            "<span style=\"background:url('http://a' x);"
                    + "background-image:url(data:image/svg+xml;base64,PHN2Zz4=)/*')*/\">x</span>",
            "<span style=\"background:url('http://a' x);background-image:url(file:///etc/x.png)\">x</span>",
            "<span style=\"background-image:image-set('file:///etc/x.png' 1x)\">x</span>",
            "<span style=\"background-image:-webkit-image-set('data:image/svg+xml;base64,PHN2Zz4=' 1x)\">x</span>",
            "<span style=\"background-image:IMAGE( 'file:///etc/x.png' )\">x</span>",
            "<span style=\"background:url(https://example.com/a.png),url(file:///etc/x.png)\">x</span>"
    })
    void filter_cssPictureBypass_throwsRefused(String cell) {
        assertRefused(page(cell));
    }

    @Test
    void filter_twoAllowedCssUrls_areKept() {
        // Arrange
        String cell = "<span style=\"background:url( 'https://example.com/a.png' ), url(https://example.com/b.png)\">x"
                + "</span>";

        // Act
        String result = filter().filter(page(cell));

        // Assert
        assertThat(result).contains("https://example.com/a.png", "https://example.com/b.png");
    }

    /**
     * A style block's rules reach the whole mail, so it could hide the body or the opt-out
     * footer; inline style attributes stay allowed.
     */
    @Test
    void filter_styleBlockInTheTable_throwsRefused() {
        assertRefused(page("<style>p{display:none}</style>x"));
    }

    @Test
    void filter_eventAttributeOnTheTableItself_throwsRefused() {
        assertRefused("<table id=\"signature\" onmouseover=\"alert(1)\"><tr><td>Jan</td></tr></table>");
    }

    private void assertRefused(String html) {
        assertThatThrownBy(() -> filter().filter(html))
                .isInstanceOfSatisfying(ValidationException.class, (ValidationException exception) ->
                        assertThat(exception.getErrorCode())
                                .isEqualTo(ExceptionDomainDocumentError.VAL_SIGNATURE_HTML_REFUSED.getCode()));
    }
}
