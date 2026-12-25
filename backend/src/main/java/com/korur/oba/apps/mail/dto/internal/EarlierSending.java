package com.korur.oba.apps.mail.dto.internal;

// 3. Java SDK
import java.util.List;
import java.util.Optional;

// 4. Internal
import com.korur.oba.connect.stalwart.dto.StalwartMailboxState;
import com.korur.oba.connect.stalwart.dto.StalwartSentEmail;

/**
 * What earlier requests did with a mail that is to be sent.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-25
 * @updated 2026-12-25
 * @param sent         the mail one of them sent, or empty when none did
 * @param unsentCopies the copies they left in Drafts, which are in the way once the mail is sent
 * @param state        the state of the mailbox that was looked through
 */
public record EarlierSending(Optional<StalwartSentEmail> sent, List<String> unsentCopies, StalwartMailboxState state) {
}
