package com.korur.oba.apps.kazan.agentrun.dto;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.agentrun.enums.AgentRunKind;

/**
 * The text a routine fire carries, serialised as JSON. The session treats it as untrusted data and
 * acts only on a run that oba confirms belongs to the caller and is QUEUED.
 *
 * @param v      the format version
 * @param runId  the run
 * @param kind   the run kind
 * @param ticket the ticket key
 */
public record AgentRunFireText(int v, UUID runId, AgentRunKind kind, String ticket) {
}
