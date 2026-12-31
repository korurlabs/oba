package com.korur.oba.apps.skills.plan.enums;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK

// 4. Internal

/**
 * The verdict the reviewer agent gives on the latest version of an {@link PlanKind#AGENT} plan. Each name is the
 * {@link PlanFeedbackDecision} it is stored as, so the verdict becomes feedback like an admin's decision.
 *
 * Every review of the reviewer agent is a verdict, so there is no comment: a {@link PlanFeedbackDecision#COMMENT}
 * decides nothing and would leave the plan waiting with no person told to look at it.
 */
public enum AgentPlanReviewDecision {

    // Approves the version, which queues the agent's build run.
    APPROVE,

    // Sends the version back with the reviewer's comment, which queues the agent's next plan run.
    REQUEST_CHANGES
}
