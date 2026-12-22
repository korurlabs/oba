package com.korur.oba.shrine.mention.helper;

// 1. Framework-level
import org.springframework.stereotype.Component;

// 2. Third-party

// 3. Java SDK
import java.util.BitSet;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Matcher;

// 4. Internal
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.mention.constant.MentionConstant;
import com.korur.oba.shrine.mention.constant.helper.MentionParserLogConstant;
import com.korur.oba.shrine.mention.dto.internal.MentionToken;
import com.korur.oba.shrine.mention.dto.internal.ParsedMentions;
import com.korur.oba.shrine.mention.enums.MentionEntityType;

/**
 * Purpose:
 * Reads every mention in a text: a user as {@code <@uuid>}, everyone as {@code <@everyone>}, the
 * members who are online as {@code <@here>}, an entity as {@code <#type:uuid>}, and a ticket in its
 * older form {@code <#uuid>}. A token inside a fenced code block or an inline code span is plain
 * text, and so is a malformed token or one whose type cannot be mentioned. It also gives a copy of a
 * text in which code and mentions are masked, or in which mentions are replaced with readable text.
 *
 * Bigger picture:
 * One grammar serves all of oba, so every app finds the same mentions in the same text. The parser
 * changes no stored text and grants nothing: the IDs it returns are unverified, and every consumer
 * resolves them through {@link com.korur.oba.shrine.mention.provider.MentionProvider#resolveReadable}
 * before it stores or shows anything. When it replaces mentions it inserts the texts it is given
 * without checking who may see them. It keeps no state between texts, so threads can share it.
 *
 * @docType STANDARD
 * @author Kadir Kara
 * @since 2026-12-21
 * @updated 2026-12-21
 */
@Component
public class MentionParser {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(MentionParser.class);

    private final LoggingService loggingService;
    private final Map<String, MentionEntityType> tokenTargetsByName;

    /**
     * Prepares the names that an entity token may use for its type.
     *
     * @param loggingService the logging service
     */
    public MentionParser(LoggingService loggingService) {
        // Keep the logging service, which the next step already uses.
        this.loggingService = loggingService;
        // Work out once which type names a token may use, because they never change while the application runs.
        this.tokenTargetsByName = buildTokenTargetsByName();
    }

