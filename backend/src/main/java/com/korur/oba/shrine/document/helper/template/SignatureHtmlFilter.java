package com.korur.oba.shrine.document.helper.template;

// 1. Framework-level
import org.springframework.stereotype.Component;

// 2. Third-party
import lombok.RequiredArgsConstructor;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.jsoup.safety.Cleaner;
import org.jsoup.safety.Safelist;

// 3. Java SDK
import java.util.Base64;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;

// 4. Internal
import com.korur.oba.dojo.exception.internal.business.ValidationException;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.document.constant.common.DocumentFileConstant;
import com.korur.oba.shrine.document.constant.template.DocumentTemplateExceptionLogConstant;
import com.korur.oba.shrine.document.constant.template.SignatureHtmlConstant;
import com.korur.oba.shrine.document.exception.ExceptionDomainDocumentError;

/**
 * Reduces the uploaded HTML of a SIGNATURE document template to its signature table and cleans
 * that table.
 *
 * An admin uploads the signature, and Otak embeds it in mails to people outside the
 * organization, so only plain table layout and inline formatting may reach them. The uploaded
 * file is usually a whole page (a preview with buttons, a copy script, a style sheet) around one
 * table with the id "signature". Only that table is kept, and jsoup's cleaner removes from it
 * every tag, attribute and URL scheme that {@link SignatureHtmlConstant} does not allow: scripts,
 * event handlers, style blocks, comments and javascript: or relative links disappear silently.
 * A data URL picture survives only as valid base64 PNG, JPEG or GIF, the form send time can
 * inline; any other data URL picture is removed.
 *
 * Called by
 * {@link com.korur.oba.shrine.document.service.template.impl.DocumentTemplateServiceImpl#replaceFiles}
 * for a SIGNATURE template, before anything is uploaded.
 */
@Component
@RequiredArgsConstructor
public class SignatureHtmlFilter {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(SignatureHtmlFilter.class);

    private static final Safelist SAFELIST = buildSafelist();

    private final LoggingService loggingService;

    /**
     * Returns the cleaned signature table of the HTML.
     *
     * @param html the uploaded HTML file as text
     * @return the outer HTML of the cleaned signature table, the only part that is stored
     * @throws ValidationException {@link ExceptionDomainDocumentError#VAL_SIGNATURE_HTML_REFUSED}
     *         (DOC_VAL_005) when the HTML has no signature table; the details name the html part
     */
    public String filter(String html) {
        // Written compactly, here and after cleaning, so the stored signature has no whitespace
        // that a mail client could render as gaps between the table cells.
        Document.OutputSettings outputSettings = new Document.OutputSettings().prettyPrint(false);
        Document document = Jsoup.parse(html);
        document.outputSettings(outputSettings);
        Element table = document.selectFirst(SignatureHtmlConstant.SIGNATURE_SELECTOR);
        if (table == null) {
            loggingService.warn(LOG_PREFIX, LogLayer.HELPER, DocumentTemplateExceptionLogConstant.SIGNATURE_HTML_REFUSED,
                    SignatureHtmlConstant.TABLE_MISSING_MESSAGE);
            throw new ValidationException(ExceptionDomainDocumentError.VAL_SIGNATURE_HTML_REFUSED,
                    Map.of(DocumentFileConstant.PART_HTML, SignatureHtmlConstant.TABLE_MISSING_MESSAGE));
        }
        Document cleaned = new Cleaner(SAFELIST)
                .clean(Jsoup.parseBodyFragment(table.outerHtml(), SignatureHtmlConstant.NO_BASE_URI));
        cleaned.outputSettings(outputSettings);
        removeUninlinableDataImages(cleaned);
        return cleaned.body().html();
    }

    /**
     * Removes every img whose data URL is not valid base64 PNG, JPEG or GIF.
     *
     * @param cleaned the cleaned signature, changed in place
     */
    private static void removeUninlinableDataImages(Document cleaned) {
        for (Element image : cleaned.select(SignatureHtmlConstant.IMAGE_TAG)) {
            String source = SignatureHtmlConstant.WHITESPACE_PATTERN
                    .matcher(image.attr(SignatureHtmlConstant.IMAGE_SOURCE_ATTRIBUTE)).replaceAll("");
            if (!source.toLowerCase(Locale.ROOT).startsWith(SignatureHtmlConstant.DATA_URL_PREFIX)) {
                continue;
            }
            Matcher dataImage = SignatureHtmlConstant.DATA_IMAGE_PATTERN.matcher(source);
            if (!dataImage.matches()) {
                image.remove();
                continue;
            }
            try {
                Base64.getDecoder().decode(dataImage.group(SignatureHtmlConstant.DATA_IMAGE_CONTENT_GROUP));
            } catch (IllegalArgumentException invalidBase64) {
                // Removing the picture is the handling: the mail would otherwise fail at send time.
                image.remove();
            }
        }
    }

    /**
     * Builds the allow-list from {@link SignatureHtmlConstant}, starting from nothing allowed.
     *
     * @return the allow-list of the signature table
     */
    private static Safelist buildSafelist() {
        Safelist safelist = Safelist.none()
                .addTags(array(SignatureHtmlConstant.ALLOWED_TAGS))
                .addAttributes(SignatureHtmlConstant.ALL_TAGS, array(SignatureHtmlConstant.COMMON_ATTRIBUTES))
                .addAttributes(SignatureHtmlConstant.TABLE_TAG, array(SignatureHtmlConstant.TABLE_ATTRIBUTES))
                .addAttributes(SignatureHtmlConstant.IMAGE_TAG, array(SignatureHtmlConstant.IMAGE_ATTRIBUTES))
                .addAttributes(SignatureHtmlConstant.LINK_TAG, array(SignatureHtmlConstant.LINK_ATTRIBUTES))
                .addAttributes(SignatureHtmlConstant.FONT_TAG, array(SignatureHtmlConstant.FONT_ATTRIBUTES))
                .addProtocols(SignatureHtmlConstant.IMAGE_TAG, SignatureHtmlConstant.IMAGE_SOURCE_ATTRIBUTE,
                        array(SignatureHtmlConstant.IMAGE_PROTOCOLS))
                .addProtocols(SignatureHtmlConstant.LINK_TAG, SignatureHtmlConstant.LINK_HREF_ATTRIBUTE,
                        array(SignatureHtmlConstant.LINK_PROTOCOLS));
        for (String cellTag : SignatureHtmlConstant.CELL_TAGS) {
            safelist.addAttributes(cellTag, array(SignatureHtmlConstant.CELL_ATTRIBUTES));
        }
        return safelist;
    }

    private static String[] array(List<String> values) {
        return values.toArray(new String[0]);
    }
}
