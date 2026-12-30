package com.korur.oba.apps.skills.session.dto.internal;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK

// 4. Internal
import com.korur.oba.apps.skills.session.enums.SessionSkillUseSource;
import com.korur.oba.apps.skills.session.helper.SessionActivityDeriver;

/**
 * One use of a skill in a session's events, as {@link SessionActivityDeriver} reads it before it
 * counts the uses per skill.
 *
 * @param name   the skill's name
 * @param source how the skill was used
 * @param at     the event's timestamp as the event wrote it; null when it has none
 */
public record SessionSkillUseInternal(String name, SessionSkillUseSource source, String at) {
}
