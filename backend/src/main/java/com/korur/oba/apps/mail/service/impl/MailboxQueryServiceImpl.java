package com.korur.oba.apps.mail.service.impl;

// 1. Framework-level
import org.springframework.stereotype.Service;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.ArrayList;
import java.util.List;

// 4. Internal
import com.korur.oba.apps.mail.constant.MailboxConstant;
import com.korur.oba.apps.mail.constant.service.MailboxServiceLogConstant;
import com.korur.oba.apps.mail.dto.internal.OpenMailboxes;
import com.korur.oba.apps.mail.dto.response.MailboxCountsResponse;
import com.korur.oba.apps.mail.dto.response.MailboxMessageSummaryResponse;
import com.korur.oba.apps.mail.enums.MailboxFolder;
import com.korur.oba.apps.mail.enums.MailboxView;
import com.korur.oba.apps.mail.helper.MailboxAccessHelper;
import com.korur.oba.apps.mail.mapper.MailboxMessageMapper;
import com.korur.oba.apps.mail.service.MailboxQueryService;
import com.korur.oba.apps.mail.validator.MailboxValidator;
import com.korur.oba.connect.stalwart.client.StalwartMailClient;
import com.korur.oba.connect.stalwart.dto.StalwartAccount;
import com.korur.oba.connect.stalwart.dto.StalwartEmail;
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
    private final MailboxValidator mailboxValidator;
    private final MailboxMessageMapper mailboxMessageMapper;
    private final StalwartMailClient stalwartMailClient;
    private final LoggingService loggingService;

    @Override
    public List<MailboxMessageSummaryResponse> listMail(MailboxView view, String search) {
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, MailboxServiceLogConstant.MAILS_LISTING, view);
        // The mailboxes this user's sign-in opens
        OpenMailboxes mailboxes = mailboxAccessHelper.open();
        // A shared mailbox is shown to its members only
        mailboxValidator.ensureOpen(mailboxes, view.getMailbox());
        StalwartAccount account = mailboxes.accounts().get(view.getMailbox());
        // The folder the view shows
        StalwartMailbox folder = findFolder(stalwartMailClient.listMailboxes(mailboxes.accessToken(), account.id()),
                view.getFolder());
        // Its newest mails
        List<MailboxMessageSummaryResponse> mails = listFolder(mailboxes, account, folder, view, search);
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, MailboxServiceLogConstant.MAILS_LISTED, view, mails.size());
        return mails;
    }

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

    private List<MailboxMessageSummaryResponse> listFolder(OpenMailboxes mailboxes, StalwartAccount account,
                                                           StalwartMailbox folder, MailboxView view, String search) {
        List<MailboxMessageSummaryResponse> mails = new ArrayList<>();
        if (folder.id().isEmpty()) {
            return mails;
        }
        List<StalwartEmail> emails = stalwartMailClient.listEmails(mailboxes.accessToken(), account.id(), folder.id(),
                search, MailboxConstant.LIST_LIMIT);
        for (StalwartEmail email : emails) {
            mails.add(mailboxMessageMapper.toSummaryResponse(view.getMailbox(), account, view.getFolder(), email));
        }
        return mails;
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
