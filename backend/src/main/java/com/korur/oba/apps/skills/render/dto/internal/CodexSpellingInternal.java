package com.korur.oba.apps.skills.render.dto.internal;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.List;

// 4. Internal
import com.korur.oba.apps.skills.render.helper.CodexFiles;

/**
 * What OpenAI Codex gets for one guardrail pattern in the files {@link CodexFiles} writes: its
 * entries, or none and the reason the pattern is not mapped.
 *
 * @param entries the Codex entries of the pattern, empty when it is not mapped
 * @param reason  why the pattern is not mapped; null when it is
 */
public record CodexSpellingInternal(List<String> entries, String reason) {
}
