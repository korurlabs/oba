package com.korur.oba.apps.skills.agentwork.constant.helper;

/**
 * Log messages of the chat inputs people give agents. They never hold the input's text, which is a person's own
 * words.
 *
 * Kept final with a private constructor to prevent instantiation or extension.
 */
public final class SkillsAgentChatInputWriterLogConstant {

    private SkillsAgentChatInputWriterLogConstant() {
        // Private constructor to prevent instantiation
    }

    public static final String CHAT_INPUT_KEPT =
            "Chat input kept: organizationId={}, ticketId={}, chatMessageId={}, authorUserId={}";
    public static final String CHAT_INPUT_FORGOTTEN =
            "Chat input of a changed chat message removed: chatMessageId={}, removed={}";
}
