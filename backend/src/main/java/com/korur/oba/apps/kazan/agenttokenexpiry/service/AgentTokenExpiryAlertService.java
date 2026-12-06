package com.korur.oba.apps.kazan.agenttokenexpiry.service;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK

// 4. Internal
import com.korur.oba.dojo.security.token.entity.ApiToken;

/**
 * Command service for the alerts that an agent's token ends soon.
 */
public interface AgentTokenExpiryAlertService {

    /**
     * Raises one incident that an agent's token ends soon, naming the agent, its owner, the kind
     * of token and its end, unless the token raised one before. The caller chooses which tokens
     * end soon.
     *
     * The token is recorded and the incident reported in one transaction, so an incident that
     * could not be reported leaves no record and is tried again on the next call, and a second
     * instance that sees the same token waits for this one and then raises nothing. A failed
     * report is thrown to the caller.
     *
     * @param token an unrevoked token whose user is an agent
     * @return true when this call raised the incident, false when the token raised one before
     */
    boolean raiseAlert(ApiToken token);
}
