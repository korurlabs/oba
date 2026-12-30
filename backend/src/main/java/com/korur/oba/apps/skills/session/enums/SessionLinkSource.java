package com.korur.oba.apps.skills.session.enums;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK

// 4. Internal

/**
 * Who added a session link: the recorder, from the events and the summary, a user by hand, or Skills
 * from the agent run the session works on, which names the run's ticket.
 */
public enum SessionLinkSource {
    RECORDER,
    MANUAL,
    AGENT_RUN
}
