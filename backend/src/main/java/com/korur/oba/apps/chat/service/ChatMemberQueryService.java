package com.korur.oba.apps.chat.service;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.chat.dto.response.ChatMemberResponse;
import com.korur.oba.shrine.identity.entity.User;

/**
 * Read operations for the people of a chat channel: the mention list of the
 * composer, the member popover of the channel header and the authors a
 * channel dialog pre-selects.
 */
public interface ChatMemberQueryService {

    /**
     * Lists the ACTIVE members with an ACTIVE account who can read a channel
     * or a space, with whether at least one socket of theirs is connected to
     * the organization: every such member of the organization without a
     * channel and space or for a channel without a space, the readers of a
     * space channel, the member list of a direct conversation, and for a
     * space without a channel the space's readers by name and through
     * organization groups. Online members come first, then everyone by first
     * name, last name and email.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-11-18
     * @updated 2026-12-24
     * @param user           the reader; any ACTIVE member of an ACTIVE organization who can read the channel
     * @param organizationId the request's organization
     * @param search         optional text matched case-insensitively against the first name,
     *                       the last name, the full name and the email; blank lists everyone
     * @param channelId      optional channel whose readers are listed; null lists the organization
     * @param spaceId        optional space whose readers are listed when no channel is named; a space the
     *                       reader neither reads nor administers as owner or admin lists nobody, so its
     *                       readers are not revealed
     * @param authorsOnly    true to list only the distinct authors of live messages in the channel;
     *                       ignored without a channel
     * @param includeAgents  true to list the active agents among the members as well, for the mention list,
     *                       so a person can call on an agent; false lists people only
     * @return the members, empty when none match
     */
    List<ChatMemberResponse> listMembers(User user, UUID organizationId, String search, UUID channelId,
                                         UUID spaceId, boolean authorsOnly, boolean includeAgents);
}
