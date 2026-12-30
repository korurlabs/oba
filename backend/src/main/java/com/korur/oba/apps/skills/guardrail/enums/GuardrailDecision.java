package com.korur.oba.apps.skills.guardrail.enums;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK

// 4. Internal

/**
 * What a {@link GuardrailType#PERMISSION} guardrail decides for the calls its patterns match. Both providers
 * apply the most restrictive match, deny before ask before allow, so the order the rules are written in
 * never changes a result.
 *
 * Each constant carries the key of the permissions object in .claude/settings.json that holds its
 * patterns.
 */
public enum GuardrailDecision {
    // The call runs without a prompt.
    ALLOW("allow"),
    // The call waits for the user's approval.
    ASK("ask"),
    // The call is refused, whatever the prompt says.
    DENY("deny");

    private final String settingsKey;

    GuardrailDecision(String settingsKey) {
        this.settingsKey = settingsKey;
    }

    /**
     * The key below permissions in .claude/settings.json.
     *
     * @return allow, ask or deny
     */
    public String getSettingsKey() {
        return settingsKey;
    }
}
