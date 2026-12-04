package com.korur.oba.apps.kazan.chat.enums;

/**
 * The kind of a {@link ChatChannelVisibility#DIRECT} channel.
 */
public enum ChatDirectKind {

    // A conversation of two people; one per pair and organization, without a
    // name, an owner who manages it, or a way to leave or delete it.
    ONE_TO_ONE,

    // A group chat of 3 to 32 people with an optional name. Its creator owns
    // it: only the owner adds, removes, renames and deletes. Anyone may leave.
    GROUP
}
