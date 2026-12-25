package com.korur.oba.apps.mail.service.impl;

// 1. Framework-level
import org.springframework.stereotype.Service;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.io.InputStream;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;

// 4. Internal
import com.korur.oba.apps.mail.constant.MailboxConstant;
import com.korur.oba.apps.mail.constant.MailboxExceptionLogConstant;
import com.korur.oba.apps.mail.constant.service.MailboxServiceLogConstant;
import com.korur.oba.apps.mail.dto.internal.FoundMail;
import com.korur.oba.apps.mail.dto.internal.MailContent;
import com.korur.oba.apps.mail.dto.internal.MailDriveUpload;
import com.korur.oba.apps.mail.dto.internal.MailFile;
import com.korur.oba.apps.mail.dto.internal.MailFolders;
import com.korur.oba.apps.mail.dto.internal.MailInvitation;
import com.korur.oba.apps.mail.dto.internal.MailLocation;
import com.korur.oba.apps.mail.dto.internal.OpenMailboxes;
import com.korur.oba.apps.mail.dto.response.MailboxCountsResponse;
import com.korur.oba.apps.mail.dto.response.MailboxInvitationResponse;
import com.korur.oba.apps.mail.dto.response.MailboxMessagePageResponse;
import com.korur.oba.apps.mail.dto.response.MailboxMessageResponse;
import com.korur.oba.apps.mail.dto.response.MailboxMessageSummaryResponse;
import com.korur.oba.apps.mail.enums.MailboxFolder;
import com.korur.oba.apps.mail.enums.MailboxView;
import com.korur.oba.apps.mail.exception.ExceptionDomainMailError;
import com.korur.oba.apps.mail.helper.MailContentReader;
import com.korur.oba.apps.mail.helper.MailFileListHelper;
import com.korur.oba.apps.mail.helper.MailFileNameHelper;
import com.korur.oba.apps.mail.helper.MailInvitationHelper;
import com.korur.oba.apps.mail.helper.MailLocator;
import com.korur.oba.apps.mail.helper.MailboxAccessHelper;
import com.korur.oba.apps.mail.mapper.MailboxMessageMapper;
import com.korur.oba.apps.mail.service.MailboxQueryService;
import com.korur.oba.apps.mail.validator.MailboxValidator;
import com.korur.oba.connect.stalwart.client.StalwartFileClient;
import com.korur.oba.connect.stalwart.client.StalwartMailClient;
import com.korur.oba.connect.stalwart.dto.StalwartAccount;
import com.korur.oba.connect.stalwart.dto.StalwartCalendarEvent;
import com.korur.oba.connect.stalwart.dto.StalwartEmail;
import com.korur.oba.connect.stalwart.dto.StalwartEmailFilter;
import com.korur.oba.connect.stalwart.dto.StalwartEmailPart;
import com.korur.oba.connect.stalwart.dto.StalwartEmailText;
import com.korur.oba.connect.stalwart.dto.StalwartMailbox;
import com.korur.oba.connect.stalwart.exception.ExceptionDomainStalwartError;
import com.korur.oba.dojo.exception.internal.business.NotFoundException;
import com.korur.oba.dojo.exception.internal.infrastructure.ApplicationException;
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
    private final MailLocator mailLocator;
    private final MailContentReader mailContentReader;
    private final MailInvitationHelper mailInvitationHelper;
    private final MailboxValidator mailboxValidator;
    private final MailboxMessageMapper mailboxMessageMapper;
    private final StalwartMailClient stalwartMailClient;
    private final StalwartFileClient stalwartFileClient;
    private final LoggingService loggingService;

    @Override
    public MailboxMessagePageResponse listMail(MailboxView view, String search, boolean unreadOnly, String before,
                                               int limit) {
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, MailboxServiceLogConstant.MAILS_LISTING, view);
        // The mailboxes this user's sign-in opens
        OpenMailboxes mailboxes = mailboxAccessHelper.open();
        // A shared mailbox is shown to its members only
        mailboxValidator.ensureOpen(mailboxes, view.getMailbox());
        StalwartAccount account = mailboxes.accounts().get(view.getMailbox());
        // The folder the view shows
        StalwartMailbox folder = findFolder(stalwartMailClient.listMailboxes(mailboxes.accessToken(), account.id()),
                view.getFolder());
        // Every saved draft puts the one before it in the bin, and those would hide what the user deleted
        StalwartEmailFilter filter = new StalwartEmailFilter(folder.id(), search, unreadOnly,
                view == MailboxView.TRASH);
        // One mail more than the page holds tells whether there are older ones
        List<StalwartEmail> emails = listFolder(mailboxes, account, filter, readPageStart(view, before),
                Math.addExact(limit, 1));
        MailboxMessagePageResponse page = toPage(emails, account, view, limit);
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, MailboxServiceLogConstant.MAILS_LISTED, view,
                page.items().size());
        return page;
    }

    @Override
    public MailboxMessageResponse getMail(String mailId, boolean showRemoteImages, ZoneId timeZone) {
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, MailboxServiceLogConstant.MAIL_READING, mailId);
        // The mailboxes this user's sign-in opens
        OpenMailboxes mailboxes = mailboxAccessHelper.open();
        // The mail, in one of them
        FoundMail mail = mailLocator.find(mailboxes, mailId);
        // Its text, and its HTML without anything that could harm the reader
        MailContent content = readContent(mailboxes, mail, showRemoteImages);
        MailboxMessageResponse response = mailboxMessageMapper.toMessageResponse(mail, mailboxes, content,
                readInvitation(mailboxes, mail, timeZone));
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, MailboxServiceLogConstant.MAIL_READ, mailId,
                response.attachments().size());
        return response;
    }

    @Override
    public MailFile openAttachment(String mailId, String attachmentId) {
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, MailboxServiceLogConstant.FILE_OPENING, mailId);
        // The mail the file belongs to, among the user's own
        OpenMailboxes mailboxes = mailboxAccessHelper.open();
        FoundMail mail = mailLocator.find(mailboxes, mailId);
        mailboxValidator.ensureFilesOpen(mail);
        // Only a file of that mail is opened, so the id cannot reach another one
        StalwartEmailPart file = findAttachment(mail, attachmentId);
        // A file over the limit is refused before a byte of it is fetched
        mailboxValidator.ensureFileSize(file.size());
        InputStream content = stalwartFileClient.openFile(mailboxes.accessToken(), mail.location().accountId(),
                file.blobId());
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, MailboxServiceLogConstant.FILE_OPENED, mailId,
                file.size());
        return new MailFile(MailFileNameHelper.clean(file.name()), file.size(), content);
    }

    @Override
    public MailDriveUpload describeAttachment(String mailId, String attachmentId) {
        // The file, among those of a mail of the user's own
        FoundMail mail = mailLocator.find(mailboxAccessHelper.open(), mailId);
        mailboxValidator.ensureFilesOpen(mail);
        StalwartEmailPart file = findAttachment(mail, attachmentId);
        mailboxValidator.ensureFileSize(file.size());
        return new MailDriveUpload(this, mailId, attachmentId, MailFileNameHelper.clean(file.name()), file.size());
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

    private MailboxInvitationResponse readInvitation(OpenMailboxes mailboxes, FoundMail mail, ZoneId timeZone) {
        try {
            Optional<MailInvitation> invitation = mailInvitationHelper.find(mailboxes, mail);
            if (invitation.isEmpty()) {
                return null;
            }
            StalwartCalendarEvent event = invitation.get().event();
            return mailboxMessageMapper.toInvitationResponse(event,
                    mailInvitationHelper.isFree(mailboxes, event, timeZone));
        } catch (ApplicationException exception) {
            // rule-10-no-op -- reason: a broken invitation must not keep the user from reading the mail it came in
            loggingService.error(LOG_PREFIX, LogLayer.SERVICE, MailboxExceptionLogConstant.INVITATION_UNREADABLE, mail);
            return null;
        }
    }

    private MailContent readContent(OpenMailboxes mailboxes, FoundMail mail, boolean showRemoteImages) {
        Map<String, StalwartEmailText> texts = Map.of();
        if (mailContentReader.isReadable(mail.email())) {
            texts = stalwartMailClient.readTexts(mailboxes.accessToken(), mail.location().accountId(),
                    mail.location().emailId(), MailboxConstant.TEXT_MAX_BYTES);
        }
        MailContent content = mailContentReader.read(mail.email(), texts, showRemoteImages);
        if (mail.isBlocked()) {
            return content.toTextOnly();
        }
        return content;
    }

    private StalwartEmailPart findAttachment(FoundMail mail, String attachmentId) {
        for (StalwartEmailPart attachment : MailFileListHelper.list(mail.email())) {
            if (attachmentId.equals(attachment.blobId())) {
                return attachment;
            }
        }
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, MailboxExceptionLogConstant.ATTACHMENT_NOT_FOUND, mail);
        throw new NotFoundException(ExceptionDomainMailError.NOT_ATTACHMENT_FOUND);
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

    private List<StalwartEmail> listFolder(OpenMailboxes mailboxes, StalwartAccount account,
                                           StalwartEmailFilter filter, String olderThanId, int limit) {
        if (filter.mailboxId().isEmpty()) {
            return List.of();
        }
        return stalwartMailClient.listEmails(mailboxes.accessToken(), account.id(), filter, olderThanId, limit);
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
        // A mailbox gets some folders only once something is put in them
        return new MailFolders(folders).find(wanted.getRole())
                .orElse(new StalwartMailbox("", wanted.getRole(), 0, 0));
    }
}
