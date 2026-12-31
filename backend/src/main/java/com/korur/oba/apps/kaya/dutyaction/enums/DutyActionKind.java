package com.korur.oba.apps.kaya.dutyaction.enums;

/**
 * Purpose:
 * Lists the marketing actions that an agent on a standing duty may propose. Mapped by name to
 * kaya_duty_action_kind_enum in PostgreSQL, in its order.
 *
 * Bigger picture:
 * An agent can only propose an action that is on this list, so it never invents one of its own. The first word of a
 * name is the channel that the action belongs to.
 *
 * @docType STANDARD
 * @author oba-agent-1
 * @since 2026-12-31
 * @updated 2026-12-31
 */
public enum DutyActionKind {

    // Pauses a running advertising campaign.
    ADS_CAMPAIGN_PAUSE,

    // Pauses a tag, so that it no longer fires on the website.
    TAGS_TAG_PAUSE,

    // Publishes a post on a social media channel.
    SOCIAL_POST_PUBLISH
}
