package com.korur.oba.apps.kazan.chat.helper;

// 1. Framework-level
import org.springframework.stereotype.Component;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.StringJoiner;
import java.util.UUID;
import java.util.regex.Matcher;

// 4. Internal
import com.korur.oba.apps.kazan.chat.constant.ChatConstant;
import com.korur.oba.apps.kazan.chat.constant.helper.ChatTextHelperLogConstant;
import com.korur.oba.apps.kazan.chat.dto.response.ChatUserResponse;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.mention.dto.internal.MentionToken;
import com.korur.oba.shrine.mention.dto.internal.ParsedMentions;
import com.korur.oba.shrine.mention.enums.MentionEntityType;
import com.korur.oba.shrine.mention.helper.MentionParser;

/**
 * Purpose:
 * The chat rules for text that holds mentions: it finds the ticket keys that people type as plain
 * words, writes mentioned users and tickets the way a reader sees them, and cuts a text to a length.
 *
 * Bigger picture:
 * {@link MentionParser} decides what counts as a mention or as code, so chat reads a text the same
 * way as every other app, and a ticket reads the same in both of its token forms. This helper checks
 * no rights: the caller passes only names and labels that the reader may see. It keeps no state
 * between texts, so threads can share it.
 *
 * @docType STANDARD
 * @author Kadir Kara
 * @since 2026-12-21
 * @updated 2026-12-21
 */
@Component
@RequiredArgsConstructor
public class ChatTextHelper {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(ChatTextHelper.class);

    private final MentionParser mentionParser;
    private final LoggingService loggingService;

