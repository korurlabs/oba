package com.korur.oba.apps.chat.listener;

// 1. Framework-level
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK

// 4. Internal
import com.korur.oba.apps.chat.constant.ChatExceptionLogConstant;
import com.korur.oba.apps.chat.constant.listener.ChatListenerLogConstant;
import com.korur.oba.apps.chat.service.ChatSpaceService;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.access.event.OrganizationGroupMembersChangedEvent;

/**
 * Carries a committed change of an organization group's members over to the chat spaces the group is
 * assigned to: who gained or lost a space hears of it, and a lost reader still in a voice call is disconnected
 * by the next voice reconciliation round.
 *
 * It runs after the group change committed, so a failure in Chat never undoes the group change, and the
 * service applies it in a transaction of its own. A failure is logged at error and not re-thrown: the group
 * change has committed and the request succeeded. Reading is decided by the committed group rows, so a
 * removed user is refused the space's channels even then; the client revalidates on its next request.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-24
 * @updated 2026-12-24
 */
@Component
@RequiredArgsConstructor
public class ChatSpaceGroupMembersListener {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(ChatSpaceGroupMembersListener.class);

    private final ChatSpaceService chatSpaceService;
    private final LoggingService loggingService;

    /**
     * Applies the committed member change to the group's chat spaces.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-24
     * @updated 2026-12-24
     * @param event the users who joined or left the group
     */
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onOrganizationGroupMembersChanged(OrganizationGroupMembersChangedEvent event) {
        loggingService.observe(LOG_PREFIX, LogLayer.HANDLER,
                ChatListenerLogConstant.CHAT_SPACE_GROUP_MEMBERS_CHANGE_RECEIVED, event.groupId(),
                event.addedUserIds().size(), event.removedUserIds().size());
        // A failure is logged for alerting, not thrown: the group change has already committed.
        try {
            // Apply the change to every space the group is assigned to.
            chatSpaceService.applyOrganizationGroupMembersChange(event);
            loggingService.observe(LOG_PREFIX, LogLayer.HANDLER,
                    ChatListenerLogConstant.CHAT_SPACE_GROUP_MEMBERS_CHANGE_HANDLED, event.groupId());
        } catch (RuntimeException failure) {
            // rule-10-no-op -- reason: logged at error for alerting; the group change has committed, an
            // after-commit listener has no caller to re-throw to, and reading follows the committed rows.
            loggingService.error(LOG_PREFIX, LogLayer.HANDLER,
                    ChatExceptionLogConstant.CHAT_SPACE_GROUP_MEMBERS_CHANGE_FAILED, failure, event.groupId(),
                    event.addedUserIds().size(), event.removedUserIds().size());
        }
    }
}
