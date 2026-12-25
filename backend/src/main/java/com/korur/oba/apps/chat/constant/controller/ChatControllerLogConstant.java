package com.korur.oba.apps.chat.constant.controller;

/**
 * Log message constants for the chat controllers: channels, messages, reactions, pins,
 * search, unread counts, threads and typing frames.
 */
public final class ChatControllerLogConstant {

    private ChatControllerLogConstant() {
        // Private constructor to prevent instantiation
    }

    public static final String CHAT_CHANNEL_MESSAGES_LIST_REQUEST = "Received request to list channel messages";
    public static final String CHAT_CHANNEL_MESSAGES_LIST_COMPLETED = "List channel messages request completed";

    public static final String CHAT_MESSAGE_GET_REQUEST = "Received request to get chat message";
    public static final String CHAT_MESSAGE_GET_COMPLETED = "Get chat message request completed";

    public static final String CHAT_MESSAGE_CREATE_REQUEST = "Received request to send chat message";
    public static final String CHAT_MESSAGE_CREATE_COMPLETED = "Send chat message request completed";

    public static final String CHAT_MESSAGE_EDIT_REQUEST = "Received request to edit chat message";
    public static final String CHAT_MESSAGE_EDIT_COMPLETED = "Edit chat message request completed";

    public static final String CHAT_MESSAGE_DELETE_REQUEST = "Received request to delete chat message";
    public static final String CHAT_MESSAGE_DELETE_COMPLETED = "Delete chat message request completed";

    public static final String CHAT_REACTION_ADD_REQUEST = "Received request to add chat reaction";
    public static final String CHAT_REACTION_ADD_COMPLETED = "Add chat reaction request completed";

    public static final String CHAT_REACTION_REMOVE_REQUEST = "Received request to remove chat reaction";
    public static final String CHAT_REACTION_REMOVE_COMPLETED = "Remove chat reaction request completed";

    public static final String CHAT_MESSAGE_PIN_REQUEST = "Received request to pin chat message";
    public static final String CHAT_MESSAGE_PIN_COMPLETED = "Pin chat message request completed";

    public static final String CHAT_MESSAGE_UNPIN_REQUEST = "Received request to unpin chat message";
    public static final String CHAT_MESSAGE_UNPIN_COMPLETED = "Unpin chat message request completed";

    public static final String CHAT_PINS_LIST_REQUEST = "Received request to list pinned chat messages";
    public static final String CHAT_PINS_LIST_COMPLETED = "List pinned chat messages request completed";

    public static final String CHAT_SEARCH_REQUEST = "Received request to search chat messages";
    public static final String CHAT_SEARCH_COMPLETED = "Search chat messages request completed";

    public static final String CHAT_MEMBERS_LIST_REQUEST = "Received request to list chat members";
    public static final String CHAT_MEMBERS_LIST_COMPLETED = "List chat members request completed";

    public static final String CHAT_UNREAD_GET_REQUEST = "Received request to get chat unread counts";
    public static final String CHAT_UNREAD_GET_COMPLETED = "Get chat unread counts request completed";

    public static final String CHAT_READ_STATE_UPDATE_REQUEST = "Received request to mark chat read";
    public static final String CHAT_READ_STATE_UPDATE_COMPLETED = "Mark chat read request completed";

    public static final String CHAT_READ_RECEIPTS_GET_REQUEST = "Received request to get chat read receipts";
    public static final String CHAT_READ_RECEIPTS_GET_COMPLETED = "Get chat read receipts request completed";

    public static final String CHAT_THREAD_CREATE_REQUEST = "Received request to create chat thread";
    public static final String CHAT_THREAD_CREATE_COMPLETED = "Create chat thread request completed";

    public static final String CHAT_THREADS_LIST_REQUEST = "Received request to list chat threads";
    public static final String CHAT_THREADS_LIST_COMPLETED = "List chat threads request completed";

    public static final String CHAT_THREAD_GET_REQUEST = "Received request to get chat thread";
    public static final String CHAT_THREAD_GET_COMPLETED = "Get chat thread request completed";

    public static final String CHAT_THREAD_UPDATE_REQUEST = "Received request to update chat thread";
    public static final String CHAT_THREAD_UPDATE_COMPLETED = "Update chat thread request completed";

