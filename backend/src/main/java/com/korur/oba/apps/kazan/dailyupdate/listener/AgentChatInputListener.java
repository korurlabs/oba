package com.korur.oba.apps.kazan.dailyupdate.listener;

// 1. Framework-level
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK

// 4. Internal
import com.korur.oba.apps.kazan.chat.event.ChatPushRequestedEvent;
import com.korur.oba.apps.kazan.dailyupdate.service.DailyUpdateService;
import com.korur.oba.connect.push.enums.PushKind;
import com.korur.oba.connect.routine.core.constant.RoutineConstant;

/**
 * Hands a person's mention of an agent in the agent's thread to {@link DailyUpdateService#takeInputForAgent},
 * which keeps the reply as input for the agent's next plan of one ticket and posts the agent's answer.
 *
 * It listens to {@link ChatPushRequestedEvent}, because the chat resolves every mentioned user, agents included,
 * as a {@link PushKind#MENTION} recipient while the message is sent; devices and push settings are read only by
 * {@link com.korur.oba.apps.kazan.chat.listener.ChatPushListener}. Only a new message publishes the event, so an
 * edit starts nothing here. Messages outside a thread, and thread messages that mention nobody, are left alone;
 * the service checks the rest: the Updates channel, a thread under an agent's message, a person as the author and
 * a mention of that agent.
 *
 * It runs after the send commits and on the routine executor, so a rolled-back send keeps nothing and the sender
 * never waits for the agent's answer. It catches nothing: an error, such as an agent that may no longer write in
 * Kazan, leaves the listener, and Spring's handler for an async method that returns nothing,
 * {@link org.springframework.aop.interceptor.SimpleAsyncUncaughtExceptionHandler}, logs it at error with its stack
 * trace. The person's reply stays as sent.
 */
@Component
@RequiredArgsConstructor
public class AgentChatInputListener {

    private final DailyUpdateService dailyUpdateService;

    /**
     * Passes a mention in a thread to the daily update service, which decides whether it is input for an agent.
     *
     * @param event the committed send of a chat message that calls on users
     */
    @Async(RoutineConstant.EXECUTOR_BEAN_NAME)
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onChatPushRequested(ChatPushRequestedEvent event) {
        // Only a mention in a thread can address an agent in its thread.
        if (!isMentionInAThread(event)) {
            return;
        }
        dailyUpdateService.takeInputForAgent(event.organizationId(), event.messageId(), event.text());
    }

    /**
     * Whether the message sits in a thread and mentions at least one user directly.
     */
    private static boolean isMentionInAThread(ChatPushRequestedEvent event) {
        return event.threadId() != null && event.recipients().containsValue(PushKind.MENTION);
    }
}
