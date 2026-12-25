package com.korur.oba.apps.mail.dto.request;

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

// 4. Internal
import com.korur.oba.apps.mail.constant.MailboxConstant;
import com.korur.oba.apps.mail.enums.MailboxView;

/**
 * Keyset query of a list of mails. It does not extend {@link com.korur.oba.dojo.dto.QueryRequest}, because a page
 * goes on after a mail and not at a number, so mail that arrives while the user reads never shifts the next page.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-25
 * @updated 2026-12-25
 */
@Getter
@Setter
@NoArgsConstructor
public class MailboxMessageQueryRequest {

    @Schema(description = "The folder of the caller's own mailbox, or the shared inbox", example = "inbox",
            requiredMode = Schema.RequiredMode.REQUIRED)
    @NotNull(message = "A view is required")
    private MailboxView view;

    @Schema(description = "Words to find in names and text; without it every mail", nullable = true, example = "offer")
    @Size(max = MailboxConstant.SEARCH_MAX_LENGTH, message = "A search has at most 200 characters")
    private String search;

    @Schema(description = "Whether to leave out the mail that was read; before then has to be a mail that is unread",
            example = "false", defaultValue = "false", requiredMode = Schema.RequiredMode.NOT_REQUIRED)
    private boolean unreadOnly;

    @Schema(description = "The mail the page goes on after; without it the newest mails", nullable = true,
            example = "own.eaaaaab")
    @Pattern(regexp = MailboxConstant.MAIL_ID_PATTERN, message = MailboxConstant.MAIL_ID_REFUSED)
    private String before;

    @Schema(description = "The most mails of the page", example = "50", defaultValue = "50",
            requiredMode = Schema.RequiredMode.NOT_REQUIRED)
    @Min(value = 1, message = "A page has at least 1 mail")
    @Max(value = MailboxConstant.PAGE_MAX_SIZE, message = "A page has at most 100 mails")
    private int limit = MailboxConstant.PAGE_DEFAULT_SIZE;
}