    public static final String CHAT_THREAD_STATUS_UPDATE_REQUEST = "Received request to change chat thread status";
    public static final String CHAT_THREAD_STATUS_UPDATE_COMPLETED = "Change chat thread status request completed";

    public static final String CHAT_THREAD_MESSAGES_LIST_REQUEST = "Received request to list chat thread messages";
    public static final String CHAT_THREAD_MESSAGES_LIST_COMPLETED = "List chat thread messages request completed";

    public static final String CHAT_THREAD_JOIN_REQUEST = "Received request to join chat thread";
    public static final String CHAT_THREAD_JOIN_COMPLETED = "Join chat thread request completed";

    public static final String CHAT_THREAD_LEAVE_REQUEST = "Received request to leave chat thread";
    public static final String CHAT_THREAD_LEAVE_COMPLETED = "Leave chat thread request completed";

    public static final String CHAT_TYPING_THROTTLED = "Chat typing frame dropped: sent within the minimum interval. sessionId={}";
    public static final String CHAT_TYPING_REFUSED = "Chat typing frame dropped: refused by the access, channel or thread check. userId={}, organizationId={}, errorCode={}, errorValues={}";
    public static final String CHAT_TYPING_BODY_UNREADABLE = "Chat typing frame dropped: unreadable body. userId={}, organizationId={}, reason={}";

    public static final String CHAT_CHANNELS_LIST_REQUEST = "Received request to list chat channels";
    public static final String CHAT_CHANNELS_LIST_COMPLETED = "List chat channels request completed";
    public static final String CHAT_CHANNEL_LATEST_MESSAGES_REQUEST =
            "Received request to list the newest message of each chat channel";
    public static final String CHAT_CHANNEL_LATEST_MESSAGES_COMPLETED =
            "List the newest message of each chat channel request completed";
    public static final String CHAT_CHANNEL_CREATE_REQUEST = "Received request to create chat channel";
    public static final String CHAT_CHANNEL_CREATE_COMPLETED = "Create chat channel request completed";
    public static final String CHAT_CHANNEL_UPDATE_REQUEST = "Received request to update chat channel";
    public static final String CHAT_CHANNEL_UPDATE_COMPLETED = "Update chat channel request completed";
    public static final String CHAT_CHANNEL_DELETE_REQUEST = "Received request to delete chat channel";
    public static final String CHAT_CHANNEL_DELETE_COMPLETED = "Delete chat channel request completed";

    public static final String CHAT_MESSAGE_FORWARD_REQUEST = "Received request to forward a chat message";
    public static final String CHAT_MESSAGE_FORWARD_COMPLETED = "Forward chat message request completed";

    // ── Direct messages ──────────────────────────────────────────────────────
    public static final String CHAT_DIRECT_LIST_REQUEST = "Received request to list direct conversations";
    public static final String CHAT_DIRECT_LIST_COMPLETED = "List direct conversations request completed";
    public static final String CHAT_DIRECT_GET_REQUEST = "Received request to get a direct conversation";
    public static final String CHAT_DIRECT_GET_COMPLETED = "Get direct conversation request completed";
    public static final String CHAT_DIRECT_OPEN_REQUEST = "Received request to open a direct message";
    public static final String CHAT_DIRECT_OPEN_COMPLETED = "Open direct message request completed";
    public static final String CHAT_GROUP_CREATE_REQUEST = "Received request to create a group chat";
    public static final String CHAT_GROUP_CREATE_COMPLETED = "Create group chat request completed";
    public static final String CHAT_GROUP_UPDATE_REQUEST = "Received request to rename a group chat";
    public static final String CHAT_GROUP_UPDATE_COMPLETED = "Rename group chat request completed";
    public static final String CHAT_GROUP_MEMBERS_ADD_REQUEST = "Received request to add group chat members";
    public static final String CHAT_GROUP_MEMBERS_ADD_COMPLETED = "Add group chat members request completed";
    public static final String CHAT_GROUP_MEMBER_REMOVE_REQUEST = "Received request to remove a group chat member";
    public static final String CHAT_GROUP_MEMBER_REMOVE_COMPLETED = "Remove group chat member request completed";
    public static final String CHAT_GROUP_LEAVE_REQUEST = "Received request to leave a group chat";
    public static final String CHAT_GROUP_LEAVE_COMPLETED = "Leave group chat request completed";
    public static final String CHAT_GROUP_DELETE_REQUEST = "Received request to delete a group chat";
    public static final String CHAT_GROUP_DELETE_COMPLETED = "Delete group chat request completed";

