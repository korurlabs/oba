package com.korur.oba.apps.skills.settings.dto.internal;

// 1. Framework-level

// 2. Third-party
import tools.jackson.databind.JsonNode;

// 3. Java SDK

// 4. Internal

/**
 * The parts of a .claude/settings.json that Skills reads: the permissions and hooks objects, which Skills
 * generates from the guardrails, so a source must not write them and a change to them is executable.
 *
 * @param permissions the permissions object as written; null when absent
 * @param hooksNode   the hooks object as written; null when absent
 */
public record SettingsDocumentInternal(
        JsonNode permissions,
        JsonNode hooksNode
) {
}
