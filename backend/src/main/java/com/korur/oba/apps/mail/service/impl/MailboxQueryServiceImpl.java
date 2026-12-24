package com.korur.oba.apps.mail.service.impl;

// 1. Framework-level
import org.springframework.stereotype.Service;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.List;

// 4. Internal
import com.korur.oba.apps.mail.constant.service.MailboxServiceLogConstant;
import com.korur.oba.apps.mail.dto.internal.OpenMailboxes;
import com.korur.oba.apps.mail.dto.response.MailboxCountsResponse;
import com.korur.oba.apps.mail.enums.MailboxFolder;
import com.korur.oba.apps.mail.helper.MailboxAccessHelper;
import com.korur.oba.apps.mail.service.MailboxQueryService;
import com.korur.oba.connect.stalwart.client.StalwartMailClient;
import com.korur.oba.connect.stalwart.dto.StalwartMailbox;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;

/**
 * Implementation of reading mail.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-24
 * @updated 2026-12-24
 */
@Service
@RequiredArgsConstructor
public class MailboxQueryServiceImpl implements MailboxQueryService {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(MailboxQueryServiceImpl.class);

    private final MailboxAccessHelper mailboxAccessHelper;
    private final StalwartMailClient stalwartMailClient;
    private final LoggingService loggingService;

    @Override
    public MailboxCountsResponse countMail() {
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, MailboxServiceLogConstant.COUNTS_READING);
        // The mailboxes this user's sign-in opens
        OpenMailboxes mailboxes = mailboxAccessHelper.open();
        // The folders of their own mailbox, each with its numbers
        List<StalwartMailbox> folders = stalwartMailClient.listMailboxes(mailboxes.accessToken(),
                mailboxes.ownAccountId());
        // The inbox shows what is unread, the others show everything in them
        MailboxCountsResponse counts = MailboxCountsResponse.builder()
                .inbox(findFolder(folders, MailboxFolder.INBOX).unreadEmails())
                .later(findFolder(folders, MailboxFolder.LATER).totalEmails())
                .drafts(findFolder(folders, MailboxFolder.DRAFTS).totalEmails())
                .blocked(findFolder(folders, MailboxFolder.BLOCKED).totalEmails())
                .build();
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, MailboxServiceLogConstant.COUNTS_READ, folders.size());
        return counts;
    }

    private StalwartMailbox findFolder(List<StalwartMailbox> folders, MailboxFolder wanted) {
        for (StalwartMailbox folder : folders) {
            if (wanted.getRole().equals(folder.role())) {
                return folder;
            }
        }
        // A mailbox gets some folders only once something is put in them
        return new StalwartMailbox("", wanted.getRole(), 0, 0);
    }
}
