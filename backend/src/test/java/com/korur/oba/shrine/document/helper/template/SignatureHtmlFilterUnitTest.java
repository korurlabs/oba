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

    @Test
    void filter_generatedSignaturePage_keepsOnlyTheCleanedTable() throws IOException {
        // Arrange
        String html;
        try (InputStream stream = SignatureHtmlFilterUnitTest.class.getResourceAsStream("/signature/signature-page.html")) {
            html = new String(stream.readAllBytes(), StandardCharsets.UTF_8);
        }

        // Act
        String result = filter().filter(html);

        // Assert
        assertThat(result).startsWith("<table id=\"signature\"").endsWith("</table>");
        assertThat(result).doesNotContain("<script", "@import", "<button", "<h1", "<!--", "Preview", "Download");
        assertThat(result).contains("data:image/png;base64,", "href=\"tel:+31201234567\"",
                "href=\"mailto:jan@example.com\"", "Jan Jansen", "mso-line-height-rule:exactly", "colspan=\"2\"");
        assertThat(filter().filter(result)).isEqualTo(result);
    }

    @ParameterizedTest
    @ValueSource(strings = {"handtekening_merthan_tukus.html", "imza_merthan_tukus.html"})
    void filter_realGeneratedSignatures_keepsTheTableWithBothPictures(String fileName) throws IOException {
        // Arrange
        String directory = System.getProperty(SAMPLES_PROPERTY);
        assumeTrue(directory != null, "set -D" + SAMPLES_PROPERTY + " to the signature directory to run this test");
        Path file = Path.of(directory, fileName);
        assumeTrue(Files.exists(file), fileName + " is not in the signature directory");
        String html = Files.readString(file, StandardCharsets.UTF_8);

        // Act
        String result = filter().filter(html);

        // Assert
        assertThat(result).startsWith("<table id=\"signature\"").endsWith("</table>")
                .doesNotContain("<script", "<button", "<h1", "<ol", "<!--");
        assertThat(result.split("<img src=\"data:image/png;base64,", -1)).hasSize(3);
    }

    @Test
    void filter_noSignatureTable_throwsRefused() {
        assertThatThrownBy(() -> filter().filter("<html><body><table id=\"other\"><tr><td>Jan</td></tr></table></body></html>"))
                .isInstanceOfSatisfying(ValidationException.class, (ValidationException exception) ->
                        assertThat(exception.getErrorCode())
                                .isEqualTo(ExceptionDomainDocumentError.VAL_SIGNATURE_HTML_REFUSED.getCode()));
    }

    @Test
    void filter_scriptAndEventHandler_areStripped() {
        // Act
        String result = filter().filter(page("<script>alert(1)</script><a href=\"https://example.com\" "
                + "onclick=\"alert(2)\">Web</a>"));

        // Assert
        assertThat(result).doesNotContain("script", "alert", "onclick").contains("<a href=\"https://example.com\">Web</a>");
    }

    @Test
    void filter_javascriptHref_isStripped() {
        // Act
        String result = filter().filter(page("<a href=\"java&#9;script:alert(1)\">x</a>"));

        // Assert
        assertThat(result).doesNotContain("href", "alert").contains("<a>x</a>");
    }

    @Test
    void filter_styleBlock_isStripped() {
        // Act
        String result = filter().filter(page("<style>p{display:none}</style><span style=\"color:#2f8fe9\">x</span>"));

        // Assert
        assertThat(result).doesNotContain("<style", "display:none").contains("<span style=\"color:#2f8fe9\">x</span>");
    }

    @Test
    void filter_dataPngInImgSrc_isKept() {
        // Act
        String result = filter().filter(page("<img src=\"" + PNG + "\" alt=\"Logo\">"));

        // Assert
        assertThat(result).contains("<img src=\"" + PNG + "\" alt=\"Logo\">");
    }

    @Test
    void filter_svgDataImage_isRemoved() {
        // Act
        String result = filter().filter(page("<img src=\"data:image/svg+xml;base64,PHN2Zz48L3N2Zz4=\" alt=\"Logo\">x"));

        // Assert
        assertThat(result).doesNotContain("<img", "svg").contains("<td>x</td>");
    }

    @Test
    void filter_brokenBase64PngDataImage_isRemoved() {
        // Act
        String result = filter().filter(page("<img src=\"data:image/png;base64,not*base64\" alt=\"Logo\">x"));

        // Assert
        assertThat(result).doesNotContain("<img", "not*base64").contains("<td>x</td>");
    }
}
