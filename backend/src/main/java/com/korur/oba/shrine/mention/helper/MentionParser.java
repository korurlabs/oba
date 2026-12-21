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
 * text, and so is a malformed token or one whose type cannot be mentioned.
 *
 * Bigger picture:
 * One grammar serves all of oba, so every app finds the same mentions in the same text. The parser
 * only reads and grants nothing: the IDs it returns are unverified, and every consumer resolves
 * them through {@link com.korur.oba.shrine.mention.provider.MentionProvider#resolveReadable} before
 * it stores or shows anything. It keeps no state between texts, so threads can share it.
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
}
