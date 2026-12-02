package com.korur.oba.apps.kazan.ticket.helper;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.EnumSet;
import java.util.Set;

// 4. Internal
import com.korur.oba.apps.kazan.ticket.enums.TicketStatus;
import com.korur.oba.shrine.agent.enums.AgentTicketStage;

/**
 * Translates between a ticket's status and the stage agent work knows it by. Both enums carry the same
 * names, so the translation is by name, and this is the only place that does it: a status added to one
 * enum and not the other fails here at once rather than in an agent's run.
 */
public final class AgentTicketStageMapper {

    private AgentTicketStageMapper() {
        // Private constructor to prevent instantiation
    }

    /**
     * @param status a ticket's status
     * @return the stage of the same name
     */
    public static AgentTicketStage toStage(TicketStatus status) {
        return AgentTicketStage.valueOf(status.name());
    }

    /**
     * @param stage a stage named by agent work
     * @return the ticket status of the same name
     */
    public static TicketStatus toStatus(AgentTicketStage stage) {
        return TicketStatus.valueOf(stage.name());
    }

    /**
     * @param stages stages named by agent work
     * @return the ticket statuses of the same names
     */
    public static Set<TicketStatus> toStatuses(Set<AgentTicketStage> stages) {
        Set<TicketStatus> statuses = EnumSet.noneOf(TicketStatus.class);
        for (AgentTicketStage stage : stages) {
            statuses.add(toStatus(stage));
        }
        return statuses;
    }
}
