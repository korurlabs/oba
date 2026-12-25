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
 * @since 2026-12-25
 * @updated 2026-12-25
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
        // By its role, which stays the same whatever language the name of the folder is in
        return selectByRole(role);
    }

    /**
     * Finds a folder that has no role, which the user or another mail program made.
     *
     * @param folderId the folder
     * @return the folder, or empty when it is not there or has a role
     */
    public Optional<StalwartMailbox> findWithoutRole(String folderId) {
        // Only such a folder may be given a role, any other one is already in use for something
        return selectWithoutRole(folderId);
    }

    /**
     * Finds the folder the Mail app shows a mail in.
     *
     * @param email the mail
     * @return the folder; the archive for a mail in a folder the user made elsewhere, and empty for a deleted mail
     */
    public Optional<MailboxFolder> findFolderOf(StalwartEmail email) {
        // The first of the menu that has it
        return selectShownFolder(email);
    }

    /**
     * Tells whether a mail is in the folder with a role.
     *
     * @param role  the JMAP role
     * @param email the mail
     * @return whether the mailbox has that folder and the mail is in it
     */
    public boolean isIn(String role, StalwartEmail email) {
        // The mailbox may not have such a folder yet
        Optional<StalwartMailbox> folder = selectByRole(role);
        // Without the folder no mail is in it
        return contains(folder, email);
    }

    private boolean contains(Optional<StalwartMailbox> folder, StalwartEmail email) {
        // A mail names every folder it is in
        return folder.isPresent() && email.mailboxIds().containsKey(folder.get().id());
    }

    private Optional<StalwartMailbox> selectByRole(String role) {
        // In the order of the mail server
        for (StalwartMailbox folder : folders) {
            // The first one with the role is the one the server uses itself
            if (role.equals(folder.role())) {
                return Optional.of(folder);
            }
        }
        return Optional.empty();
    }

    private Optional<StalwartMailbox> selectWithoutRole(String folderId) {
        // Among all folders of the mailbox
        for (StalwartMailbox folder : folders) {
            // Without an id there is no folder to look for
            if (folder.id().equals(folderId) && folder.role() == null) {
                return Optional.of(folder);
            }
        }
        return Optional.empty();
    }

    private Optional<MailboxFolder> selectShownFolder(StalwartEmail email) {
        // The folders the Mail app has, in the order of its menu
        for (MailboxFolder folder : MailboxFolder.values()) {
            // A mail can be in several folders, and is shown in the first of them
            if (isIn(folder.getRole(), email)) {
                return Optional.of(folder);
            }
        }
        // The bin is not shown, so to the user the mail is gone
        if (isIn(MailboxConstant.ROLE_TRASH, email)) {
            return Optional.empty();
        }
        return Optional.of(MailboxFolder.ARCHIVE);
    }
}
