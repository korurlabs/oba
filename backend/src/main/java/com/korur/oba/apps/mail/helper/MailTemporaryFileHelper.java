package com.korur.oba.apps.mail.helper;

// 1. Framework-level
import org.springframework.stereotype.Component;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;

// 4. Internal
import com.korur.oba.apps.mail.constant.MailboxConstant;
import com.korur.oba.apps.mail.constant.MailboxExceptionLogConstant;
import com.korur.oba.apps.mail.constant.service.MailboxDriveServiceLogConstant;
import com.korur.oba.apps.mail.dto.internal.MailDriveUpload;
import com.korur.oba.apps.mail.dto.internal.MailFile;
import com.korur.oba.apps.mail.exception.ExceptionDomainMailError;
import com.korur.oba.apps.mail.validator.MailboxValidator;
import com.korur.oba.connect.stalwart.exception.ExceptionDomainStalwartError;
import com.korur.oba.dojo.exception.internal.business.ValidationException;
import com.korur.oba.dojo.exception.internal.infrastructure.BadGatewayException;
import com.korur.oba.dojo.exception.internal.infrastructure.InternalServerErrorException;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;

/**
 * Keeps a file of a mail on the disk while Drive stores it. So the mail server is asked for it once, its failure is
 * not taken for one of the storage, and the file never stands in memory as a whole.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-26
 * @updated 2026-12-26
 */
@Component
@RequiredArgsConstructor
public class MailTemporaryFileHelper {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(MailTemporaryFileHelper.class);

    private final MailboxValidator mailboxValidator;
    private final LoggingService loggingService;

    /**
     * Creates an empty file that only Oba can read. Whoever asks for it deletes it.
     *
     * @return the file
     * @throws InternalServerErrorException INT_FILE_NOT_KEPT when the disk does not take it
     */
    public Path create() {
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, MailboxDriveServiceLogConstant.COPY_CREATING);
        try {
            Path target = Files.createTempFile(MailboxConstant.TEMPORARY_FILE_PREFIX, null);
            loggingService.observe(LOG_PREFIX, LogLayer.HELPER, MailboxDriveServiceLogConstant.COPY_CREATED);
            return target;
        } catch (IOException exception) {
            loggingService.error(LOG_PREFIX, LogLayer.HELPER, MailboxExceptionLogConstant.FILE_NOT_KEPT, exception);
            throw new InternalServerErrorException(ExceptionDomainMailError.INT_FILE_NOT_KEPT);
        }
    }

    /**
     * Copies a file of a mail as it arrives, and ends the connection to the mail server.
     *
     * @param file   the file, opened
     * @param target where it goes
     * @return the copy, in the shape Drive takes files in
     * @throws ValidationException          VAL_ATTACHMENT_TOO_LARGE when more arrives than a file may have
     * @throws BadGatewayException          when the mail server fails halfway
     * @throws InternalServerErrorException INT_FILE_NOT_KEPT when the disk does not take it
     */
    public MailDriveUpload copy(MailFile file, Path target) {
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, MailboxDriveServiceLogConstant.FILE_COPYING);
        // As large as what arrived, whatever the mail says
        long size = write(file, target);
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, MailboxDriveServiceLogConstant.FILE_COPIED, size);
        return new MailDriveUpload(target, file.name(), size);
    }

    /**
     * Deletes a copy. A failure is logged only: whether the file was saved is decided by then.
     *
     * @param target the copy
     */
    public void delete(Path target) {
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, MailboxDriveServiceLogConstant.COPY_DELETING);
        try {
            Files.deleteIfExists(target);
            loggingService.observe(LOG_PREFIX, LogLayer.HELPER, MailboxDriveServiceLogConstant.COPY_DELETED);
        } catch (IOException exception) {
            // rule-10-no-op -- reason: the user's file is stored or refused already, and the log names what is left.
            loggingService.error(LOG_PREFIX, LogLayer.HELPER, MailboxExceptionLogConstant.FILE_NOT_REMOVED, exception,
                    target);
        }
    }

    private long write(MailFile file, Path target) {
        long size = 0;
        try (InputStream content = file.content(); OutputStream output = Files.newOutputStream(target)) {
            byte[] piece = new byte[MailboxConstant.COPY_PIECE_BYTES];
            int length = 0;
            // Piece by piece, so the file is never in memory as a whole
            while (length >= 0) {
                output.write(piece, 0, length);
                try {
                    length = content.read(piece);
                } catch (IOException exception) {
                    // The mail server broke off, which is no failure of the disk
                    loggingService.error(LOG_PREFIX, LogLayer.HELPER, MailboxExceptionLogConstant.FILE_BROKE_OFF,
                            exception);
                    throw new BadGatewayException(ExceptionDomainStalwartError.UPS_STALWART_UNAVAILABLE);
                }
                // The end counts as nothing
                size += Math.max(length, 0);
                mailboxValidator.ensureFileSize(size);
            }
            return size;
        } catch (IOException exception) {
            loggingService.error(LOG_PREFIX, LogLayer.HELPER, MailboxExceptionLogConstant.FILE_NOT_KEPT, exception);
            throw new InternalServerErrorException(ExceptionDomainMailError.INT_FILE_NOT_KEPT);
        }
    }
}
