package com.korur.oba.apps.skills.validation.dto.internal;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK

// 4. Internal
import com.korur.oba.apps.skills.validation.helper.CompositionRules;

/**
 * One HOOK guardrail a composition delivers and the script it runs, as the caller composed it, so
 * {@link CompositionRules} can check that the script is delivered without reading the guardrail itself.
 *
 * @param guardrailPath    the guardrail's path, such as .agents/rules/guardrails/attribution.md
 * @param scriptPath       the script's path, such as .agents/hooks/pre-bash-attribution.sh
 * @param scriptExecutable whether the composition delivers the script as an EXECUTABLE file
 */
public record HookRegistrationInternal(String guardrailPath, String scriptPath, boolean scriptExecutable) {
}
