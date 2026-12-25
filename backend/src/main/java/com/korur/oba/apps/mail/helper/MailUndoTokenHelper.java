package com.korur.oba.apps.mail.helper;

// 1. Framework-level
import org.springframework.stereotype.Component;

// 2. Third-party
import lombok.RequiredArgsConstructor;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.ObjectMapper;

// 3. Java SDK
import java.util.Base64;

// 4. Internal
import com.korur.oba.apps.mail.constant.MailUndoConstant;
import com.korur.oba.apps.mail.constant.MailboxExceptionLogConstant;
import com.korur.oba.apps.mail.constant.service.MailboxServiceLogConstant;
import com.korur.oba.apps.mail.dto.internal.MailUndo;
import com.korur.oba.apps.mail.exception.ExceptionDomainMailError;
import com.korur.oba.dojo.exception.internal.business.NotFoundException;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;

/**
 * Turns an undo into the token the web app keeps, and back.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-24
 * @updated 2026-12-24
 */
@Component
@RequiredArgsConstructor
public class MailUndoTokenHelper {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(MailUndoTokenHelper.class);

    private final ObjectMapper objectMapper;
    private final LoggingService loggingService;

    /**
     * Writes an undo as a token.
     *
     * @param undo what undoes the change
     * @return the token
     */
    public String write(MailUndo undo) {
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, MailboxServiceLogConstant.UNDO_WRITING,
                undo.restores().size());
        // In letters that every address takes
        String token = Base64.getUrlEncoder().withoutPadding().encodeToString(objectMapper.writeValueAsBytes(undo));
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, MailboxServiceLogConstant.UNDO_WRITTEN,
                undo.restores().size());
        return token;
    }

    /**
     * Reads a token.
     *
     * @param undoToken the token the web app sent back
     * @return what undoes the change
     * @throws NotFoundException NOT_CHANGE_FOUND when it is not a token of Oba
     */
    public MailUndo read(String undoToken) {
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, MailboxServiceLogConstant.UNDO_READING);
        try {
            // Only reading it shows whether it is a token of Oba, so there is no check before
            MailUndo undo = parse(undoToken);
            loggingService.observe(LOG_PREFIX, LogLayer.HELPER, MailboxServiceLogConstant.UNDO_READ,
                    undo.restores().size());
            return undo;
        } catch (IllegalArgumentException | JacksonException exception) {
            // The class only: the message of a parse failure quotes the token
            loggingService.info(LOG_PREFIX, LogLayer.HELPER, MailboxExceptionLogConstant.UNDO_TOKEN_UNREADABLE,
                    exception.getClass().getSimpleName());
            throw new NotFoundException(ExceptionDomainMailError.NOT_CHANGE_FOUND);
        }
    }

    private MailUndo parse(String undoToken) {
        MailUndo undo = objectMapper.readValue(Base64.getUrlDecoder().decode(undoToken), MailUndo.class);
        // The JSON word null is readable too, and undoes nothing
        if (undo == null) {
            throw new IllegalArgumentException(MailUndoConstant.UNDO_MISSING);
        }
        return undo;
    }
}
