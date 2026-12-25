package com.korur.oba.apps.mail.dto.internal;

// 3. Java SDK
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

// 4. Internal
import com.korur.oba.apps.mail.constant.MailUndoConstant;
import com.korur.oba.apps.mail.constant.MailboxConstant;

/**
 * How to put one mail back as it was before a change. It holds ids and marks only.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-24
 * @updated 2026-12-24
 * @param mailId         the mail
 * @param folderIds      the folders it was in; empty when the change did not move it
 * @param movedTo        the folder the change put it in, or null; a mail that has left it since is not put back
 * @param keywords       the marks it had, each with whether it was set
 */
public record MailRestore(String mailId, List<String> folderIds, String movedTo, Map<String, Boolean> keywords) {

    public MailRestore {
        if (mailId == null || folderIds == null || keywords == null) {
            throw new IllegalArgumentException(MailUndoConstant.STATE_MISSING);
        }
        // The copy refuses an empty place in the list, which would name no folder
        folderIds = List.copyOf(folderIds);
        ensureReal(MailboxConstant.MAIL_ID, mailId);
        // Each folder it goes back to
        for (String folderId : folderIds) {
            ensureReal(MailboxConstant.SERVER_ID, folderId);
        }
        // Only a mail that was moved has one
        if (movedTo != null) {
            ensureReal(MailboxConstant.SERVER_ID, movedTo);
        }
        // Each mark it had
        for (String keyword : keywords.keySet()) {
            ensureReal(MailboxConstant.KEYWORD, keyword);
        }
    }

    private static void ensureReal(Pattern form, String value) {
        // The user can write anything in a token, and the ids are logged and sent to the mail server
        if (value == null || !form.matcher(value).matches()) {
            throw new IllegalArgumentException(MailUndoConstant.STATE_WRONG);
        }
    }
}
