package com.korur.oba.connect.inbox.validator;

// 1. Framework-level
import org.springframework.stereotype.Component;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK

// 4. Internal
import com.korur.oba.connect.inbox.constant.InboxConstant;
import com.korur.oba.connect.inbox.constant.validator.InboxNotificationValidatorLogConstant;
import com.korur.oba.connect.inbox.dto.InboxNotifyCommand;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;

/**
 * Purpose:
 * Refuses a notification that the inbox cannot store, or whose path a browser could turn into
 * another host.
 *
 * Bigger picture:
 * The database checks the subject and the path as well, but its error can quote the refused row.
 * This check runs first and names only the field that is wrong, so the text that only the
 * recipients may read stays out of the logs and the exception.
 *
 * @docType STANDARD
 * @author Kadir Kara
 * @since 2026-12-21
 * @updated 2026-12-21
 */
@Component
@RequiredArgsConstructor
public class InboxNotificationValidator {

    private static final LogPrefix LOG_PREFIX =
            LogPrefix.fromClass(InboxNotificationValidator.class);

    private final LoggingService loggingService;

    /**
     * Purpose:
     * Ensures that a notification has every required field, a readable subject and a path inside
     * the app.
     *
     * Bigger picture:
     * A refusal is a mistake of the producing app, not of a user. The check also holds for a
     * notification without recipients, so such a mistake shows before anybody misses a notice.
     *
     * @docType STANDARD
     * @author Kadir Kara
     * @since 2026-12-21
     * @updated 2026-12-21
     * @param command the notification to check; its actor may be null and its recipients empty
     * @throws IllegalArgumentException when a field is missing, too long or malformed; the message
     *                                  names the field and never quotes the subject or the path
     */
    public void ensureNotificationIsValid(InboxNotifyCommand command) {
        // Record which notification is checked, without the text only the recipients may read.
        loggingService.observe(LOG_PREFIX, LogLayer.VALIDATOR,
                InboxNotificationValidatorLogConstant.CHECKING_NOTIFICATION,
                command.organizationId(), command.app(), command.kind());

        // Without an organization, app, kind or recipient list the notice belongs to no inbox.
        ensureRequiredFieldsArePresent(command);

        // The subject is what the recipients read in their inbox, so it has to say something.
        ensureSubjectIsReadable(command);

        // The path is opened by a click, so it may never lead out of the app.
        ensurePathStaysInsideTheApp(command);

        // Record that the notification may be stored.
        loggingService.observe(LOG_PREFIX, LogLayer.VALIDATOR,
                InboxNotificationValidatorLogConstant.NOTIFICATION_CHECKED,
                command.organizationId(), command.app(), command.kind());
    }

    private void ensureRequiredFieldsArePresent(InboxNotifyCommand command) {
        loggingService.observe(LOG_PREFIX, LogLayer.VALIDATOR,
                InboxNotificationValidatorLogConstant.CHECKING_REQUIRED_FIELDS);
        String missingField = null;

        // Name the first field the producer left out; an empty recipient list is not left out.
        if (command.organizationId() == null) {
            missingField = InboxNotificationValidatorLogConstant.FIELD_ORGANIZATION_ID;
        } else if (command.app() == null) {
            missingField = InboxNotificationValidatorLogConstant.FIELD_APP;
        } else if (command.kind() == null) {
            missingField = InboxNotificationValidatorLogConstant.FIELD_KIND;
        } else if (command.recipientIds() == null) {
            missingField = InboxNotificationValidatorLogConstant.FIELD_RECIPIENT_IDS;
        }

        // Refuse the notification when a field was left out.
        if (missingField != null) {
            String refusal = InboxNotificationValidatorLogConstant.MESSAGE_MISSING
                    .formatted(missingField);
            loggingService.error(LOG_PREFIX, LogLayer.VALIDATOR,
                    InboxNotificationValidatorLogConstant.NOTIFICATION_REFUSED,
                    command.organizationId(), command.app(), command.kind(), refusal);
            throw new IllegalArgumentException(refusal);
        }
        loggingService.observe(LOG_PREFIX, LogLayer.VALIDATOR,
                InboxNotificationValidatorLogConstant.REQUIRED_FIELDS_CHECKED,
                command.recipientIds().size());
    }

