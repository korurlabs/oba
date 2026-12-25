package com.korur.oba.apps.chat.service;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.chat.dto.request.ChatChannelCreateRequest;
import com.korur.oba.apps.chat.dto.request.ChatChannelUpdateRequest;
import com.korur.oba.apps.chat.dto.response.ChatChannelResponse;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.organization.event.OrganizationCreatedEvent;

/**
 * Purpose:
 * Write operations for chat channels: create, change and delete a channel,
 * and create the channels every new organization starts with.
 *
 * Bigger picture:
 * Only an organization's owners and admins manage channels. A channel of another organization is reported as
 * not found. Each change publishes a {@link com.korur.oba.apps.chat.event.ChatChannelChangedEvent}, which the
 * realtime layer sends after the commit.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-11-18
 * @updated 2026-12-24
 */
public interface ChatChannelService {

    /**
     * Creates a public text or voice channel. A purpose other than
     * {@link com.korur.oba.apps.chat.enums.ChatChannelPurpose#GENERAL} that another channel
     * already holds is refused with 409
     * {@link com.korur.oba.apps.kazan.exception.ExceptionDomainKazanError#STA_CHAT_PURPOSE_TAKEN};
     * that channel must be deleted first. The channel gets a URL slug
     * derived from its name and free among the organization's live channels;
     * when a concurrent write takes that slug first, the create is refused with
     * 409 {@link com.korur.oba.apps.kazan.exception.ExceptionDomainKazanError#STA_SLUG_TAKEN}
     * (KAZ_STA_017) and a retry succeeds.
     *
     * @param user           the creator, an owner or admin
     * @param organizationId the request's organization
     * @param request        name, purpose and type; visibility null or PUBLIC
     * @return the new channel as the creator sees it
     */
    ChatChannelResponse createChannel(User user, UUID organizationId, ChatChannelCreateRequest request);

    /**
     * Applies a full update of name and purpose; the channel stays public.
     * A purpose other than
     * {@link com.korur.oba.apps.chat.enums.ChatChannelPurpose#GENERAL} that another channel
     * already holds is refused with 409
     * {@link com.korur.oba.apps.kazan.exception.ExceptionDomainKazanError#STA_CHAT_PURPOSE_TAKEN};
     * that channel must be deleted first. A rename moves the channel to a slug derived
     * from the new name unless the current slug already has the new name's
     * base; when a concurrent write takes the new slug first, the update is
     * refused with 409
     * {@link com.korur.oba.apps.kazan.exception.ExceptionDomainKazanError#STA_SLUG_TAKEN}
     * (KAZ_STA_017) and a retry succeeds. An update based on a version other
     * than the stored one is refused with 409
     * {@link com.korur.oba.apps.kazan.exception.ExceptionDomainKazanError#STA_CHAT_CHANNEL_VERSION_OUTDATED}
     * (KAZ_STA_050). An update without a version, from an installed mobile app, runs unchecked and keeps
     * the stored topic, space and group, which such an app does not send.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-11-18
     * @updated 2026-12-25
     * @param user           an owner or admin
     * @param organizationId the request's organization
     * @param channelId      the channel
     * @param request        name, purpose, topic, place and the version read; visibility null or PUBLIC
     * @return the channel after the change, with its new version
     */
    ChatChannelResponse updateChannel(User user, UUID organizationId, UUID channelId,
                                      ChatChannelUpdateRequest request);

    /**
     * Soft-deletes a channel; its content is kept and hidden. Deleting the
     * daily updates channel leaves daily updates without a chat card.
     *
     * @param user           an owner or admin
     * @param organizationId the request's organization
     * @param channelId      the channel
     */
    void deleteChannel(User user, UUID organizationId, UUID channelId);

    /**
     * Creates "General" and then "Updates" for a new organization, in the
     * transaction that creates the organization, so the organization never
     * exists without them. Running it again creates nothing.
     *
     * @param event the organization that was created
     */
    void onOrganizationCreated(OrganizationCreatedEvent event);
}
