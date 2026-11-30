package com.korur.oba.apps.kazan.pullrequestapproval.enums;

/**
 * The GitHub pull request delivery that recorded a pusher. Both name the
 * account that put the head commit there, which GitHub reports as the
 * delivery's sender and which the account cannot choose.
 */
public enum PullRequestPusherAction {

    // The pull request was opened; the sender opened it.
    OPENED,

    // New commits reached the head branch; the sender pushed them.
    SYNCHRONIZE
}