    private void ensureSubjectIsReadable(InboxNotifyCommand command) {
        loggingService.observe(LOG_PREFIX, LogLayer.VALIDATOR,
                InboxNotificationValidatorLogConstant.CHECKING_SUBJECT);
        String subject = command.subject();

        // A subject without text tells nothing. Each refusal throws at once, so the length below is
        // read only from a subject that exists, and its reason never quotes the subject.
        if (subject == null || subject.isBlank()) {
            String refusal = InboxNotificationValidatorLogConstant.MESSAGE_BLANK.formatted(
                    InboxNotificationValidatorLogConstant.FIELD_SUBJECT);
            loggingService.error(LOG_PREFIX, LogLayer.VALIDATOR,
                    InboxNotificationValidatorLogConstant.NOTIFICATION_REFUSED,
                    command.organizationId(), command.app(), command.kind(), refusal);
            throw new IllegalArgumentException(refusal);
        }

        // A subject that is too long cannot be stored.
        if (subject.length() > InboxConstant.SUBJECT_MAX_LENGTH) {
            String refusal = InboxNotificationValidatorLogConstant.MESSAGE_TOO_LONG.formatted(
                    InboxNotificationValidatorLogConstant.FIELD_SUBJECT,
                    subject.length(),
                    InboxConstant.SUBJECT_MAX_LENGTH);
            loggingService.error(LOG_PREFIX, LogLayer.VALIDATOR,
                    InboxNotificationValidatorLogConstant.NOTIFICATION_REFUSED,
                    command.organizationId(), command.app(), command.kind(), refusal);
            throw new IllegalArgumentException(refusal);
        }
        loggingService.observe(LOG_PREFIX, LogLayer.VALIDATOR,
                InboxNotificationValidatorLogConstant.SUBJECT_CHECKED,
                subject.length());
    }

    private void ensurePathStaysInsideTheApp(InboxNotifyCommand command) {
        loggingService.observe(LOG_PREFIX, LogLayer.VALIDATOR,
                InboxNotificationValidatorLogConstant.CHECKING_PATH);
        String path = command.path();

        // A path must exist. Each refusal throws at once, so the checks below read only a path that
        // exists, and its reason never quotes the path.
        if (path == null) {
            String refusal = InboxNotificationValidatorLogConstant.MESSAGE_MISSING.formatted(
                    InboxNotificationValidatorLogConstant.FIELD_PATH);
            loggingService.error(LOG_PREFIX, LogLayer.VALIDATOR,
                    InboxNotificationValidatorLogConstant.NOTIFICATION_REFUSED,
                    command.organizationId(), command.app(), command.kind(), refusal);
            throw new IllegalArgumentException(refusal);
        }

        // A path that is too long cannot be stored.
        if (path.length() > InboxConstant.PATH_MAX_LENGTH) {
            String refusal = InboxNotificationValidatorLogConstant.MESSAGE_TOO_LONG.formatted(
                    InboxNotificationValidatorLogConstant.FIELD_PATH,
                    path.length(),
                    InboxConstant.PATH_MAX_LENGTH);
            loggingService.error(LOG_PREFIX, LogLayer.VALIDATOR,
                    InboxNotificationValidatorLogConstant.NOTIFICATION_REFUSED,
                    command.organizationId(), command.app(), command.kind(), refusal);
            throw new IllegalArgumentException(refusal);
        }

        // A path of another form could be read by a browser as another host.
        if (!path.matches(InboxConstant.PATH_REGEX)) {
            String refusal = InboxNotificationValidatorLogConstant.MESSAGE_PATH_MALFORMED.formatted(
                    InboxNotificationValidatorLogConstant.FIELD_PATH);
            loggingService.error(LOG_PREFIX, LogLayer.VALIDATOR,
                    InboxNotificationValidatorLogConstant.NOTIFICATION_REFUSED,
                    command.organizationId(), command.app(), command.kind(), refusal);
            throw new IllegalArgumentException(refusal);
        }
        loggingService.observe(LOG_PREFIX, LogLayer.VALIDATOR,
                InboxNotificationValidatorLogConstant.PATH_CHECKED,
                path.length());
    }
}
