package com.korur.oba.apps.mail.helper;

// 1. Framework-level
import org.springframework.stereotype.Component;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

// 4. Internal
import com.korur.oba.apps.mail.constant.MailboxConstant;
import com.korur.oba.apps.mail.constant.MailboxExceptionLogConstant;
import com.korur.oba.apps.mail.dto.internal.FoundMail;
import com.korur.oba.apps.mail.dto.internal.MailFolders;
import com.korur.oba.apps.mail.dto.internal.MailLocation;
import com.korur.oba.apps.mail.dto.internal.MailRestore;
import com.korur.oba.apps.mail.dto.internal.OpenMailboxes;
import com.korur.oba.apps.mail.enums.MailboxFolder;
import com.korur.oba.apps.mail.exception.ExceptionDomainMailError;
import com.korur.oba.connect.stalwart.client.StalwartMailClient;
import com.korur.oba.connect.stalwart.client.StalwartMailWriteClient;
import com.korur.oba.connect.stalwart.dto.StalwartEmail;
import com.korur.oba.connect.stalwart.dto.StalwartMailbox;
import com.korur.oba.dojo.exception.internal.business.NotFoundException;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;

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
    private static final String PATCH_FOLDERS = "mailboxIds";
    private static final String PATCH_KEYWORD = "keywords/";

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
        // The folder to put it in
        String folderId = findOrCreateFolder(mailboxes, mail.location().accountId(), mail.folders(), role);
        // Whether it was blocked has to be known in the trash only
        boolean isMarked = mail.email().hasKeyword(MailboxConstant.KEYWORD_BLOCKED)
                || (mail.folder() == MailboxFolder.TRASH && mail.isBlocked());
        boolean isToBeMarked = MailboxFolder.TRASH.getRole().equals(role) && mail.isBlocked();
        Map<String, Boolean> marks = new HashMap<>();
        Map<String, Boolean> earlierMarks = new HashMap<>();
        if (isMarked || isToBeMarked) {
            marks.put(MailboxConstant.KEYWORD_BLOCKED, isToBeMarked);
            earlierMarks.put(MailboxConstant.KEYWORD_BLOCKED, isMarked);
        }
        // It leaves every folder it was in
        update(mailboxes, mail.location(), toPatch(List.of(folderId), marks));
        return new MailRestore(mail.location().toMailId(), List.copyOf(mail.email().mailboxIds().keySet()), folderId,
                earlierMarks);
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
        // What each mark was
        Map<String, Boolean> earlier = new HashMap<>();
        for (String keyword : keywords.keySet()) {
            earlier.put(keyword, mail.email().hasKeyword(keyword));
        }
        update(mailboxes, mail.location(), toPatch(List.of(), keywords));
        return new MailRestore(mail.location().toMailId(), List.of(), null, earlier);
    }

    /**
     * Finds the folder with a role, and creates it when the mailbox has none yet.
     *
     * @param mailboxes the mailboxes the user's sign-in opened
     * @param accountId the mailbox
     * @param folders   its folders
     * @param role      the JMAP role
     * @return the folder's id
     */
    public String findOrCreateFolder(OpenMailboxes mailboxes, String accountId, MailFolders folders, String role) {
        // Most folders are there from the start
        Optional<StalwartMailbox> folder = folders.find(role);
        if (folder.isPresent()) {
            return folder.get().id();
        }
        return stalwartMailWriteClient.createFolder(mailboxes.accessToken(), accountId, role,
                MailboxConstant.NEW_FOLDER_NAMES.getOrDefault(role, role));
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
        String trashId = findOrCreateFolder(mailboxes, location.accountId(), folders, MailboxFolder.TRASH.getRole());
        update(mailboxes, location, Map.of(PATCH_FOLDERS, Map.of(trashId, true)));
    }

    /**
     * Puts a mail back as it was before a change.
     *
     * @param mailboxes the mailboxes the user's sign-in opened
     * @param restore   what it was
     * @throws NotFoundException NOT_CHANGE_FOUND when the mail is gone or was moved again since
     */
    public void restore(OpenMailboxes mailboxes, MailRestore restore) {
        // The mail, also when the change deleted it
        MailLocation location = mailLocator.locate(mailboxes, restore.mailId());
        // A mail that somebody moved on since stays where it is
        ensureStillThere(mailboxes, location, restore);
        update(mailboxes, location, toPatch(restore.folderIds(), restore.keywords()));
    }

    private Map<String, Object> toPatch(List<String> folderIds, Map<String, Boolean> keywords) {
        Map<String, Object> patch = new HashMap<>();
        Map<String, Boolean> folders = new HashMap<>();
        for (String folderId : folderIds) {
            folders.put(folderId, true);
        }
        if (!folders.isEmpty()) {
            patch.put(PATCH_FOLDERS, folders);
        }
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
        if (!isFound) {
            loggingService.info(LOG_PREFIX, LogLayer.HELPER, MailboxExceptionLogConstant.MAIL_NOT_FOUND,
                    location.toMailId());
            throw new NotFoundException(ExceptionDomainMailError.NOT_MAIL_FOUND);
        }
    }

    private void ensureStillThere(OpenMailboxes mailboxes, MailLocation location, MailRestore restore) {
        Optional<StalwartEmail> email = stalwartMailClient.findEmail(mailboxes.accessToken(), location.accountId(),
                location.emailId());
        // One that is back already is fine: the undo may be sent again when it got stuck halfway
        boolean isMovedOn = email.isPresent() && restore.movedTo() != null
                && !email.get().mailboxIds().containsKey(restore.movedTo())
                && !email.get().mailboxIds().keySet().equals(Set.copyOf(restore.folderIds()));
        if (email.isEmpty() || isMovedOn) {
            loggingService.info(LOG_PREFIX, LogLayer.HELPER, MailboxExceptionLogConstant.CHANGE_NOT_FOUND,
                    location.toMailId());
            throw new NotFoundException(ExceptionDomainMailError.NOT_CHANGE_FOUND);
        }
    }
}
