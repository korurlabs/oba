package com.korur.oba.apps.otak.outreach.dto.internal;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.List;

// 4. Internal
import com.korur.oba.apps.otak.outreach.helper.OutreachMailComposer;
import com.korur.oba.connect.notification.dto.Mail;

/**
 * The Microsoft Graph message of an outreach's mail, built by
 * {@link OutreachMailComposer#compose}, and the names of the files it carries.
 *
 * The names are kept apart from the message because the message's attachments also hold the
 * signature's inline pictures, which are part of the signature and not files a user attached.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-19
 * @updated 2026-12-19
 * @param message         the Graph message, ready for
 *                        {@link com.korur.oba.connect.notification.client.MsGraphClient#sendEmail}
 * @param attachmentNames the file names of the mail's attachments, in upload order, without the
 *                        signature's inline pictures
 * @param plainTextBody   the mail's body as written, before rendering and without the signature,
 *                        the form a test send keeps as its record
 */
public record ComposedOutreachMailInternal(
        Mail message,
        List<String> attachmentNames,
        String plainTextBody
) {
}