    /**
     * Finds the ticket keys typed as plain text. Code and mentions are left out, because a UUID inside a
     * mention can look like a key.
     *
     * @param content the message text; null reads as empty
     * @return the keys as typed, distinct and in text order, as an unmodifiable list
     */
    public List<String> extractTicketKeys(String content) {
        // A missing text names no ticket, so it reads as empty.
        String readableText = Objects.requireNonNullElse(content, "");
        // Record how long the text is, never what it says.
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, ChatTextHelperLogConstant.TICKET_KEYS_EXTRACTING,
                readableText.length());
        // Keep only the author's own words, so that code and mentions give no false key.
        String plainWords = mentionParser.maskCodeAndMentions(readableText);
        // Look for ticket keys in those words.
        Set<String> typedTicketKeys = findTypedTicketKeys(plainWords);
        // Record how many keys were found.
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, ChatTextHelperLogConstant.TICKET_KEYS_EXTRACTED,
                typedTicketKeys.size());
        return List.copyOf(typedTicketKeys);
    }

    /**
     * Gives a typed key the form that ticket keys are stored in. Keys are generated in upper case and
     * matched exactly, so "acme-218" finds ACME-218.
     *
     * @param typedKey a key from {@link #extractTicketKeys}; never null
     * @return the key in upper case
     */
    public String normalizeTicketKey(String typedKey) {
        // Record how long the key is, never the key itself.
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, ChatTextHelperLogConstant.TICKET_KEY_NORMALIZING,
                typedKey.length());
        // Use upper case that does not depend on the language of the server.
        String storedKey = typedKey.toUpperCase(Locale.ROOT);
        // Record how long the outcome is.
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, ChatTextHelperLogConstant.TICKET_KEY_NORMALIZED,
                storedKey.length());
        return storedKey;
    }

    /**
     * Writes a message the way a reader sees it: a user as "@First Last", everyone and here as "@everyone"
     * and "@here", and a ticket, in either token form, as its label. A user who is no active member, or who
     * has neither a name nor an email address, reads as {@link ChatConstant#RENDERED_UNKNOWN_MEMBER}, and a
     * ticket without a label as {@link ChatConstant#RENDERED_UNKNOWN_TICKET}. Any other token, everything
     * inside code and all Markdown stay as written.
     *
     * The outcome is for display. It can hold a token, or form one: {@code <<@everyone>>} becomes
     * {@code <@everyone>}, and a name or label can contain one. A caller that stores the outcome or reads
     * mentions from it must neutralise such tokens first.
     *
     * @param content      the message text; null reads as empty
     * @param users        the users the reader may see, by ID; never null
     * @param ticketLabels the ticket labels the reader may see, by ticket ID; never null
     * @return the text for display, never null
     */
    public String renderPlain(String content, Map<UUID, ChatUserResponse> users, Map<UUID, String> ticketLabels) {
        // A missing text has nothing to show, so it reads as empty.
        String readableText = Objects.requireNonNullElse(content, "");
        // Record how long the text is and how many names and labels were given, never what they say.
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, ChatTextHelperLogConstant.TEXT_RENDERING,
                readableText.length(), users.size(), ticketLabels.size());
        // Find out who and what the message mentions.
        ParsedMentions mentions = mentionParser.parse(readableText);
        // Give every mentioned user a text, because a mention without one would show its raw token.
        Map<MentionToken, String> peopleTexts = buildPeopleTexts(mentions.userIds(), users);
        // Give every mentioned ticket a text for the same reason.
        Map<MentionToken, String> ticketTexts =
                buildTicketTexts(mentions.entityIdsOf(MentionEntityType.TICKET), ticketLabels);
        // Bring both together, so that the message is rewritten once.
        Map<MentionToken, String> mentionTexts = new HashMap<>(peopleTexts);
        mentionTexts.putAll(ticketTexts);
        // Write the message again with these texts in place of the mentions.
        String displayText = mentionParser.replaceMentions(readableText, mentionTexts,
                ChatConstant.RENDERED_MENTION_PREFIX);
        // Record how long the outcome is.
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, ChatTextHelperLogConstant.TEXT_RENDERED,
                displayText.length());
        return displayText;
    }

    /**
     * Writes only the mentioned users, everyone and here as plain text, by the rules of {@link #renderPlain},
     * and keeps every ticket token in the form it was written in. A forwarded copy of a message then shows who
     * was named and still links its tickets.
     *
     * The outcome can hold a token, or form one: {@code <<@everyone>>} becomes {@code <@everyone>}, and a name
     * can contain one. A caller that stores the outcome or reads mentions from it must neutralise such tokens
     * first, or the copy notifies people.
     *
     * @param content the message text; null reads as empty
     * @param users   the users the reader may see, by ID; never null
     * @return the text with its users written out, never null
     */
    public String renderUsersPlain(String content, Map<UUID, ChatUserResponse> users) {
        // A missing text names nobody, so it reads as empty.
        String readableText = Objects.requireNonNullElse(content, "");
        // Record how long the text is and how many users were given, never what they say.
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, ChatTextHelperLogConstant.USERS_RENDERING,
                readableText.length(), users.size());
        // Find out who the message mentions.
        ParsedMentions mentions = mentionParser.parse(readableText);
        // Give every mentioned user a text; tickets get none, so their tokens stay as written.
        Map<MentionToken, String> peopleTexts = buildPeopleTexts(mentions.userIds(), users);
        // Write the message again with these texts in place of the users.
        String displayText = mentionParser.replaceMentions(readableText, peopleTexts,
                ChatConstant.RENDERED_MENTION_PREFIX);
        // Record how long the outcome is.
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, ChatTextHelperLogConstant.USERS_RENDERED,
                displayText.length());
        return displayText;
    }

    /**
     * Cuts a text to at most maxLength characters and adds the suffix only when it was cut. A character
     * that takes two UTF-16 units, such as an emoji, is never split.
     *
     * @param text      the text; null reads as empty
     * @param maxLength the most characters kept, not counting the suffix; never negative
     * @param suffix    what to add after a cut, for example an ellipsis; may be empty, never null
     * @return the whole text, or its start with the suffix
     */
    public String truncate(String text, int maxLength, String suffix) {
        // A missing text has nothing to cut, so it reads as empty.
        String readableText = Objects.requireNonNullElse(text, "");
        // Record how long the text is and how much of it may stay, never what it says.
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, ChatTextHelperLogConstant.TEXT_TRUNCATING,
                readableText.length(), maxLength);
        // Keep as much of the text as fits.
        String fittingText = cutToLength(readableText, maxLength, suffix);
        // Record how long the outcome is.
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, ChatTextHelperLogConstant.TEXT_TRUNCATED,
                fittingText.length());
        return fittingText;
    }

    private Set<String> findTypedTicketKeys(String plainWords) {
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, ChatTextHelperLogConstant.TYPED_TICKET_KEYS_FINDING,
                plainWords.length());
        // This set keeps text order and counts a repeated key once.
        Set<String> typedTicketKeys = new LinkedHashSet<>();
        // Note every key, in the order in which the text names them.
        Matcher ticketKey = ChatConstant.TICKET_KEY_PATTERN.matcher(plainWords);
        while (ticketKey.find()) {
            typedTicketKeys.add(ticketKey.group());
        }
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, ChatTextHelperLogConstant.TYPED_TICKET_KEYS_FOUND,
                typedTicketKeys.size());
        return typedTicketKeys;
    }

    private Map<MentionToken, String> buildPeopleTexts(List<UUID> mentionedUsers, Map<UUID, ChatUserResponse> users) {
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, ChatTextHelperLogConstant.PEOPLE_TEXTS_BUILDING,
                mentionedUsers.size(), users.size());
        Map<MentionToken, String> peopleTexts = new HashMap<>();
        int unknownMembers = 0;
        // Give each mentioned user a text, also one we know nothing about.
        for (UUID mentionedUser : mentionedUsers) {
            ChatUserResponse user = users.get(mentionedUser);
            StringJoiner shownName = new StringJoiner(" ");
            // Only an active member is named; anyone else keeps an empty name.
            if (user != null && user.member()) {
                // A blank part of the name is left out, so no stray space is shown.
                if (user.firstName() != null && !user.firstName().isBlank()) {
                    shownName.add(user.firstName());
                }
                if (user.lastName() != null && !user.lastName().isBlank()) {
                    shownName.add(user.lastName());
                }
                // A member without any name is shown by email address.
                if (shownName.length() == 0 && user.email() != null && !user.email().isBlank()) {
                    shownName.add(user.email());
                }
            }
            String personText;
            // Nobody to name reads as an unknown member, never as an ID or an empty mention.
            if (shownName.length() == 0) {
                personText = ChatConstant.RENDERED_UNKNOWN_MEMBER;
                unknownMembers++;
            } else {
                personText = ChatConstant.RENDERED_MENTION_PREFIX + shownName;
            }
            peopleTexts.put(new MentionToken(MentionEntityType.USER, mentionedUser), personText);
        }
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, ChatTextHelperLogConstant.PEOPLE_TEXTS_BUILT,
                peopleTexts.size(), unknownMembers);
        return peopleTexts;
    }

    private Map<MentionToken, String> buildTicketTexts(List<UUID> mentionedTickets, Map<UUID, String> ticketLabels) {
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, ChatTextHelperLogConstant.TICKET_TEXTS_BUILDING,
                mentionedTickets.size(), ticketLabels.size());
        Map<MentionToken, String> ticketTexts = new HashMap<>();
        int unknownTickets = 0;
        // Give each mentioned ticket a text, also one without a label.
        for (UUID mentionedTicket : mentionedTickets) {
            String ticketText = ticketLabels.get(mentionedTicket);
            // A ticket without a label reads as unknown, so its ID is not shown.
            if (ticketText == null) {
                ticketText = ChatConstant.RENDERED_UNKNOWN_TICKET;
                unknownTickets++;
            }
            ticketTexts.put(new MentionToken(MentionEntityType.TICKET, mentionedTicket), ticketText);
        }
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, ChatTextHelperLogConstant.TICKET_TEXTS_BUILT,
                ticketTexts.size(), unknownTickets);
        return ticketTexts;
    }

    private String cutToLength(String text, int maxLength, String suffix) {
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, ChatTextHelperLogConstant.TEXT_CUTTING,
                text.length(), maxLength);
        String fittingText = text;
        // Only a text that is too long is cut and gets the suffix.
        if (text.length() > maxLength) {
            int end = maxLength;
            // A cut in the middle of a surrogate pair would leave a broken character, so the pair is dropped.
            if (end > 0 && Character.isHighSurrogate(text.charAt(end - 1))) {
                end--;
            }
            fittingText = text.substring(0, end) + suffix;
        }
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, ChatTextHelperLogConstant.TEXT_CUT,
                fittingText.length());
        return fittingText;
    }
}