    public static final String CHAT_VOICE_TOKEN_REQUEST = "Received request to join a voice channel";
    public static final String CHAT_VOICE_TOKEN_COMPLETED = "Join voice channel request completed";
    public static final String CHAT_VOICE_PARTICIPANTS_REQUEST = "Received request to list voice channel participants";
    public static final String CHAT_VOICE_PARTICIPANTS_COMPLETED = "List voice channel participants request completed";
    public static final String CHAT_VOICE_WEBHOOK_REQUEST = "Received LiveKit webhook {}";
    public static final String CHAT_VOICE_WEBHOOK_COMPLETED = "LiveKit webhook {} handled";

    // ── Spaces ───────────────────────────────────────────────────────────────
    public static final String CHAT_SPACES_LIST_REQUEST = "Received request to list chat spaces";
    public static final String CHAT_SPACES_LIST_COMPLETED = "List chat spaces request completed";
    public static final String CHAT_SPACE_CREATE_REQUEST = "Received request to create a chat space";
    public static final String CHAT_SPACE_CREATE_COMPLETED = "Create chat space request completed";
    public static final String CHAT_SPACE_UPDATE_REQUEST = "Received request to rename chat space {}";
    public static final String CHAT_SPACE_UPDATE_COMPLETED = "Rename chat space {} request completed";
    public static final String CHAT_SPACE_DELETE_REQUEST = "Received request to delete chat space {}";
    public static final String CHAT_SPACE_DELETE_COMPLETED = "Delete chat space {} request completed";
    public static final String CHAT_SPACE_MEMBERS_ADD_REQUEST = "Received request to add members to chat space {}";
    public static final String CHAT_SPACE_MEMBERS_ADD_COMPLETED = "Add members to chat space {} request completed";
    public static final String CHAT_SPACE_MEMBER_REMOVE_REQUEST = "Received request to remove user {} from chat space {}";
    public static final String CHAT_SPACE_MEMBER_REMOVE_COMPLETED = "Remove user {} from chat space {} request completed";
    public static final String CHAT_SPACE_ORGANIZATION_GROUPS_ADD_REQUEST = "Received request to assign organization groups to chat space {}";
    public static final String CHAT_SPACE_ORGANIZATION_GROUPS_ADD_COMPLETED = "Assign organization groups to chat space {} request completed";
    public static final String CHAT_SPACE_ORGANIZATION_GROUP_REMOVE_REQUEST = "Received request to unassign organization group {} from chat space {}";
    public static final String CHAT_SPACE_ORGANIZATION_GROUP_REMOVE_COMPLETED = "Unassign organization group {} from chat space {} request completed";
    public static final String CHAT_SPACES_ORDER_REQUEST = "Received request to order chat spaces";
    public static final String CHAT_SPACES_ORDER_COMPLETED = "Order chat spaces request completed";
    public static final String CHAT_SPACE_LAYOUT_REQUEST = "Received request to arrange chat space {}";
    public static final String CHAT_SPACE_LAYOUT_COMPLETED = "Arrange chat space {} request completed";
    public static final String CHAT_SPACE_GROUP_CREATE_REQUEST = "Received request to create a group in chat space {}";
    public static final String CHAT_SPACE_GROUP_CREATE_COMPLETED = "Create a group in chat space {} request completed";
    public static final String CHAT_SPACE_GROUP_UPDATE_REQUEST = "Received request to rename chat space group {}";
    public static final String CHAT_SPACE_GROUP_UPDATE_COMPLETED = "Rename chat space group {} request completed";
    public static final String CHAT_SPACE_GROUP_DELETE_REQUEST = "Received request to delete chat space group {}";
    public static final String CHAT_SPACE_GROUP_DELETE_COMPLETED = "Delete chat space group {} request completed";
}
