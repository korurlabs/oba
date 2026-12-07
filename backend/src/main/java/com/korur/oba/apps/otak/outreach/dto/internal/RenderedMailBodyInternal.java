package com.korur.oba.apps.otak.outreach.dto.internal;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.List;

// 4. Internal
import com.korur.oba.connect.notification.dto.AttachmentEmail;
import com.korur.oba.apps.otak.outreach.helper.MailHtmlRenderer;

/**
 * The HTML body of an outgoing mail and the pictures it shows inline, built by
 * {@link MailHtmlRenderer#render}.
 *
 * Each inline picture carries the content id that an img element of the HTML refers to through
 * "cid:", so the two only work together: the send adds the pictures to the Graph message's
 * attachments and counts their bytes in the size limit of one request.
 *
 * @param html         the HTML body: the body text, the signature and the footer
 * @param inlineImages the signature pictures, each with a content id; empty without a signature
 *                     or without pictures
 */
public record RenderedMailBodyInternal(
        String html,
        List<AttachmentEmail> inlineImages
) {
}
