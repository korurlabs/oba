package com.korur.oba.apps.mail.helper;

// 1. Framework-level
import org.springframework.stereotype.Component;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

// 4. Internal
import com.korur.oba.apps.mail.constant.MailboxConstant;
import com.korur.oba.apps.mail.constant.service.MailboxCalendarServiceLogConstant;
import com.korur.oba.apps.mail.dto.internal.MailFolders;
import com.korur.oba.apps.mail.dto.internal.MailLocation;
import com.korur.oba.apps.mail.dto.internal.OpenMailboxes;
import com.korur.oba.apps.mail.enums.MailboxFolder;
import com.korur.oba.apps.mail.enums.MailboxKey;
import com.korur.oba.apps.mail.util.MailEventUtil;
import com.korur.oba.connect.stalwart.client.StalwartCalendarClient;
import com.korur.oba.connect.stalwart.client.StalwartMailClient;
import com.korur.oba.connect.stalwart.dto.StalwartCalendarEvent;
import com.korur.oba.connect.stalwart.dto.StalwartEmail;
import com.korur.oba.connect.stalwart.dto.StalwartEmailPart;
import com.korur.oba.connect.stalwart.dto.StalwartMailbox;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;

/**
 * Finds the mail an event of the calendar came with, because the user answers an invitation in its mail.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-25
 * @updated 2026-12-25
 */
@Component
@RequiredArgsConstructor
public class MailInvitationMailHelper {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(MailInvitationMailHelper.class);

    private final StalwartMailClient stalwartMailClient;
    private final StalwartCalendarClient stalwartCalendarClient;
    private final LoggingService loggingService;

    /**
     * Finds the mails in the user's own mailbox that invited them to events. The server cannot search calendar files,
     * so it looks for the title, which the programs that send invitations put in the subject, and reads the files.
     *
     * @param mailboxes the mailboxes the user's sign-in opened
     * @param events    the events they were invited to
     * @return the web app's id of the newest such mail by the uid of the event; without those that are not found
     */
    public Map<String, String> findMails(OpenMailboxes mailboxes, List<StalwartCalendarEvent> events) {
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, MailboxCalendarServiceLogConstant.INVITATION_MAILS_FINDING,
                events.size());
        // What the mails have in their subject
        Set<String> titles = selectTitles(events);
        // The newest mails with one of them
        List<StalwartEmail> emails = findEmails(mailboxes, titles);
        // Their calendar files
        Map<String, String> emailsByFile = selectFiles(emails);
        // The events those files invite to
        Map<String, String> eventsByFile = readUids(mailboxes, new ArrayList<>(emailsByFile.keySet()));
        // Only a file with the same event proves that the mail belongs to it
        Map<String, String> mailsByEvent = selectMails(mailboxes.ownAccountId(), emailsByFile, eventsByFile);
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, MailboxCalendarServiceLogConstant.INVITATION_MAILS_FOUND,
                mailsByEvent.size());
        return mailsByEvent;
    }

    private Set<String> selectTitles(List<StalwartCalendarEvent> events) {
        Set<String> titles = new LinkedHashSet<>();
        // The repeats of an event have the same one
        for (StalwartCalendarEvent event : events) {
            // Without a title there is nothing to look for
            if (event.title() != null && !event.title().isBlank()) {
                titles.add(event.title().trim());
            }
        }
        return titles;
    }

    private List<StalwartEmail> findEmails(OpenMailboxes mailboxes, Set<String> titles) {
        // Without a word to look for, every mail would be found
        if (titles.isEmpty()) {
            return List.of();
        }
        MailFolders folders = new MailFolders(stalwartMailClient.listMailboxes(mailboxes.accessToken(),
                mailboxes.ownAccountId()));
        List<String> exceptIds = new ArrayList<>();
        // A blocked mail cannot be answered and a deleted one was put away, while an older copy may still be answered
        for (MailboxFolder folder : List.of(MailboxFolder.TRASH, MailboxFolder.BLOCKED)) {
            Optional<StalwartMailbox> found = folders.find(folder.getRole());
            // A mailbox without the folder has nothing to leave out
            if (found.isPresent()) {
                exceptIds.add(found.get().id());
            }
        }
        return stalwartMailClient.findEmailsBySubject(mailboxes.accessToken(), mailboxes.ownAccountId(), titles,
                exceptIds, MailboxConstant.INVITATION_MAIL_LIMIT);
    }

    private Map<String, String> selectFiles(List<StalwartEmail> emails) {
        Map<String, String> emailsByFile = new LinkedHashMap<>();
        // The newest mail comes first
        for (StalwartEmail email : emails) {
            Optional<StalwartEmailPart> file = MailEventUtil.findCalendarFile(email);
            // The same file in two mails has one id, and the newest mail keeps it
            if (file.isPresent()) {
                emailsByFile.putIfAbsent(file.get().blobId(), email.id());
            }
        }
        return emailsByFile;
    }

    private Map<String, String> readUids(OpenMailboxes mailboxes, List<String> files) {
        // Mails that only have the same words need no second request
        if (files.isEmpty()) {
            return Map.of();
        }
        return stalwartCalendarClient.readInvitedEvents(mailboxes.accessToken(), mailboxes.ownAccountId(), files);
    }

    private Map<String, String> selectMails(String accountId, Map<String, String> emailsByFile,
                                            Map<String, String> eventsByFile) {
        Map<String, String> mailsByEvent = new HashMap<>();
        // From the newest mail on
        for (Map.Entry<String, String> file : emailsByFile.entrySet()) {
            String uid = eventsByFile.get(file.getKey());
            // An invitation that was sent again is answered in its newest mail
            if (uid != null) {
                mailsByEvent.putIfAbsent(uid, new MailLocation(MailboxKey.OWN, accountId, file.getValue()).toMailId());
            }
        }
        return mailsByEvent;
    }
}
