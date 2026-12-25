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

    public static final String CHAT_ONLINE_READERS_FINDING = "Finding the online readers of chat channel {}";
    public static final String CHAT_ONLINE_READERS_FOUND = "Found the online readers of chat channel {}: readers={}";
    public static final String CHAT_CHANGED_CHANNEL_FINDING = "Finding changed chat channel {}: visibility={}";
    public static final String CHAT_CHANGED_CHANNEL_FOUND = "Found changed chat channel {}: found={}";
    public static final String CHAT_CHANNEL_CHANGE_RECIPIENTS_FINDING =
            "Finding the recipients of the change of chat channel {}: type={}";
    public static final String CHAT_CHANNEL_CHANGE_RECIPIENTS_FOUND =
            "Found the recipients of the change of chat channel {}: recipients={}";
    public static final String CHAT_QUEUE_READERS_FINDING = "Finding the queue readers of a chat channel: found={}";
    public static final String CHAT_QUEUE_READERS_FOUND = "Found the queue readers of a chat channel: readers={}";
    public static final String CHAT_READERS_SIGNAL_PUBLISHING =
            "Publishing chat signal {} of {} to the channel's readers: organizationWide={}";
    public static final String CHAT_READERS_SIGNAL_PUBLISHED =
            "Published chat signal {} of {} to the channel's readers: recipients={}";
    public static final String CHAT_SPACE_CHANGE_SIGNALING =
            "Signaling the change of chat space {}: type={}";
    public static final String CHAT_SPACE_CHANGE_SIGNALED =
            "Signaled the change of chat space {}: recipients={}";
    public static final String CHAT_SPACE_CHANGE_RECIPIENTS_FINDING =
            "Finding the recipients of the change of chat space {}: type={}";
    public static final String CHAT_SPACE_CHANGE_RECIPIENTS_FOUND =
            "Found the recipients of the change of chat space {}: recipients={}";
    public static final String CHAT_SPACE_ACCESS_LOSERS_SELECTING =
            "Selecting the users the change of chat space {} may have cut off: type={}";
    public static final String CHAT_SPACE_ACCESS_LOSERS_SELECTED =
            "Selected the users the change of chat space {} may have cut off: users={}";
    public static final String CHAT_SPACE_GROUP_MEMBERS_CHANGE_RECEIVED =
            "Applying the member change of organization group {} to chat spaces: joined={}, left={}";
    public static final String CHAT_SPACE_GROUP_MEMBERS_CHANGE_HANDLED =
            "Applied the member change of organization group {} to chat spaces";
    public static final String CHAT_SPACE_ACCESS_REVALIDATING =
            "Checking again the subscriptions the change of chat space {} may end: type={}";
    public static final String CHAT_SPACE_ACCESS_REVALIDATED =
            "Checked again the subscriptions the change of chat space {} may end: ended={}";
}
