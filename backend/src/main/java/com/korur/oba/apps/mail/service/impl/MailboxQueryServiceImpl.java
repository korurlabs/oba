package com.korur.oba.apps.mail.service.impl;

// 1. Framework-level
import org.springframework.stereotype.Service;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.ArrayList;
import java.util.List;

// 4. Internal
import com.korur.oba.apps.mail.constant.service.MailboxServiceLogConstant;
import com.korur.oba.apps.mail.dto.internal.MailLocation;
import com.korur.oba.apps.mail.dto.internal.OpenMailboxes;
import com.korur.oba.apps.mail.dto.response.MailboxCountsResponse;
import com.korur.oba.apps.mail.dto.response.MailboxMessagePageResponse;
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
import com.korur.oba.connect.stalwart.exception.ExceptionDomainStalwartError;
import com.korur.oba.dojo.exception.internal.business.NotFoundException;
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
    public MailboxMessagePageResponse listMail(MailboxView view, String search, String before, int limit) {
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, MailboxServiceLogConstant.MAILS_LISTING, view);
        // The mailboxes this user's sign-in opens
        OpenMailboxes mailboxes = mailboxAccessHelper.open();
        // A shared mailbox is shown to its members only
        mailboxValidator.ensureOpen(mailboxes, view.getMailbox());
        // The mail server's name for that mailbox
        StalwartAccount account = mailboxes.accounts().get(view.getMailbox());
        // The folder the view shows
        StalwartMailbox folder = findFolder(stalwartMailClient.listMailboxes(mailboxes.accessToken(), account.id()),
                view.getFolder());
        // One mail more than the page holds tells whether there are older ones
        List<StalwartEmail> emails = listFolder(mailboxes, account, folder, search, readPageStart(view, before),
                Math.addExact(limit, 1));
        MailboxMessagePageResponse page = toPage(emails, account, view, limit);
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, MailboxServiceLogConstant.MAILS_LISTED, view,
                page.items().size());
        return page;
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

    private String readPageStart(MailboxView view, String before) {
        if (before == null) {
            return null;
        }
        String prefix = view.getMailbox().getValue() + MailLocation.SEPARATOR;
        if (!before.startsWith(prefix)) {
            loggingService.info(LOG_PREFIX, LogLayer.SERVICE, MailboxServiceLogConstant.PAGE_START_ELSEWHERE, before,
                    view);
            throw new NotFoundException(ExceptionDomainStalwartError.NOT_PAGE_START_FOUND);
        }
        return before.substring(prefix.length());
    }

    private List<StalwartEmail> listFolder(OpenMailboxes mailboxes, StalwartAccount account, StalwartMailbox folder,
                                           String search, String olderThanId, int limit) {
        if (folder.id().isEmpty()) {
            return List.of();
        }
        return stalwartMailClient.listEmails(mailboxes.accessToken(), account.id(), folder.id(), search, olderThanId,
                limit);
    }

    private MailboxMessagePageResponse toPage(List<StalwartEmail> emails, StalwartAccount account, MailboxView view,
                                              int limit) {
        List<MailboxMessageSummaryResponse> mails = new ArrayList<>();
        for (StalwartEmail email : emails.subList(0, Math.min(limit, emails.size()))) {
            mails.add(mailboxMessageMapper.toSummaryResponse(view.getMailbox(), account, view.getFolder(), email));
        }
        return new MailboxMessagePageResponse(mails, emails.size() > limit);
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
