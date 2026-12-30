package com.korur.oba.apps.skills.plan.enums;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK

// 4. Internal

/**
 * What a plan is: SPEC is a spec file of a repository, identified by its repository-relative path and
 * shared by every session that edits it; SESSION is the plan of one session, at most one per session;
 * AGENT is the plan the agent runs of one ticket propose, at most one per ticket, which a person must
 * approve before an agent builds it.
 */
public enum PlanKind {
    SPEC,
    SESSION,
    AGENT
}
