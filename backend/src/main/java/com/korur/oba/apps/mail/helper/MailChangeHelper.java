package com.korur.oba.apps.mail.helper;

// 1. Framework-level
import org.springframework.stereotype.Component;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

// 4. Internal
import com.korur.oba.apps.mail.constant.MailboxConstant;
import com.korur.oba.apps.mail.constant.service.MailboxServiceLogConstant;
import com.korur.oba.apps.mail.dto.internal.FoundMail;
import com.korur.oba.apps.mail.dto.internal.MailFolders;
import com.korur.oba.apps.mail.dto.internal.MailLocation;
import com.korur.oba.apps.mail.dto.internal.MailRestore;
import com.korur.oba.apps.mail.dto.internal.OpenMailboxes;
import com.korur.oba.apps.mail.validator.MailboxValidator;
import com.korur.oba.connect.stalwart.client.StalwartMailClient;
import com.korur.oba.connect.stalwart.client.StalwartMailWriteClient;
import com.korur.oba.connect.stalwart.dto.StalwartEmail;
import com.korur.oba.connect.stalwart.dto.StalwartMailbox;
import com.korur.oba.connect.stalwart.dto.StalwartNewFolder;
import com.korur.oba.dojo.exception.internal.business.NotFoundException;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;

import static com.korur.oba.connect.stalwart.constant.StalwartJmapConstant.*;

/**
 * Moves and marks mails, and puts them back. Each change answers with what puts it back.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-24
 * @updated 2026-12-24
 */
@Component
@RequiredArgsConstructor
public class MailChangeHelper {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(MailChangeHelper.class);
    private static final String PATCH_KEYWORD = "keywords/";

    private final MailboxValidator mailboxValidator;
    private final StalwartMailClient stalwartMailClient;
    private final StalwartMailWriteClient stalwartMailWriteClient;
    private final MailLocator mailLocator;
    private final LoggingService loggingService;

