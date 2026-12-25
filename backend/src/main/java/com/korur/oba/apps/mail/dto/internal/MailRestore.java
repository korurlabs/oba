package com.korur.oba.apps.mail.dto.internal;

// 3. Java SDK
import java.util.List;
import java.util.Map;

// 4. Internal
import com.korur.oba.apps.mail.constant.MailUndoConstant;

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
        // The copy refuses an empty place in the list, which only a forged token has
        folderIds = List.copyOf(folderIds);
    }
}
