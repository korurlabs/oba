package com.korur.oba.apps.mail.service.impl;

// 1. Framework-level
import org.springframework.stereotype.Service;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.io.InputStream;
import java.util.List;
import java.util.Map;
import java.util.Optional;

// 4. Internal
import com.korur.oba.apps.mail.constant.MailboxConstant;
import com.korur.oba.apps.mail.constant.service.MailboxServiceLogConstant;
import com.korur.oba.apps.mail.dto.internal.FoundMail;
import com.korur.oba.apps.mail.dto.internal.MailContent;
import com.korur.oba.apps.mail.dto.internal.MailFile;
import com.korur.oba.apps.mail.dto.internal.MailFolders;
import com.korur.oba.apps.mail.dto.internal.MailLocation;
import com.korur.oba.apps.mail.dto.internal.OpenMailboxes;
import com.korur.oba.apps.mail.dto.request.MailboxMessageQueryRequest;
import com.korur.oba.apps.mail.dto.response.MailboxCountsResponse;
import com.korur.oba.apps.mail.dto.response.MailboxMessagePageResponse;
import com.korur.oba.apps.mail.dto.response.MailboxMessageResponse;
import com.korur.oba.apps.mail.enums.MailboxFolder;
import com.korur.oba.apps.mail.enums.MailboxView;
import com.korur.oba.apps.mail.helper.MailContentReader;
import com.korur.oba.apps.mail.helper.MailLocator;
import com.korur.oba.apps.mail.helper.MailboxAccessHelper;
import com.korur.oba.apps.mail.mapper.MailboxMessageMapper;
import com.korur.oba.apps.mail.mapper.MailboxMapper;
import com.korur.oba.apps.mail.service.MailboxQueryService;
import com.korur.oba.apps.mail.util.MailFileListUtil;
import com.korur.oba.apps.mail.util.MailFileNameUtil;
import com.korur.oba.apps.mail.validator.MailboxValidator;
import com.korur.oba.connect.stalwart.client.StalwartFileClient;
import com.korur.oba.connect.stalwart.client.StalwartMailClient;
import com.korur.oba.connect.stalwart.dto.StalwartAccount;
import com.korur.oba.connect.stalwart.dto.StalwartEmail;
import com.korur.oba.connect.stalwart.dto.StalwartEmailPart;
import com.korur.oba.connect.stalwart.dto.StalwartEmailText;
import com.korur.oba.connect.stalwart.dto.StalwartMailbox;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;

