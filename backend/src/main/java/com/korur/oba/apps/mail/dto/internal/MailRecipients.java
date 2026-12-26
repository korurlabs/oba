package com.korur.oba.apps.mail.dto.internal;

// 2. Third-party
import lombok.Builder;

// 3. Java SDK
import java.util.List;

// 4. Internal
import com.korur.oba.connect.stalwart.dto.StalwartEmailAddress;

/**
 * Whom an answer goes to. Nobody is in both lists.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-26
 * @updated 2026-12-26
 * @param to the people it is for
 * @param cc the people who get a copy
 */
@Builder
public record MailRecipients(List<StalwartEmailAddress> to, List<StalwartEmailAddress> cc) {
}