    /**
     * Reads the mentions of a text, leaving out everything written inside code.
     *
     * @param text the text as its author wrote it, its length bounded by the caller; null reads as empty
     * @return the distinct mentions in text order, with unverified IDs
     */
    public ParsedMentions parse(String text) {
        // A missing text has no mentions, so it reads as empty.
        String readableText = Objects.requireNonNullElse(text, "");
        // Record how long the text is, never what it says.
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, MentionParserLogConstant.MENTIONS_PARSING,
                readableText.length());
        // A token shown as code is an example, not a mention, so code is hidden first.
        String textOutsideCode = hideCode(readableText);
        // Read the mentions from what is left.
        ParsedMentions mentions = collectMentions(textOutsideCode);
        // Record how many users and entities the text mentions.
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, MentionParserLogConstant.MENTIONS_PARSED,
                mentions.userIds().size(), mentions.entities().size());
        return mentions;
    }

    /**
     * Gives a copy of a text without its code and its mentions, so that only the author's own words remain.
     * Each code character becomes one space, and so does each whole mention token, also one whose type name
     * is unknown. The copy can be shorter than the text, so its positions do not match the original.
     *
     * @param text the text as its author wrote it, its length bounded by the caller; null reads as empty
     * @return the masked copy, never null
     */
    public String maskCodeAndMentions(String text) {
        // A missing text has nothing to mask, so it reads as empty.
        String readableText = Objects.requireNonNullElse(text, "");
        // Record how long the text is, never what it says.
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, MentionParserLogConstant.CODE_AND_MENTIONS_MASKING,
                readableText.length());
        // Hide code first, so that a token inside it disappears together with the code.
        String textOutsideCode = hideCode(readableText);
        // Put one space in place of each token that is left, so the words around it stay apart.
        String maskedText = MentionConstant.MENTION_TOKEN_PATTERN.matcher(textOutsideCode)
                .replaceAll(String.valueOf(MentionConstant.CODE_MASK_CHARACTER));
        // Record how long the masked text is.
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, MentionParserLogConstant.CODE_AND_MENTIONS_MASKED,
                maskedText.length());
        return maskedText;
    }

    /**
     * Gives a copy of a text in which each mention outside code reads as the text its caller chose for it.
     * A mention without a text stays as written, and so does a token whose type name is unknown. A mention
     * of everyone or of the members who are online always becomes the prefix followed by its word.
     *
     * The caller passes only texts that its reader may see, because nothing is checked here. The outcome is
     * for display and must not be parsed for mentions: an inserted text or the prefix can hold a
     * token, or form one together with the characters around it.
     *
     * @param text            the text as its author wrote it, its length bounded by the caller; null reads as empty
     * @param mentionTexts    the text to show for each mention, a user under
     *                        {@link MentionEntityType#USER}; never null
     * @param broadcastPrefix what to write before the word everyone or here; never null
     * @return the copy for display, never null
     */
    public String replaceMentions(String text, Map<MentionToken, String> mentionTexts, String broadcastPrefix) {
        // A missing text has no mentions to replace, so it reads as empty.
        String readableText = Objects.requireNonNullElse(text, "");
        // Record how long the text is and how many mention texts were given, never what they say.
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, MentionParserLogConstant.MENTIONS_REPLACING,
                readableText.length(), mentionTexts.size());
        // A token shown as code is an example and stays as written, so code is hidden from the search.
        String textOutsideCode = hideCode(readableText);
        // Write the text again with the mention texts in place of the tokens.
        String displayText = insertMentionTexts(readableText, textOutsideCode, mentionTexts, broadcastPrefix);
        // Record how long the outcome is.
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, MentionParserLogConstant.MENTIONS_REPLACED,
                displayText.length());
        return displayText;
    }

    private Map<String, MentionEntityType> buildTokenTargetsByName() {
        MentionEntityType[] types = MentionEntityType.values();
        loggingService.observe(LOG_PREFIX, LogLayer.CONFIG, MentionParserLogConstant.TOKEN_TARGETS_BUILDING,
                types.length);
        Map<String, MentionEntityType> targetsByName = new HashMap<>();
        // Look at every kind of entity that takes part in mentions.
        for (MentionEntityType type : types) {
            // Only a type that tokens may name gets a name; a user, for example, has its own token form.
            if (type.isTokenTarget()) {
                targetsByName.put(type.name().toLowerCase(Locale.ROOT), type);
            }
        }
        loggingService.observe(LOG_PREFIX, LogLayer.CONFIG, MentionParserLogConstant.TOKEN_TARGETS_BUILT,
                targetsByName.size());
        return Map.copyOf(targetsByName);
    }

    private String hideCode(String text) {
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, MentionParserLogConstant.CODE_HIDING, text.length());
        char[] characters = text.toCharArray();
        // An inline span can enclose a hidden block, so positions are noted to count each character once.
        BitSet hiddenPositions = new BitSet(characters.length);
        // Hide every fenced block first, so its backticks cannot open an inline span.
        Matcher fencedCode = MentionConstant.FENCED_CODE_PATTERN.matcher(text);
        while (fencedCode.find()) {
            hiddenPositions.set(fencedCode.start(), fencedCode.end());
            for (int position = fencedCode.start(); position < fencedCode.end(); position++) {
                characters[position] = MentionConstant.CODE_MASK_CHARACTER;
            }
        }
        // Then hide every inline span in the text that remains.
        Matcher inlineCode = MentionConstant.INLINE_CODE_PATTERN.matcher(new String(characters));
        while (inlineCode.find()) {
            hiddenPositions.set(inlineCode.start(), inlineCode.end());
            for (int position = inlineCode.start(); position < inlineCode.end(); position++) {
                characters[position] = MentionConstant.CODE_MASK_CHARACTER;
            }
        }
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, MentionParserLogConstant.CODE_HIDDEN,
                hiddenPositions.cardinality());
        return new String(characters);
    }

    private ParsedMentions collectMentions(String textOutsideCode) {
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, MentionParserLogConstant.MENTIONS_COLLECTING,
                textOutsideCode.length());
        // These sets keep text order and count a repeated mention once.
        Set<UUID> mentionedUsers = new LinkedHashSet<>();
        Set<MentionToken> mentionedEntities = new LinkedHashSet<>();
        boolean mentionsEveryone = false;
        boolean mentionsHere = false;
        // Read the tokens one by one, in text order; exactly one of the three forms matches each time.
        Matcher token = MentionConstant.MENTION_TOKEN_PATTERN.matcher(textOutsideCode);
        while (token.find()) {
            String userTarget = token.group(MentionConstant.USER_TARGET_GROUP);
            String entityTypeName = token.group(MentionConstant.ENTITY_TYPE_GROUP);
            if (MentionConstant.MENTION_EVERYONE.equals(userTarget)) {
                mentionsEveryone = true;
            } else if (MentionConstant.MENTION_HERE.equals(userTarget)) {
                mentionsHere = true;
            } else if (userTarget != null) {
                mentionedUsers.add(UUID.fromString(userTarget));
            } else if (entityTypeName != null) {
                MentionEntityType entityType = tokenTargetsByName.get(entityTypeName);
                // A name that no mentionable type has leaves the token as plain text.
                if (entityType != null) {
                    UUID entityId = UUID.fromString(token.group(MentionConstant.ENTITY_ID_GROUP));
                    mentionedEntities.add(new MentionToken(entityType, entityId));
                }
            } else {
                // The older form names no type and always means a ticket.
                UUID ticketId = UUID.fromString(token.group(MentionConstant.LEGACY_TICKET_ID_GROUP));
                mentionedEntities.add(new MentionToken(MentionEntityType.TICKET, ticketId));
            }
        }
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, MentionParserLogConstant.MENTIONS_COLLECTED,
                mentionedUsers.size(), mentionedEntities.size());
        return new ParsedMentions(List.copyOf(mentionedUsers), mentionsEveryone, mentionsHere,
                List.copyOf(mentionedEntities));
    }

    private String insertMentionTexts(String originalText, String textOutsideCode,
            Map<MentionToken, String> mentionTexts, String broadcastPrefix) {
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, MentionParserLogConstant.MENTION_TEXTS_INSERTING,
                originalText.length(), mentionTexts.size());
        StringBuilder displayText = new StringBuilder(originalText.length());
        int replacedTokens = 0;
        int keptTokens = 0;
        int copiedUntil = 0;
        // Tokens are found outside code, but copied from the original: both texts have the same positions.
        Matcher token = MentionConstant.MENTION_TOKEN_PATTERN.matcher(textOutsideCode);
        while (token.find()) {
            String userTarget = token.group(MentionConstant.USER_TARGET_GROUP);
            String entityTypeName = token.group(MentionConstant.ENTITY_TYPE_GROUP);
            // Stays null when there is no text to show for the token.
            String mentionText = null;
            if (MentionConstant.MENTION_EVERYONE.equals(userTarget)
                    || MentionConstant.MENTION_HERE.equals(userTarget)) {
                mentionText = broadcastPrefix + userTarget;
            } else if (userTarget != null) {
                UUID userId = UUID.fromString(userTarget);
                mentionText = mentionTexts.get(new MentionToken(MentionEntityType.USER, userId));
            } else if (entityTypeName != null) {
                MentionEntityType entityType = tokenTargetsByName.get(entityTypeName);
                // A name that no mentionable type has is plain text, so no text is looked up for it.
                if (entityType != null) {
                    UUID entityId = UUID.fromString(token.group(MentionConstant.ENTITY_ID_GROUP));
                    mentionText = mentionTexts.get(new MentionToken(entityType, entityId));
                }
            } else {
                // The older form names no type and always means a ticket.
                UUID ticketId = UUID.fromString(token.group(MentionConstant.LEGACY_TICKET_ID_GROUP));
                mentionText = mentionTexts.get(new MentionToken(MentionEntityType.TICKET, ticketId));
            }
            // A token without a text is copied later, together with the words that follow it.
            if (mentionText == null) {
                keptTokens++;
            } else {
                displayText.append(originalText, copiedUntil, token.start());
                displayText.append(mentionText);
                copiedUntil = token.end();
                replacedTokens++;
            }
        }
        // Copy what follows the last replaced token.
        displayText.append(originalText, copiedUntil, originalText.length());
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, MentionParserLogConstant.MENTION_TEXTS_INSERTED,
                replacedTokens, keptTokens);
        return displayText.toString();
    }
}
