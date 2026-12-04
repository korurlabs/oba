package com.korur.oba.apps.kazan.chat.enums;

/**
 * Defines who reads a chat channel.
 */
public enum ChatChannelVisibility {

    // Every active member of the organization reads the channel.
    PUBLIC,

    // Only the users on the channel's member list read the channel.
    PRIVATE,
    // A direct message or a group chat: only its members read it, and it never
    // shows in the channel list, not even to owners and admins. Only the
    // direct message endpoints manage it; see ChatDirectKind.
    DIRECT
}
