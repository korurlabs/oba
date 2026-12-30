package com.korur.oba.shrine.agent.service;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.UUID;

// 4. Internal
import com.korur.oba.shrine.identity.entity.User;

/**
 * The write the ticket app (Kazan) makes of agent work when a person asks something of an agent in its thread in
 * the Updates channel: the reply is kept for the ticket it names, and every later plan run of that ticket reads it.
 * A build or fix run never reads it, so a reply reaches code only inside a plan a person approved.
 *
 * The inputs and the briefs that serve them live in agent work (Skills), and the two apps never import each other's
 * packages. This interface sits in shrine, which both may use, so Skills implements it as a Spring bean,
 * {@link com.korur.oba.apps.skills.agentwork.helper.SkillsAgentChatInputWriter}, and Kazan calls it without knowing
 * Skills. Kazan decides who may give input and for which ticket; this write only stores and removes it.
 */
public interface AgentChatInputWriter {

    /**
     * Keeps a person's reply as input for the next plan runs of a ticket. It joins the caller's transaction, so the
     * input and the agent's answer in the thread are stored together or not at all.
     *
     * @param person         the person who wrote the reply
     * @param organizationId the organization of the ticket and the chat
     * @param ticketId       the ticket the reply is about
     * @param chatMessageId  the chat message of the reply; one input is kept per message
     * @param text           the reply as the chat message holds it, at most 2000 characters
     */
    void keep(User person, UUID organizationId, UUID ticketId, UUID chatMessageId, String text);

    /**
     * Removes the input kept from a chat message, because the message was edited or deleted and the thread no
     * longer shows the text a plan would read. Does nothing when no input was kept from it.
     *
     * @param chatMessageId the chat message that changed
     */
    void forget(UUID chatMessageId);
}
