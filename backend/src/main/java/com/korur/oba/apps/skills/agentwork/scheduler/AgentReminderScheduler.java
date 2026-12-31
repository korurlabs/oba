package com.korur.oba.apps.skills.agentwork.scheduler;

// 1. Framework-level
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.skills.agentwork.constant.AgentRunConstant;
import com.korur.oba.apps.skills.agentwork.constant.scheduler.AgentReminderSchedulerLogConstant;
import com.korur.oba.apps.skills.agentwork.dto.AgentWaitingTicket;
import com.korur.oba.apps.skills.agentwork.helper.AgentRunTicketReporter;
import com.korur.oba.apps.skills.agentwork.service.AgentRunQueryService;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.dojo.time.BusinessCalendar;

/**
 * Reminds, each workday morning, the people an agent's work waits for: a plan that waits for a decision, a
 * build that waits for another ticket, a run that failed and waits to be retried or taken over. The first
 * notice of each is easy to miss, so every agent with waiting tickets asks for one reminder under its daily
 * update card through {@link AgentRunTicketReporter#requestReminder}, which lists all its waiting tickets.
 *
 * The job runs at 09:00 in the business zone, {@link BusinessCalendar#ZONE_ID}, not in the UTC zone of the
 * other jobs: the reminder belongs to the team's working day, the same Istanbul day as the daily update card it
 * replies under. An agent whose reminder could not be asked for is logged as an error and the other agents are
 * still reminded; the next workday's run reminds it again. Every instance runs the job, so Kazan posts at most
 * one reminder per agent and day.
 */
@Component
@RequiredArgsConstructor
public class AgentReminderScheduler {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(AgentReminderScheduler.class);

    private final AgentRunQueryService agentRunQueryService;
    private final AgentRunTicketReporter agentRunTicketReporter;
    private final LoggingService loggingService;

    /**
     * Asks for one reminder per agent with waiting tickets, each agent on its own, so one failure stops no
     * other agent's reminder.
     */
    @Scheduled(cron = AgentRunConstant.REMINDER_CRON, zone = BusinessCalendar.ZONE_ID)
    public void remindWaitingTickets() {
        List<AgentWaitingTicket> waitingTickets;
        // Read every ticket that waits for people; when the read fails, nobody is reminded today.
        try {
            waitingTickets = agentRunQueryService.listWaitingTickets();
        } catch (RuntimeException e) {
            // rule-10-no-op -- reason: logged as an error for the alerting on error logs; a scheduled job has no
            // caller to rethrow to, and the next workday's run reads again.
            loggingService.error(LOG_PREFIX, LogLayer.SCHEDULER, AgentReminderSchedulerLogConstant.TICKETS_NOT_READ,
                    e);
            return;
        }
        // One reminder lists all of an agent's waiting tickets, so the tickets are grouped per agent.
        Map<UUID, List<AgentWaitingTicket>> ticketsByAgent = selectWaitingTicketsOfEachAgent(waitingTickets);
        // Count the reminders asked for and the ones that failed, for the run's closing log.
        int requested = 0;
        int failed = 0;
        // Ask for each agent's reminder on its own, so one failure stops no other agent's reminder.
        for (Map.Entry<UUID, List<AgentWaitingTicket>> agentTickets : ticketsByAgent.entrySet()) {
            UUID organizationId = agentTickets.getValue().get(0).organizationId();
            try {
                agentRunTicketReporter.requestReminder(organizationId, agentTickets.getKey(),
                        agentTickets.getValue());
                requested++;
            } catch (RuntimeException e) {
                failed++;
                // rule-10-no-op -- reason: logged as an error for the alerting on error logs; a scheduled job has
                // no caller to rethrow to, the other agents must still be reminded, and the next workday's run
                // reminds this agent again.
                loggingService.error(LOG_PREFIX, LogLayer.SCHEDULER, AgentReminderSchedulerLogConstant.AGENT_FAILED,
                        e, agentTickets.getKey(), organizationId);
            }
        }
        // Record how many tickets and agents the run covered and how many reminders failed, so a missing
        // reminder can be traced to its run.
        loggingService.info(LOG_PREFIX, LogLayer.SCHEDULER, AgentReminderSchedulerLogConstant.RUN_COMPLETED,
                waitingTickets.size(), ticketsByAgent.size(), requested, failed);
    }

    /**
     * The waiting tickets of each agent, agents in the order of their first ticket and each agent's tickets in the
     * listed order; an agent has one organization, so the agent alone is the key.
     */
    private Map<UUID, List<AgentWaitingTicket>> selectWaitingTicketsOfEachAgent(
            List<AgentWaitingTicket> waitingTickets) {
        Map<UUID, List<AgentWaitingTicket>> ticketsByAgent = new LinkedHashMap<>();
        // Put every waiting ticket on its agent's list, keeping the listed order.
        for (AgentWaitingTicket waitingTicket : waitingTickets) {
            List<AgentWaitingTicket> ticketsOfTheAgent = ticketsByAgent.get(waitingTicket.agentUserId());
            // The first waiting ticket of an agent starts that agent's list.
            if (ticketsOfTheAgent == null) {
                ticketsOfTheAgent = new ArrayList<>();
                ticketsByAgent.put(waitingTicket.agentUserId(), ticketsOfTheAgent);
            }
            ticketsOfTheAgent.add(waitingTicket);
        }
        return ticketsByAgent;
    }
}
