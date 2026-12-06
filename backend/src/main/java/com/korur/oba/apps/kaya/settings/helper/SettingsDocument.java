package com.korur.oba.apps.kaya.settings.helper;

// 1. Framework-level

// 2. Third-party
import tools.jackson.databind.JsonNode;

// 3. Java SDK

// 4. Internal

/**
 * The parts of a .claude/settings.json that Kaya reads: the permissions and hooks objects, which Kaya
 * generates from the guardrails, so a source must not write them and a change to them is executable.
 *
 * @param permissions the permissions object as written; null when absent
 * @param hooksNode   the hooks object as written; null when absent
 */
public record SettingsDocument(
        JsonNode permissions,
        JsonNode hooksNode
) {
}
