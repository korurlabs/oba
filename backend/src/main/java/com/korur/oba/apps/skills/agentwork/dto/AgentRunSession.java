package com.korur.oba.apps.skills.agentwork.dto;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK

// 4. Internal

/**
 * The Skills session that recorded an agent run's session on the web, and whether the run waits for a person
 * there.
 *
 * @param skillsSessionId the Claude Code session id of the Skills session
 * @param waiting       whether the run is RUNNING and its session finished its turn and has not ended, so
 *                      the agent stopped to wait for an answer
 */
public record AgentRunSession(String skillsSessionId, boolean waiting) {
}
