package com.korur.oba.apps.mail.dto.internal;

// 1. Framework-level
import org.springframework.http.MediaType;
import org.springframework.web.multipart.MultipartFile;

// 3. Java SDK
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;

// 4. Internal
import com.korur.oba.apps.mail.service.MailboxQueryService;

/**
 * A file of a mail in the shape of an upload, the only one Drive takes files in. It is fetched from the mail server
 * each time it is read, so it never stands in memory as a whole and a second try starts from the beginning.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-24
 * @updated 2026-12-24
 */
public final class MailDriveUpload implements MultipartFile {

    private final MailboxQueryService mailboxQueryService;
    private final String mailId;
    private final String attachmentId;
    private final String name;
    private final long size;

    /**
     * Describes the file without fetching it.
     *
     * @param mailboxQueryService opens it with the user's own sign-in
     * @param mailId              the mail
     * @param attachmentId        the file
     * @param name                its cleaned name
     * @param size                its size in bytes
     */
    public MailDriveUpload(MailboxQueryService mailboxQueryService, String mailId, String attachmentId, String name,
                           long size) {
        this.mailboxQueryService = mailboxQueryService;
        this.mailId = mailId;
        this.attachmentId = attachmentId;
        this.name = name;
        this.size = size;
    }

    @Override
    public String getName() {
        return name;
    }

    @Override
    public String getOriginalFilename() {
        return name;
    }

    @Override
    public String getContentType() {
        // What the sender calls it is not to be trusted; Drive decides by the name
        return MediaType.APPLICATION_OCTET_STREAM_VALUE;
    }

    @Override
    public boolean isEmpty() {
        return size == 0;
    }

    @Override
    public long getSize() {
        return size;
    }

    @Override
    public byte[] getBytes() throws IOException {
        // The connection to the mail server ends with the reading
        try (InputStream content = getInputStream()) {
            return content.readAllBytes();
        }
    }

    @Override
    public InputStream getInputStream() {
        // Fetched anew each time
        return mailboxQueryService.openAttachment(mailId, attachmentId).content();
    }

    @Override
    public void transferTo(File destination) throws IOException {
        // Both ends are closed, also when the mail server fails halfway
        try (InputStream content = getInputStream();
             OutputStream output = Files.newOutputStream(destination.toPath())) {
            content.transferTo(output);
        }
    }
}
