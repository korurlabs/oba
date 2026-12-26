package com.korur.oba.apps.mail.dto.internal;

// 1. Framework-level
import org.springframework.http.MediaType;
import org.springframework.web.multipart.MultipartFile;

// 3. Java SDK
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;

/**
 * A file of a mail in the shape of an upload, the only one Drive takes files in. It is read from its copy on the
 * disk, so it never stands in memory as a whole and a second try of the storage starts from the beginning.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-24
 * @updated 2026-12-26
 */
public final class MailDriveUpload implements MultipartFile {

    private final Path copy;
    private final String name;
    private final long size;

    /**
     * Describes the file.
     *
     * @param copy the copy on the disk, which its creator deletes
     * @param name its cleaned name
     * @param size its size in bytes
     */
    public MailDriveUpload(Path copy, String name, long size) {
        this.copy = copy;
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
        return Files.readAllBytes(copy);
    }

    @Override
    public InputStream getInputStream() throws IOException {
        // From the beginning each time
        return Files.newInputStream(copy);
    }

    @Override
    public void transferTo(File destination) throws IOException {
        Files.copy(copy, destination.toPath(), StandardCopyOption.REPLACE_EXISTING);
    }
}