    /**
     * Moves a mail to the folder with a role, which is created when the mailbox has none yet. A blocked mail is marked
     * on its way to the trash, in the same change, and loses the mark when it leaves.
     *
     * @param mailboxes the mailboxes the user's sign-in opened
     * @param mail      the mail
     * @param role      the JMAP role of the folder
     * @return what puts the mail back
     * @throws NotFoundException NOT_MAIL_FOUND when the mail is gone
     */
    public MailRestore move(OpenMailboxes mailboxes, FoundMail mail, String role) {
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, MailboxServiceLogConstant.MAIL_CHANGING, mail);
        // The folder to put it in
        String folderId = selectOrCreateFolder(mailboxes, mail.location().accountId(), mail.folders(), role);
        // The trash holds mail from every folder, so there a mark says that it was blocked
        Map<String, Boolean> marks = selectBlockMark(mail, role);
        // What the mark was, before it changes
        Map<String, Boolean> earlier = selectMarks(mail.email(), marks.keySet());
        // It leaves every folder it was in
        update(mailboxes, mail.location(), toPatch(List.of(folderId), marks));
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, MailboxServiceLogConstant.MAIL_CHANGED, mail);
        return new MailRestore(mail.location().toMailId(), List.copyOf(mail.email().mailboxIds().keySet()), folderId,
                earlier);
    }

    /**
     * Sets or takes away marks of a mail.
     *
     * @param mailboxes the mailboxes the user's sign-in opened
     * @param mail      the mail
     * @param keywords  the marks, each with whether to set it
     * @return what puts the marks back
     * @throws NotFoundException NOT_MAIL_FOUND when the mail is gone
     */
    public MailRestore mark(OpenMailboxes mailboxes, FoundMail mail, Map<String, Boolean> keywords) {
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, MailboxServiceLogConstant.MAIL_CHANGING, mail);
        // What each mark was, before it changes
        Map<String, Boolean> earlier = selectMarks(mail.email(), keywords.keySet());
        // Only the marks change, the mail stays in its folder
        update(mailboxes, mail.location(), toPatch(List.of(), keywords));
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, MailboxServiceLogConstant.MAIL_CHANGED, mail);
        return new MailRestore(mail.location().toMailId(), List.of(), null, earlier);
    }

    /**
     * Finds the folder with a role, and creates it when the mailbox has none yet. A folder that already has the name
     * is given the role instead.
     *
     * @param mailboxes the mailboxes the user's sign-in opened
     * @param accountId the mailbox
     * @param folders   its folders
     * @param role      the JMAP role
     * @return the folder's id
     */
    public String findOrCreateFolder(OpenMailboxes mailboxes, String accountId, MailFolders folders, String role) {
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, MailboxServiceLogConstant.FOLDER_FINDING, role, accountId);
        // Most folders are there from the start, the others come with the first mail put in them
        String folderId = selectOrCreateFolder(mailboxes, accountId, folders, role);
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, MailboxServiceLogConstant.FOLDER_FOUND, role, accountId);
        return folderId;
    }

    /**
     * Puts a mail in the trash that nobody needs to get back.
     *
     * @param mailboxes the mailboxes the user's sign-in opened
     * @param location  the mail
     * @param folders   the folders of its mailbox
     * @throws NotFoundException NOT_MAIL_FOUND when the mail is gone
     */
    public void discard(OpenMailboxes mailboxes, MailLocation location, MailFolders folders) {
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, MailboxServiceLogConstant.MAIL_CHANGING, location);
        // The mail server empties the trash by itself after a while
        String trashId = selectOrCreateFolder(mailboxes, location.accountId(), folders, MailboxConstant.ROLE_TRASH);
        // It leaves every folder it was in
        update(mailboxes, location, Map.of(FIELD_MAILBOX_IDS, Map.of(trashId, true)));
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, MailboxServiceLogConstant.MAIL_CHANGED, location);
    }

    /**
     * Makes sure that a mail can still be put back, without changing anything.
     *
     * @param mailboxes the mailboxes the user's sign-in opened
     * @param restore   what it was
     * @throws NotFoundException NOT_CHANGE_FOUND when the mail is gone or was moved again since
     */
    public void ensureRestorable(OpenMailboxes mailboxes, MailRestore restore) {
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, MailboxServiceLogConstant.MAIL_CHECKING,
                restore.mailId());
        // The mail, also when the change deleted it
        MailLocation location = mailLocator.locate(mailboxes, restore.mailId());
        // Where it is now
        Optional<StalwartEmail> email = stalwartMailClient.findEmail(mailboxes.accessToken(), location.accountId(),
                location.emailId());
        // A mail that somebody moved on since stays where it is
        mailboxValidator.ensureStillThere(email, restore);
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, MailboxServiceLogConstant.MAIL_CHECKED, restore.mailId());
    }

    /**
     * Puts a mail back as it was before a change.
     *
     * @param mailboxes the mailboxes the user's sign-in opened
     * @param restore   what it was
     * @throws NotFoundException NOT_CHANGE_FOUND when the mail or its earlier folder is gone, or when the mail was
     *                           moved again since
     */
    public void restore(OpenMailboxes mailboxes, MailRestore restore) {
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, MailboxServiceLogConstant.MAIL_RESTORING,
                restore.mailId());
        // The mail, also when the change deleted it
        MailLocation location = mailLocator.locate(mailboxes, restore.mailId());
        // What it is now, which may differ from what the change left
        Optional<StalwartEmail> email = stalwartMailClient.findEmail(mailboxes.accessToken(), location.accountId(),
                location.emailId());
        // A mail that somebody moved on since stays where it is
        mailboxValidator.ensureStillThere(email, restore);
        // Its folders and marks come back in one change
        boolean isRestored = stalwartMailWriteClient.updateEmail(mailboxes.accessToken(), location.accountId(),
                location.emailId(), toPatch(restore.folderIds(), restore.keywords()));
        // Its earlier folder may have been deleted since
        mailboxValidator.ensureRestored(isRestored, restore);
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, MailboxServiceLogConstant.MAIL_RESTORED,
                restore.mailId());
    }

    private Map<String, Boolean> selectBlockMark(FoundMail mail, String role) {
        // Deleting it must not make it safe to open
        if (MailboxConstant.ROLE_TRASH.equals(role) && mail.isBlocked()) {
            return Map.of(MailboxConstant.KEYWORD_BLOCKED, true);
        }
        // Outside the trash the folder says it, so an old mark would only mislead
        if (mail.email().hasKeyword(MailboxConstant.KEYWORD_BLOCKED)) {
            return Map.of(MailboxConstant.KEYWORD_BLOCKED, false);
        }
        return Map.of();
    }

    private Map<String, Boolean> selectMarks(StalwartEmail email, Set<String> keywords) {
        Map<String, Boolean> marks = new HashMap<>();
        // A mark the mail does not have is remembered too, so putting it back takes the mark away
        for (String keyword : keywords) {
            marks.put(keyword, email.hasKeyword(keyword));
        }
        return marks;
    }

    private String selectOrCreateFolder(OpenMailboxes mailboxes, String accountId, MailFolders folders, String role) {
        Optional<StalwartMailbox> folder = folders.find(role);
        // A second folder with the same role would hide the mails of the first
        if (folder.isPresent()) {
            return folder.get().id();
        }
        StalwartNewFolder newFolder = stalwartMailWriteClient.createFolder(mailboxes.accessToken(), accountId, role,
                MailboxConstant.NEW_FOLDER_NAMES.getOrDefault(role, role));
        // The usual answer: the server made it
        if (newFolder.folderId() != null) {
            return newFolder.folderId();
        }
        // Two mails archived at the same moment both ask for the folder, and the slower request finds it here
        MailFolders foldersNow = new MailFolders(stalwartMailClient.listMailboxes(mailboxes.accessToken(), accountId));
        Optional<StalwartMailbox> folderNow = foldersNow.find(role);
        // It has the role, so the other request made it
        if (folderNow.isPresent()) {
            return folderNow.get().id();
        }
        // Otherwise the user has a folder of that name, which is what the role is for
        StalwartMailbox sameName = mailboxValidator.ensureFolder(
                foldersNow.findWithoutRole(newFolder.sameNameId()), role);
        stalwartMailWriteClient.assignRole(mailboxes.accessToken(), accountId, sameName.id(), role);
        return sameName.id();
    }

    private Map<String, Object> toPatch(List<String> folderIds, Map<String, Boolean> keywords) {
        Map<String, Object> patch = new HashMap<>();
        Map<String, Boolean> folders = new HashMap<>();
        // JMAP takes the folders as a set, written as an object of true values
        for (String folderId : folderIds) {
            folders.put(folderId, true);
        }
        // An empty set would leave the mail in no folder, so without one the folders are not named at all
        if (!folders.isEmpty()) {
            patch.put(FIELD_MAILBOX_IDS, folders);
        }
        // Each mark by itself, so the ones that are not named stay as they are
        for (Map.Entry<String, Boolean> keyword : keywords.entrySet()) {
            // JMAP takes a mark away with null
            if (Boolean.TRUE.equals(keyword.getValue())) {
                patch.put(PATCH_KEYWORD + keyword.getKey(), true);
            } else {
                patch.put(PATCH_KEYWORD + keyword.getKey(), null);
            }
        }
        return patch;
    }

    private void update(OpenMailboxes mailboxes, MailLocation location, Map<String, Object> patch) {
        boolean isFound = stalwartMailWriteClient.updateEmail(mailboxes.accessToken(), location.accountId(),
                location.emailId(), patch);
        // Another program may have destroyed it meanwhile, which must not look like a success
        mailboxValidator.ensureChanged(isFound, location);
    }
}
