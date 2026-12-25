package com.korur.oba.apps.mail.dto.internal;

// 3. Java SDK
import java.util.List;

// 4. Internal
import com.korur.oba.connect.stalwart.dto.StalwartSentEmail;

/**
 * A mail the mail server has, from this request or from an earlier one.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-25
 * @updated 2026-12-25
 * @param sent         what became of it
 * @param unsentCopies the copies earlier requests left in Drafts, which are in the way once it was handed over
 */
public record MailHandOver(StalwartSentEmail sent, List<String> unsentCopies) {
}
