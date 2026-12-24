package com.korur.oba.apps.mail.dto.internal;

// 3. Java SDK
import java.util.List;
import java.util.Optional;

// 4. Internal
import com.korur.oba.apps.mail.constant.MailboxConstant;
import com.korur.oba.apps.mail.enums.MailboxFolder;
import com.korur.oba.connect.stalwart.dto.StalwartEmail;
import com.korur.oba.connect.stalwart.dto.StalwartMailbox;

/**
 * The folders of one mailbox, found by their role on the mail server.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-24
 * @updated 2026-12-24
 * @param folders every folder of the mailbox
 */
public record MailFolders(List<StalwartMailbox> folders) {

    /**
     * Finds the folder with a role.
     *
     * @param role the JMAP role
     * @return the folder, or empty while the mailbox has none
     */
    public Optional<StalwartMailbox> find(String role) {
        for (StalwartMailbox folder : folders) {
            if (role.equals(folder.role())) {
                return Optional.of(folder);
            }
        }
        return Optional.empty();
    }

    /**
     * Finds the folder the Mail app shows a mail in.
     *
     * @param email the mail
     * @return the folder; the archive for a mail in a folder the user made elsewhere, and empty for a deleted mail
     */
    public Optional<MailboxFolder> findFolderOf(StalwartEmail email) {
        for (MailboxFolder folder : MailboxFolder.values()) {
            Optional<StalwartMailbox> mailbox = find(folder.getRole());
            if (mailbox.isPresent() && email.mailboxIds().containsKey(mailbox.get().id())) {
                return Optional.of(folder);
            }
        }
        Optional<StalwartMailbox> trash = find(MailboxConstant.ROLE_TRASH);
        if (trash.isPresent() && email.mailboxIds().containsKey(trash.get().id())) {
            return Optional.empty();
        }
        return Optional.of(MailboxFolder.ARCHIVE);
    }
}
