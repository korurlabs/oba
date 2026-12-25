package com.korur.oba.apps.mail.mapper;

// 1. Framework-level
import org.springframework.stereotype.Component;

// 3. Java SDK
import java.util.List;

// 4. Internal
import com.korur.oba.apps.mail.dto.response.MailboxChangeResponse;
import com.korur.oba.apps.mail.dto.response.MailboxCountsResponse;
import com.korur.oba.apps.mail.enums.MailboxFolder;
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
        // The inbox shows what is unread, the others show everything in them
        return MailboxCountsResponse.builder()
                .inbox(findFolder(folders, MailboxFolder.INBOX).unreadEmails())
                .later(findFolder(folders, MailboxFolder.LATER).totalEmails())
                .drafts(findFolder(folders, MailboxFolder.DRAFTS).totalEmails())
                .blocked(findFolder(folders, MailboxFolder.BLOCKED).totalEmails())
                .build();
    }

    /**
     * Maps what undoes a change to the answer to that change.
     *
     * @param undoToken the token the web app sends back to undo it
     * @return the answer
     */
    public MailboxChangeResponse toChangeResponse(String undoToken) {
        return new MailboxChangeResponse(undoToken);
    }

    private StalwartMailbox findFolder(List<StalwartMailbox> folders, MailboxFolder wanted) {
        // The mail server names a folder by its role, whatever language its name is in
        for (StalwartMailbox folder : folders) {
            // The first one with the role is the one the server uses itself
            if (wanted.getRole().equals(folder.role())) {
                return folder;
            }
        }
        // A mailbox gets some folders only once something is put in them
        return new StalwartMailbox("", wanted.getRole(), 0, 0);
    }
}
