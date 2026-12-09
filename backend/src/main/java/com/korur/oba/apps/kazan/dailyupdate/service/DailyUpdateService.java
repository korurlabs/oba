package com.korur.oba.apps.kazan.dailyupdate.service;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.Collection;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.dailyupdate.dto.request.DailyUpdateCreateRequest;
import com.korur.oba.apps.kazan.dailyupdate.dto.request.DailyUpdateUpdateRequest;
import com.korur.oba.apps.kazan.dailyupdate.dto.response.DailyUpdateResponse;
import com.korur.oba.shrine.identity.entity.User;

/**
 * Write operations for daily updates.
 */
public interface DailyUpdateService {

    /**
     * Creates an update from the user's ticket lines. Every ticket must be live
     * and on a board the user is a member of. A line's percentage is written to
     * its ticket, in the same transaction, when it differs from the ticket's
     * and the user is OWNER, ADMIN or MEMBER on the ticket's board, whether or
     * not the user is an assignee.
     *
     * The update is also posted to the chat channel of one organization, in
     * the same transaction: the request's organization when given, else the
     * user's default organization when that membership is ACTIVE, else the
     * user's first ACTIVE membership by join date. A user without one gets
     * the update saved without a channel entry.
     *
     * Posting in an organization needs the
     * {@link com.korur.oba.shrine.organization.enums.OrganizationMemberRole#MEMBER}
     * role there, or a higher one, as any chat write does: a GUEST, or a
     * member of a disabled organization, is refused and the update is not
     * saved.
     *
     * @param user           the author
     * @param organizationId the request's organization, already checked for
     *                       membership by the organization header filter; null when the request named none
     * @param request        the ticket lines, focus and questions
     * @return the saved update
     * @throws com.korur.oba.dojo.exception.internal.auth.ForbiddenException
     *         when the user lacks the MEMBER role in the organization the update is posted in
     */
    DailyUpdateResponse createDailyUpdate(User user, UUID organizationId, DailyUpdateCreateRequest request);

    /**
     * Replaces the content of the user's own update. Kept lines keep their
     * snapshot without an access check, added tickets must be reachable, and
     * only added lines and lines whose percentage changes write progress back.
     * The update's channel entry is marked edited.
     */
    DailyUpdateResponse editDailyUpdate(User user, UUID updateId, DailyUpdateUpdateRequest request);

    /**
     * Soft-deletes the user's own update and its channel entry. Ticket
     * progress is not reverted.
     */
    void deleteDailyUpdate(User user, UUID updateId);

    /**
     * Posts an agent's notice about a ticket in the organization's Updates channel, in the agent's name, because
     * a ticket comment reaches nobody by itself. The agent's first notice of a business day posts its root
     * message of that day; each notice is a reply in the thread under that root, so the channel shows one entry
     * per agent and day. The reply holds on its first line the label followed by a mention of each recipient, so
     * each gets the chat's mention notification, and below it the ticket's key and the text. Every user and ticket
     * token in the text is written as plain text, so the text mentions and refers to nothing, and only the text is
     * cut when the reply would not fit in one chat message.
     *
     * Only recipients who can read the channel and may open Kazan are mentioned, because the chat refuses a message
     * that mentions anyone else, and one such recipient would cost the others their notice. An organization without
     * an Updates channel, or a notice none of whose recipients can read it, posts nothing; each skip is logged.
     *
     * The root and the reply are sent as any message is, with every check of a send, and each commits on its
     * own. So when a concurrent notice of the same agent posts the day's root first, the chat answers this one
     * with that root instead of failing it.
     *
     * The caller checks the agent first, as the request interceptor checks a person.
     *
     * @param agent            the agent, the author of the root and the reply
     * @param organizationId   the organization of the agent and the ticket
     * @param ticketKey        the key of the ticket the notice is about
     * @param text             what the recipients must know or do, with the link to act on
     * @param recipientLabel   why the recipients are named, such as "Owner"
     * @param recipientUserIds the people who must act
     * @throws com.korur.oba.dojo.exception.internal.business.NotFoundException when the agent cannot read the
     *         Updates channel, or the day's root is deleted
     * @throws com.korur.oba.dojo.exception.internal.business.ConflictException STA_CHAT_THREAD_CLOSED when the
     *         thread under the day's root is closed
     */
    void postAgentNotice(User agent, UUID organizationId, String ticketKey, String text, String recipientLabel,
                         Collection<UUID> recipientUserIds);
}
