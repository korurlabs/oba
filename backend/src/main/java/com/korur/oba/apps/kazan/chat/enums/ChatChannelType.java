package com.korur.oba.apps.kazan.chat.enums;

/**
 * Defines how a chat channel behaves. The type is set when the channel is
 * created and never changes, because a channel's content is shaped by it.
 */
public enum ChatChannelType {

    // A channel of written messages, threads and files.
    TEXT,

    // A channel people talk in by voice, camera and screen share; it holds no messages.
    VOICE
}
