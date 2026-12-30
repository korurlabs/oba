package com.korur.oba.shrine.agent.event;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.UUID;

// 4. Internal
import com.korur.oba.shrine.agent.constant.AgentConstant;

/**
 * Purpose:
 * Asks for one notice about an agent's duty, so that the person named for the duty hears about it and can act.
 *
 * Bigger picture:
 * Kazan posts the notice in the agent's name, as a reply under the agent's message of the day in the organization's
 * Updates channel (its daily update card, or a plain message when it has no card), and mentions the person. The
 * publisher knows nothing of Kazan; this event is all they share.
 * {@link com.korur.oba.apps.kazan.dailyupdate.listener.AgentDutyNoticeListener} handles it synchronously, inside the
 * publisher's call, so a notice that cannot be posted reaches the publisher as an exception. A notice id gets one
 * notice: the same event again adds no second mention.
 *
 * Rules for a publisher:
 * - Always pass the notice id. A null one is refused with an {@link IllegalArgumentException}, because without it all
 *   such notices of an agent would count as one, and only the first would be posted.
 * - The notice id names one occurrence: a run, or a duty and a day. Never pass the id of a duty or an agent alone. A
 *   reused id posts nothing and raises no error, so every notice after the first would be lost unseen.
 * - Publish outside a transaction, or let the exception escape. The notice joins an open transaction and marks it
 *   rollback-only when it fails, so a publisher that catches the exception inside its transaction loses its own
 *   writes at the commit.
 * - Pass a constant as recipientLabel, never user text. Mention tokens are neutralised in the text, not in the
 *   label, so a label with user text could mention anybody.
 * - Every reader of the Updates channel sees the text, so it holds no duty name, goal or workflow, no failure
 *   detail and no session link.
 *
 * @docType STANDARD
 * @author oba-agent-1
 * @since 2026-12-29
 * @updated 2026-12-30
 * @param organizationId  organization of the agent and its duty
 * @param noticeId        the one occurrence the notice is about; it gets one notice
 * @param agentUserId     the agent that posts the notice, in its own name
 * @param text            what the person must know or do, readable by the whole channel
 * @param recipientLabel  why the person is named; it leads the line that mentions them
 * @param recipientUserId the person who must act, mentioned in the notice
 */
public record AgentDutyNoticeRequestedEvent(UUID organizationId,
                                            UUID noticeId,
                                            UUID agentUserId,
                                            String text,
                                            String recipientLabel,
                                            UUID recipientUserId) {

    public AgentDutyNoticeRequestedEvent {
        // An id gets one notice, so a notice without an id would be taken for a repeat of another one
        if (noticeId == null) {
            throw new IllegalArgumentException(AgentConstant.DUTY_NOTICE_ID_MISSING);
        }
    }
}
