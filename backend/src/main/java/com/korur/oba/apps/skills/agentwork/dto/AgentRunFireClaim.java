package com.korur.oba.apps.skills.agentwork.dto;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.UUID;

// 4. Internal

/**
 * A queued run claimed for one fire, with the text the routine receives.
 *
 * @param runId    the run
 * @param fireText the fire text: the format version, the run id, its kind and the ticket key, as JSON
 */
public record AgentRunFireClaim(UUID runId, String fireText) {
}
