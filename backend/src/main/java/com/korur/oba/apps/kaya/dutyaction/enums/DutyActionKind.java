package com.korur.oba.apps.kaya.dutyaction.enums;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.Set;

// 4. Internal

/**
 * Purpose:
 * Lists the marketing actions that an agent on a standing duty may propose. Mapped by name to
 * kaya_duty_action_kind_enum in PostgreSQL, in its order.
 *
 * Bigger picture:
 * An agent can only propose an action that is on this list, so it never invents one of its own. The first word of a
 * name is the channel that the action belongs to.
 *
 * Each kind takes exactly the value names given with it: none may be missing, none may be added, and upper and lower
 * case count as different. A new kind can not be added without its names.
 *
 * @docType STANDARD
 * @author oba-agent-1
 * @since 2026-12-31
 * @updated 2026-12-31
 */
public enum DutyActionKind {

    // Pauses a running advertising campaign.
    ADS_CAMPAIGN_PAUSE(Set.of("campaign")),

    // Pauses a tag, so that it no longer fires on the website.
    TAGS_TAG_PAUSE(Set.of("tag")),

    // Publishes a post on a social media channel.
    SOCIAL_POST_PUBLISH(Set.of("network", "text"));

    private final Set<String> valueNames;

    DutyActionKind(Set<String> valueNames) {
        this.valueNames = valueNames;
    }

    /**
     * Purpose:
     * The names of the values that a proposed action of this kind takes, no more and no fewer.
     *
     * Bigger picture:
     * A proposal with any other set of names is refused.
     *
     * @docType STANDARD
     * @author oba-agent-1
     * @since 2026-12-31
     * @updated 2026-12-31
     *
     * @return the value names, which can not be changed
     */
    public Set<String> valueNames() {
        return valueNames;
    }
}
