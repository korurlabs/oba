package com.korur.oba.apps.skills.machine.constant.listener;

/**
 * Log messages of the listener that ends an agent's Skills machines when the agent loses Skills. They carry
 * ids and counts only, never a token.
 * Kept final with a private constructor to prevent instantiation or extension.
 */
public final class MachineAccessListenerLogConstant {

    private MachineAccessListenerLogConstant() {
    }

    public static final String AGENT_SKILLS_LOST_MACHINES_RETIRED =
            "Agent lost Skills, its machines are retired: organizationId={}, userId={}, retiredMachines={}";
}
