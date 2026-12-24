package com.korur.oba.apps.chat.constant.listener;

/**
 * Log message constants of the chat event listeners. No message carries the message text, a name,
 * the conversation or a path. The inbox messages leave out the organization, which is in the logging context
 * of their lines.
 * Kept final with a private constructor to prevent instantiation or extension.
 */
public final class ChatListenerLogConstant {

    private ChatListenerLogConstant() {
        // Private constructor to prevent instantiation
    }

    public static final String CHAT_PUSH_RECIPIENTS_WITHOUT_APP_SKIPPED = "Chat push skipped recipients without access to the conversation's app: organizationId={}, messageId={}, skipped={}, remaining={}";

    public static final String CHAT_INBOX_NOTIFYING = "Notifying the inboxes of chat message {}: recipients={}";
    public static final String CHAT_INBOX_NOTIFIED =
            "Notified the inboxes of chat message {}: mentioned={}, reviewers={}";

    public static final String CHAT_INBOX_RECIPIENTS_SELECTING =
            "Selecting the mentioned people and reviewers of chat message {}: recipients={}";
    public static final String CHAT_INBOX_RECIPIENTS_SELECTED =
            "Selected the mentioned people and reviewers of chat message {}: selected={}";

    public static final String CHAT_INBOX_KIND_SELECTING =
            "Selecting the people with Kazan access of chat message {}: kind={}, withAccess={}";
    public static final String CHAT_INBOX_KIND_SELECTED =
            "Selected the people with Kazan access of chat message {}: kind={}, selected={}";

    public static final String CHAT_INBOX_PATH_BUILDING = "Building the notification path of chat message {}";
    public static final String CHAT_INBOX_PATH_BUILT = "Built the notification path of chat message {}: length={}";

    public static final String CHAT_INBOX_KIND_NOTIFYING =
            "Handing the people of chat message {} to the inbox: kind={}, people={}";
    public static final String CHAT_INBOX_KIND_NOTIFIED =
            "Handed the people of chat message {} to the inbox: kind={}, people={}";
    public static final String CHAT_INBOX_KIND_SKIPPED =
            "Nobody to notify of chat message {}, the inbox is not asked: kind={}";
}
