package com.korur.oba.apps.mail.mapper;

// 1. Framework-level
import org.springframework.stereotype.Component;

// 3. Java SDK
import java.util.List;
import java.util.Optional;

// 4. Internal
import com.korur.oba.apps.mail.dto.internal.MailFolders;
import com.korur.oba.apps.mail.dto.internal.SentMail;
import com.korur.oba.apps.mail.dto.response.MailboxAttachmentResponse;
import com.korur.oba.apps.mail.dto.response.MailboxChangeResponse;
import com.korur.oba.apps.mail.dto.response.MailboxCountsResponse;
import com.korur.oba.apps.mail.dto.response.MailboxDraftResponse;
import com.korur.oba.apps.mail.dto.response.MailboxSentResponse;
import com.korur.oba.apps.mail.enums.MailboxFolder;
import com.korur.oba.apps.mail.util.MailFileNameUtil;
import com.korur.oba.connect.stalwart.dto.StalwartMailbox;

/**
 * Builds the answers about a mailbox. It only copies what the mail server said and reads no entity, so its callers
 * need no transaction.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-25
 * @updated 2026-12-25
 */
@Component
public class MailboxMapper {

    /**
     * Maps the folders of a mailbox to the numbers beside the menu.
     *
     * @param folders the folders, each with its numbers
     * @return the unread mail of the inbox, and all mail of the others
     */
    public MailboxCountsResponse toCountsResponse(List<StalwartMailbox> folders) {
        // The folders by their role
        MailFolders foldersByRole = new MailFolders(folders);
        // The inbox shows what is unread, the others show everything in them
        return MailboxCountsResponse.builder()
                .inbox(findFolder(foldersByRole, MailboxFolder.INBOX).unreadEmails())
                .later(findFolder(foldersByRole, MailboxFolder.LATER).totalEmails())
                .drafts(findFolder(foldersByRole, MailboxFolder.DRAFTS).totalEmails())
                .blocked(findFolder(foldersByRole, MailboxFolder.BLOCKED).totalEmails())
                .build();
    }

    /**
     * Maps what undoes a change to the answer to that change.
     *
     * @param undoToken the token the web app sends back to undo it
     * @return the answer
     */
    public MailboxChangeResponse toChangeResponse(String undoToken) {
        return MailboxChangeResponse.builder()
                .undoToken(undoToken)
                .build();
    }

    /**
     * Maps a saved draft.
     *
     * @param draftId   the draft's id for the web app
     * @param undoToken the token that undoes the save
     * @return the answer
     */
    public MailboxDraftResponse toDraftResponse(String draftId, String undoToken) {
        return MailboxDraftResponse.builder()
                .draftId(draftId)
                .undoToken(undoToken)
                .build();
    }

    /**
     * Maps what became of a mail that was to be sent.
     *
     * @param sent      the mail and its outcome
     * @param undoToken the token that calls it back, or null when nothing can be called back
     * @return the answer
     */
    public MailboxSentResponse toSentResponse(SentMail sent, String undoToken) {
        return MailboxSentResponse.builder()
                .undoToken(undoToken)
                .outcome(sent.outcome())
                .refusedRecipients(sent.refusedRecipients())
                .build();
    }

    /**
     * Maps an uploaded file to the attachment the web app adds to a mail.
     *
     * @param fileId      the mail server's id of the file
     * @param name        its name, as the user's computer gave it
     * @param contentType its type, already checked
     * @param size        its size in bytes
     * @return the attachment
     */
    public MailboxAttachmentResponse toAttachmentResponse(String fileId, String name, String contentType, long size) {
        return MailboxAttachmentResponse.builder()
                .id(fileId)
                .name(MailFileNameUtil.clean(name))
                .contentType(contentType)
                .size(size)
                .build();
    }

    private StalwartMailbox findFolder(MailFolders folders, MailboxFolder wanted) {
        Optional<StalwartMailbox> folder = folders.find(wanted.getRole());
        // A mailbox gets some folders only once something is put in them, and until then they count nothing
        if (folder.isEmpty()) {
            return new StalwartMailbox("", wanted.getRole(), 0, 0);
        }
        return folder.get();
    }
}
