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
import com.korur.oba.apps.kazan.chat.event.ChatMessageChangedEvent;
import com.korur.oba.apps.kazan.chat.event.ChatPushRequestedEvent;
import com.korur.oba.apps.kazan.dailyupdate.service.DailyUpdateService;
import com.korur.oba.connect.push.enums.PushKind;
import com.korur.oba.connect.routine.core.constant.RoutineConstant;

/**
 * Hands a person's mention of an agent in the agent's thread to {@link DailyUpdateService#takeInputForAgent},
 * which keeps the reply as input for the agent's next plan of one ticket and posts the agent's answer, and hands
 * an edit or delete of a thread message to {@link DailyUpdateService#forgetInputForAgent}, which removes that input
 * again.
 *
 * Keeping listens to {@link ChatPushRequestedEvent}, because the chat resolves every mentioned user, agents
 * included, as a {@link PushKind#MENTION} recipient while the message is sent; devices and push settings are read
 * only by {@link com.korur.oba.apps.kazan.chat.listener.ChatPushListener}. Only a new message publishes that event,
 * so an edit keeps nothing. Messages outside a thread, and thread messages that mention nobody, are left alone; the
 * service checks the rest: the Updates channel, a thread under an agent's message, a person as the author and a
 * mention of that agent.
 *
 * Forgetting listens to {@link ChatMessageChangedEvent}: an {@link ChatMessageChangedEvent.Type#UPDATED} or
 * {@link ChatMessageChangedEvent.Type#DELETED} message in a thread no longer shows the words a plan would read.
 * A pin or unpin leaves the words as they are, and a channel message never gave input.
 *
 * Both run after the change commits and on the routine executor, so a rolled-back send keeps nothing, a rolled-back
 * edit forgets nothing, and the person never waits for the agent. They catch nothing: an error, such as an agent
 * that may no longer write in Kazan, leaves the listener, and Spring's handler for an async method that returns
 * nothing, {@link org.springframework.aop.interceptor.SimpleAsyncUncaughtExceptionHandler}, logs it at error with
 * its stack trace. The person's message stays as they left it.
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
        // Hand a mention in a thread to the service, which decides whether it is input for the thread's agent.
        takeInputFromAMentionInAThread(event);
    }

    /**
     * Passes an edit or delete of a thread message to the daily update service, which removes the input the
     * message gave, if it gave one.
     *
     * @param event the committed change of a chat message
     */
    @Async(RoutineConstant.EXECUTOR_BEAN_NAME)
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onChatMessageChanged(ChatMessageChangedEvent event) {
        // Hand an edit or delete in a thread to the service, which removes the input the message gave.
        forgetInputOfAnEditOrDeleteInAThread(event);
    }

    /**
     * Hands the message to {@link DailyUpdateService#takeInputForAgent} when it sits in a thread and mentions at
     * least one user directly; any other message cannot address an agent in its thread.
     */
    private void takeInputFromAMentionInAThread(ChatPushRequestedEvent event) {
        // Only a mention in a thread can address an agent in its thread.
        if (event.threadId() != null && event.recipients().containsValue(PushKind.MENTION)) {
            dailyUpdateService.takeInputForAgent(event.organizationId(), event.messageId(), event.text());
        }
    }

    /**
     * Hands the message to {@link DailyUpdateService#forgetInputForAgent} when it sits in a thread and was edited
     * or deleted; a pin or unpin leaves its words as they are, and a channel message never gave input.
     */
    private void forgetInputOfAnEditOrDeleteInAThread(ChatMessageChangedEvent event) {
        // Only a thread message can be input, and only an edit or delete changes the words a plan would read.
        if (event.threadId() != null && (event.type() == ChatMessageChangedEvent.Type.UPDATED
                || event.type() == ChatMessageChangedEvent.Type.DELETED)) {
            dailyUpdateService.forgetInputForAgent(event.messageId());
        }
    }
}