/**
 * Implementation of reading mail.
 *
 * It runs outside any transaction on purpose: it only asks the mail server, and a transaction would hold a database
 * connection for as long as that takes.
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
    private final MailboxValidator mailboxValidator;
    private final MailboxMapper mailboxMapper;
    private final MailboxMessageMapper mailboxMessageMapper;
    private final StalwartMailClient stalwartMailClient;
    private final StalwartFileClient stalwartFileClient;
    private final LoggingService loggingService;

    @Override
    public MailboxMessagePageResponse listMail(MailboxMessageQueryRequest request) {
        // What is shown, which is a mailbox and one of its folders
        MailboxView view = request.getView();
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, MailboxServiceLogConstant.MAILS_LISTING, view);
        // The mailboxes this user's sign-in opens
        OpenMailboxes mailboxes = mailboxAccessHelper.open();
        // A shared mailbox is shown to its members only
        mailboxValidator.ensureOpen(mailboxes, view.getMailbox());
        // A page goes on after a mail of the same mailbox
        mailboxValidator.ensurePageStart(view, request.getBefore());
        // The mail server's name for that mailbox
        StalwartAccount account = mailboxes.accounts().get(view.getMailbox());
        // The folder the view shows
        String folderId = findFolderId(stalwartMailClient.listMailboxes(mailboxes.accessToken(), account.id()),
                view.getFolder());
        // One mail more than the page holds tells whether there are older ones
        List<StalwartEmail> emails = listFolder(mailboxes.accessToken(), account, folderId, request);
        // The rows the web app shows
        MailboxMessagePageResponse page = mailboxMessageMapper.toPageResponse(view, account, emails,
                request.getLimit());
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, MailboxServiceLogConstant.MAILS_LISTED, view,
                page.items().size());
        return page;
    }

    @Override
    public MailboxMessageResponse getMail(String mailId, boolean showRemoteImages) {
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, MailboxServiceLogConstant.MAIL_READING, mailId);
        // The mailboxes this user's sign-in opens
        OpenMailboxes mailboxes = mailboxAccessHelper.open();
        // The mail, in one of them
        FoundMail mail = mailLocator.find(mailboxes, mailId);
        // Its text, and its HTML without anything that could harm the reader
        MailContent content = readContent(mailboxes, mail, showRemoteImages);
        // What the web app shows of it
        MailboxMessageResponse response = mailboxMessageMapper.toMessageResponse(mail,
                mailboxes.accounts().get(mail.location().mailbox()), content);
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, MailboxServiceLogConstant.MAIL_READ, mailId,
                response.attachments().size());
        return response;
    }

    @Override
    public MailFile openAttachment(String mailId, String attachmentId) {
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, MailboxServiceLogConstant.FILE_OPENING, mailId);
        // The mail the file belongs to, among the user's own
        OpenMailboxes mailboxes = mailboxAccessHelper.open();
        // The mail itself; one of somebody else is not found
        FoundMail mail = mailLocator.find(mailboxes, mailId);
        // Only a file of that mail is opened, so the id cannot reach another one
        StalwartEmailPart file = mailboxValidator.ensureAttachment(findAttachment(mail, attachmentId), mail);
        // A file over the limit is refused before a byte of it is fetched
        mailboxValidator.ensureFileSize(file.size());
        // The bytes go on to the user as they come in, and are never held here
        InputStream content = stalwartFileClient.openFile(mailboxes.accessToken(), mail.location().accountId(),
                file.blobId());
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, MailboxServiceLogConstant.FILE_OPENED, mailId,
                file.size());
        return new MailFile(MailFileNameUtil.clean(file.name()), file.size(), content);
    }

    @Override
    public MailboxCountsResponse countMail() {
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, MailboxServiceLogConstant.COUNTS_READING);
        // The mailboxes this user's sign-in opens
        OpenMailboxes mailboxes = mailboxAccessHelper.open();
        // The folders of their own mailbox, each with its numbers
        List<StalwartMailbox> folders = stalwartMailClient.listMailboxes(mailboxes.accessToken(),
                mailboxes.ownAccountId());
        // The numbers the menu shows
        MailboxCountsResponse counts = mailboxMapper.toCountsResponse(folders);
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, MailboxServiceLogConstant.COUNTS_READ, folders.size());
        return counts;
    }

    private MailContent readContent(OpenMailboxes mailboxes, FoundMail mail, boolean showRemoteImages) {
        Map<String, StalwartEmailText> texts = Map.of();
        // A mail over the limit is shown with its first lines only
        if (mailContentReader.isReadable(mail.email())) {
            texts = stalwartMailClient.readTexts(mailboxes.accessToken(), mail.location().accountId(),
                    mail.location().emailId(), MailboxConstant.TEXT_MAX_BYTES);
        }
        return mailContentReader.read(mail.email(), texts, showRemoteImages);
    }

    private Optional<StalwartEmailPart> findAttachment(FoundMail mail, String attachmentId) {
        // Only the files of this mail, so an id cannot reach another one
        for (StalwartEmailPart attachment : MailFileListUtil.list(mail.email())) {
            // The web app got the id with the mail
            if (attachmentId.equals(attachment.blobId())) {
                return Optional.of(attachment);
            }
        }
        return Optional.empty();
    }

    private String findFolderId(List<StalwartMailbox> folders, MailboxFolder wanted) {
        Optional<StalwartMailbox> folder = new MailFolders(folders).find(wanted.getRole());
        // A mailbox gets some folders only once something is put in them
        if (folder.isEmpty()) {
            return null;
        }
        return folder.get().id();
    }

    private List<StalwartEmail> listFolder(String accessToken, StalwartAccount account, String folderId,
                                           MailboxMessageQueryRequest request) {
        // A folder that is not there yet has no mail in it
        if (folderId == null) {
            return List.of();
        }
        String olderThanId = null;
        // The web app names a mail with its mailbox, the mail server without
        if (request.getBefore() != null) {
            olderThanId = MailLocation.readEmailId(request.getBefore());
        }
        return stalwartMailClient.listEmails(accessToken, account.id(), folderId, request.getSearch(), olderThanId,
                Math.addExact(request.getLimit(), 1));
    }
}
