package com.korur.oba.apps.kazan.chat.controller;

// 1. Framework-level
import org.springdoc.core.annotations.ParameterObject;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

// 2. Third-party
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.chat.constant.ChatConstant;
import com.korur.oba.apps.chat.constant.controller.ChatControllerLogConstant;
import com.korur.oba.apps.chat.constant.controller.ChatControllerResponseConstant;
import com.korur.oba.apps.chat.dto.request.ChatMessageCreateRequest;
import com.korur.oba.apps.chat.dto.request.ChatMessageForwardRequest;
import com.korur.oba.apps.chat.dto.request.ChatMessageQueryRequest;
import com.korur.oba.apps.chat.dto.request.ChatMessageUpdateRequest;
import com.korur.oba.apps.chat.dto.request.ChatReactionRequest;
import com.korur.oba.apps.chat.dto.request.ChatReadStateRequest;
import com.korur.oba.apps.chat.dto.request.ChatSearchRequest;
import com.korur.oba.apps.chat.dto.response.ChatMemberResponse;
import com.korur.oba.apps.chat.dto.response.ChatMessagePageResponse;
import com.korur.oba.apps.chat.dto.response.ChatMessageResponse;
import com.korur.oba.apps.chat.dto.response.ChatReactionSummaryResponse;
import com.korur.oba.apps.chat.dto.response.ChatReadReceiptsResponse;
import com.korur.oba.apps.chat.dto.response.ChatUnreadResponse;
import com.korur.oba.apps.chat.service.ChatMemberQueryService;
import com.korur.oba.apps.chat.service.ChatMessageQueryService;
import com.korur.oba.apps.chat.service.ChatMessageService;
import com.korur.oba.apps.chat.service.ChatReactionService;
import com.korur.oba.apps.chat.service.ChatReadStateQueryService;
import com.korur.oba.apps.chat.service.ChatReadStateService;
import com.korur.oba.dojo.constant.CommonConstant;
import com.korur.oba.dojo.dto.CustomResponse;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.dojo.security.annotation.GetUser;
import com.korur.oba.dojo.security.annotation.RequiredUserAccess;
import com.korur.oba.dojo.util.ResponseUtil;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.organization.enums.OrganizationMemberRole;

/**
 * Purpose:
 * REST controller for the chat messages of the Kazan web and mobile clients on /kazan/chat. Its package makes the
 * access check ask for Kazan, so a member who may open Kazan but not Chat still reads and writes the channels that
 * belong to Kazan.
 *
 * Bigger picture:
 * {@link com.korur.oba.apps.chat.controller.rest.ChatController} serves the same actions on /chat for Chat, and both
 * controllers call the same chat services. The services still apply each channel's rule (Updates and Pull Requests
 * need Kazan, every other channel or direct message Chat), so installed Kazan clients keep every channel their user
 * may read. The X-Organization-ID header is required; reading and marking read need any ACTIVE role, writing needs
 * MEMBER or higher, and another organization's message is not found.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-22
 * @updated 2026-12-24
 */
@RestController
@RequiredArgsConstructor
@RequestMapping("/kazan/chat")
@Tag(name = "Kazan | Chat Message Management", description = "Chat messages of the Kazan clients")
public class KazanChatController {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(KazanChatController.class);

    private final ChatMessageService chatMessageService;
    private final ChatMessageQueryService chatMessageQueryService;
    private final ChatReactionService chatReactionService;
    private final ChatReadStateService chatReadStateService;
    private final ChatReadStateQueryService chatReadStateQueryService;
    private final ChatMemberQueryService chatMemberQueryService;
    private final LoggingService loggingService;

    /**
     * Purpose:
     * Lists a keyset page of a channel the caller can read.
     *
     * Bigger picture:
     * The message list of the Kazan clients opens on the newest page and loads older or newer pages from a cursor, or
     * the page around a linked message. The day, author and pull request filters narrow the same page. The work is done
     * by {@link ChatMessageQueryService#listChannelMessages}.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-24
     * @param user           the authenticated user
     * @param organizationId the organization of the request, from the X-Organization-ID header
     * @param query          the channel, the cursor, the page size and the optional filters
     * @return the page of messages, as a {@link ChatMessagePageResponse}
     */
    @GetMapping("/messages")
    @RequiredUserAccess(OrganizationMemberRole.GUEST)
    @Operation(summary = "List channel messages",
            description = "Keyset page, items oldest first: the newest messages without a cursor, messages strictly "
                    + "older than before or newer than after, or limit/2 on each side of and including around. "
                    + "Deleted thread roots appear as placeholders. Optional day (YYYY-MM-DD, a day in "
                    + "Europe/Istanbul) and authorId keep only the messages of that day and author, cursors included. "
                    + "Optional pullRequestStatuses (comma-separated DRAFT, OPEN, IN_REVIEW, MERGED, DISCUSS) keeps "
                    + "only pull request share entries whose live share has one of them, in every page direction; "
                    + "plain messages and deleted thread roots are then left out. Optional reviewerIds "
                    + "(comma-separated user IDs, at most 50) keeps only pull request share entries whose live share "
                    + "names any of them as a reviewer, likewise. The filters combine with AND")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Successful operation"),
            @ApiResponse(responseCode = "400", description = "Missing X-Organization-ID header or malformed parameter"),
            @ApiResponse(responseCode = "403", description = "Membership or organization disabled"),
            @ApiResponse(responseCode = "404", description = "Channel not found or not readable (KAZ_NOT_015), or cursor message not in it (KAZ_NOT_013)"),
            @ApiResponse(responseCode = "422", description = "More than one cursor (KAZ_VAL_049), limit outside 1 to 50, "
                    + "an unknown pullRequestStatuses value or a malformed reviewerIds value (GEN_VAL_001), "
                    + "or more than 50 reviewerIds"),
            @ApiResponse(responseCode = "500", description = "Internal server error")
    })
    public ResponseEntity<CustomResponse<ChatMessagePageResponse>> listChannelMessages(
            @Parameter(hidden = true) @GetUser User user,
            @RequestHeader(CommonConstant.HEADER_ORGANIZATION_ID) UUID organizationId,
            @Valid @ModelAttribute @ParameterObject ChatMessageQueryRequest query) {
        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER, ChatControllerLogConstant.CHAT_CHANNEL_MESSAGES_LIST_REQUEST);

        ChatMessagePageResponse response = chatMessageQueryService.listChannelMessages(user, organizationId, query);

        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER, ChatControllerLogConstant.CHAT_CHANNEL_MESSAGES_LIST_COMPLETED);

        return ResponseUtil.ok(ChatControllerResponseConstant.RESPONSE_CHAT_MESSAGES_RETRIEVED, response);
    }

    /**
     * Purpose:
     * Reads one live message as the caller sees it, as a client does after a realtime signal.
     *
     * Bigger picture:
     * A realtime signal for a created or edited message normally carries a reader-neutral copy, so an open client draws
     * it without a read. This endpoint is the fallback for a signal that comes without that copy, because the copy
     * would differ per reader or could not be built: the client then reads the message here, with the caller's own view
     * of its reactions and references. The work is done by {@link ChatMessageQueryService#getMessage}.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-24
     * @param user           the authenticated user
     * @param organizationId the organization of the request, from the X-Organization-ID header
     * @param messageId      the message to read
     * @return the message, as a {@link ChatMessageResponse}
     */
    @GetMapping("/messages/{messageId}")
    @RequiredUserAccess(OrganizationMemberRole.GUEST)
    @Operation(summary = "Get chat message")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Successful operation"),
            @ApiResponse(responseCode = "400", description = "Missing X-Organization-ID header"),
            @ApiResponse(responseCode = "403", description = "Membership or organization disabled"),
            @ApiResponse(responseCode = "404", description = "Message absent, deleted or of another organization (KAZ_NOT_013), or its channel not readable (KAZ_NOT_015)"),
            @ApiResponse(responseCode = "500", description = "Internal server error")
    })
    public ResponseEntity<CustomResponse<ChatMessageResponse>> getMessage(
            @Parameter(hidden = true) @GetUser User user,
            @RequestHeader(CommonConstant.HEADER_ORGANIZATION_ID) UUID organizationId,
            @PathVariable UUID messageId) {
        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER, ChatControllerLogConstant.CHAT_MESSAGE_GET_REQUEST);

        ChatMessageResponse response = chatMessageQueryService.getMessage(user, organizationId, messageId);

        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER, ChatControllerLogConstant.CHAT_MESSAGE_GET_COMPLETED);

        return ResponseUtil.ok(ChatControllerResponseConstant.RESPONSE_CHAT_MESSAGE_RETRIEVED, response);
    }

    /**
     * Purpose:
     * Sends a message with its files to the channel or a thread. A failed upload saves nothing.
     *
     * Bigger picture:
     * A Kazan client writes a new message, a reply or the chat entry of its own daily update here. The message is
     * stored first, because the upload's access check refers to the stored row, and the files are uploaded afterwards.
     * Both run in one transaction, so a failed upload rolls back the message and nothing is saved. The work is done by
     * {@link ChatMessageService#postMessage}.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-24
     * @param user           the authenticated user
     * @param organizationId the organization of the request, from the X-Organization-ID header
     * @param request        the message part: the conversation, the text, the reply target and the client nonce
     * @param files          the optional attached files, at most 10
     * @return the saved message, as a {@link ChatMessageResponse}
     */
    @PostMapping(value = "/messages", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @RequiredUserAccess(OrganizationMemberRole.MEMBER)
    @Operation(summary = "Send chat message",
            description = "Multipart: part 'message' is the JSON ChatMessageCreateRequest, optional parts 'files' "
                    + "are up to 10 files. The clientNonce is echoed in the response and the realtime signal")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "201", description = "Resource created successfully"),
            @ApiResponse(responseCode = "400", description = "Missing X-Organization-ID header or malformed body"),
            @ApiResponse(responseCode = "403", description = "Another user's daily update (KAZ_SEC_008), GUEST role, membership or organization disabled"),
            @ApiResponse(responseCode = "404", description = "Channel (KAZ_NOT_015), ticket reference (KAZ_NOT_004), reply target (KAZ_NOT_013), thread of the channel (KAZ_NOT_014) or daily update of the organization (KAZ_NOT_011) not found"),
            @ApiResponse(responseCode = "409", description = "Daily update already in the chat (KAZ_STA_015)"),
            @ApiResponse(responseCode = "413", description = "Files exceed the upload limit"),
            @ApiResponse(responseCode = "422", description = "Invalid body, message limits (KAZ_VAL_043), mention of a user who cannot read the channel or may not open its app (KAZ_VAL_044), reply outside the conversation (KAZ_VAL_045) or daily update outside the daily updates channel (KAZ_VAL_054)"),
            @ApiResponse(responseCode = "429", description = "Sending too fast (GEN_API_004)"),
            @ApiResponse(responseCode = "500", description = "Internal server error")
    })
    public ResponseEntity<CustomResponse<ChatMessageResponse>> createMessage(
            @Parameter(hidden = true) @GetUser User user,
            @RequestHeader(CommonConstant.HEADER_ORGANIZATION_ID) UUID organizationId,
            @Valid @RequestPart("message") ChatMessageCreateRequest request,
            @RequestPart(value = "files", required = false) List<MultipartFile> files) {
        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER, ChatControllerLogConstant.CHAT_MESSAGE_CREATE_REQUEST);

        ChatMessageResponse response = chatMessageService.postMessage(user, organizationId, request, files);

        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER, ChatControllerLogConstant.CHAT_MESSAGE_CREATE_COMPLETED);

        return ResponseUtil.created(ChatControllerResponseConstant.RESPONSE_CHAT_MESSAGE_CREATED, response);
    }

    /**
     * Purpose:
     * Forwards a message to other conversations.
     *
     * Bigger picture:
     * A forwarded copy is a new message by the caller in each conversation, so it names neither the original author
     * nor the original conversation, and notifies nobody it mentions. The work is done by
     * {@link ChatMessageService#forwardMessage}.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-24
     * @param user           the authenticated user
     * @param organizationId the organization of the request, from the X-Organization-ID header
     * @param messageId      the message to forward
     * @param request        the conversations that receive a copy, at most 5
     * @return the copies, one {@link ChatMessageResponse} per conversation
     */
    @PostMapping("/messages/{messageId}/forward")
    @RequiredUserAccess(OrganizationMemberRole.MEMBER)
    @Operation(summary = "Forward chat message",
            description = "Posts a copy of the message, by the caller and marked forwarded, in each named channel, "
                    + "direct message or group chat (at most 5). The copy keeps the text and the files but names "
                    + "neither the original author nor the original conversation and notifies nobody it names: user "
                    + "mentions become plain text, and a ticket the caller cannot open becomes its key. Each copy is a "
                    + "new message for its conversation's readers, with its own pushes")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "201", description = "Resource created successfully"),
            @ApiResponse(responseCode = "400", description = "Missing X-Organization-ID header or malformed body"),
            @ApiResponse(responseCode = "403", description = "GUEST role, membership or organization disabled"),
            @ApiResponse(responseCode = "404", description = "Message (KAZ_NOT_013) or a conversation (KAZ_NOT_015) "
                    + "not found or not readable"),
            @ApiResponse(responseCode = "422", description = "A daily update (KAZ_VAL_047), a pull request share, or "
                    + "a system message (KAZ_VAL_066), or more than 5 conversations (GEN_VAL_001)"),
            @ApiResponse(responseCode = "429", description = "Sending faster than the send rate (GEN_API_004)"),
            @ApiResponse(responseCode = "500", description = "Internal server error")
    })
    public ResponseEntity<CustomResponse<List<ChatMessageResponse>>> forwardMessage(
            @Parameter(hidden = true) @GetUser User user,
            @RequestHeader(CommonConstant.HEADER_ORGANIZATION_ID) UUID organizationId,
            @PathVariable UUID messageId,
            @Valid @RequestBody ChatMessageForwardRequest request) {
        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER, ChatControllerLogConstant.CHAT_MESSAGE_FORWARD_REQUEST);

        List<ChatMessageResponse> response = chatMessageService.forwardMessage(user, organizationId, messageId, request);

        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER, ChatControllerLogConstant.CHAT_MESSAGE_FORWARD_COMPLETED);

        return ResponseUtil.created(ChatControllerResponseConstant.RESPONSE_CHAT_MESSAGE_FORWARDED, response);
    }

    /**
     * Purpose:
     * Replaces the text of the caller's own message.
     *
     * Bigger picture:
     * Only the author may change what they wrote. A daily update entry is changed through its daily update, so the
     * entry and the daily update never disagree. The work is done by {@link ChatMessageService#editMessage}.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-24
     * @param user           the authenticated user
     * @param organizationId the organization of the request, from the X-Organization-ID header
     * @param messageId      the message to edit
     * @param request        the new text
     * @return the edited message, as a {@link ChatMessageResponse}
     */
    @PutMapping("/messages/{messageId}")
    @RequiredUserAccess(OrganizationMemberRole.MEMBER)
    @Operation(summary = "Edit chat message", description = "Author only; a daily update entry is edited through its daily update")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Successful operation"),
            @ApiResponse(responseCode = "400", description = "Missing X-Organization-ID header or malformed body"),
            @ApiResponse(responseCode = "403", description = "Not the author (KAZ_SEC_004), GUEST role, membership or organization disabled"),
            @ApiResponse(responseCode = "404", description = "Message (KAZ_NOT_013), its channel (KAZ_NOT_015) or ticket reference (KAZ_NOT_004) not found"),
            @ApiResponse(responseCode = "422", description = "Invalid body, message limits (KAZ_VAL_043), mention of a user who cannot read the channel or may not open its app (KAZ_VAL_044), or daily update entry (KAZ_VAL_047)"),
            @ApiResponse(responseCode = "500", description = "Internal server error")
    })
    public ResponseEntity<CustomResponse<ChatMessageResponse>> editMessage(
            @Parameter(hidden = true) @GetUser User user,
            @RequestHeader(CommonConstant.HEADER_ORGANIZATION_ID) UUID organizationId,
            @PathVariable UUID messageId,
            @Valid @RequestBody ChatMessageUpdateRequest request) {
        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER, ChatControllerLogConstant.CHAT_MESSAGE_EDIT_REQUEST);

        ChatMessageResponse response = chatMessageService.editMessage(user, organizationId, messageId, request);

        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER, ChatControllerLogConstant.CHAT_MESSAGE_EDIT_COMPLETED);

        return ResponseUtil.ok(ChatControllerResponseConstant.RESPONSE_CHAT_MESSAGE_EDITED, response);
    }

    /**
     * Purpose:
     * Soft-deletes a message for everyone: the caller's own, or any message when the caller is an owner or admin of the
     * organization.
     *
     * Bigger picture:
     * The message is kept as deleted so a thread started on it lives on. A daily update entry is deleted through its
     * daily update. The work is done by {@link ChatMessageService#deleteMessage}.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-24
     * @param user           the authenticated user
     * @param organizationId the organization of the request, from the X-Organization-ID header
     * @param messageId      the message to delete
     * @return the standard response without a body
     */
    @DeleteMapping("/messages/{messageId}")
    @RequiredUserAccess(OrganizationMemberRole.MEMBER)
    @Operation(summary = "Delete chat message",
            description = "Author, organization OWNER or ADMIN; a thread started on the message lives on; a daily update entry is deleted through its daily update")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Successful operation"),
            @ApiResponse(responseCode = "400", description = "Missing X-Organization-ID header"),
            @ApiResponse(responseCode = "403", description = "Neither the author nor an organization OWNER or ADMIN (KAZ_SEC_007), GUEST role, membership or organization disabled"),
            @ApiResponse(responseCode = "404", description = "Message (KAZ_NOT_013) or its channel (KAZ_NOT_015) not found"),
            @ApiResponse(responseCode = "422", description = "Daily update entry (KAZ_VAL_047)"),
            @ApiResponse(responseCode = "500", description = "Internal server error")
    })
    public ResponseEntity<CustomResponse<Void>> deleteMessage(
            @Parameter(hidden = true) @GetUser User user,
            @RequestHeader(CommonConstant.HEADER_ORGANIZATION_ID) UUID organizationId,
            @PathVariable UUID messageId) {
        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER, ChatControllerLogConstant.CHAT_MESSAGE_DELETE_REQUEST);

        chatMessageService.deleteMessage(user, organizationId, messageId);

        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER, ChatControllerLogConstant.CHAT_MESSAGE_DELETE_COMPLETED);

        return ResponseUtil.ok(ChatControllerResponseConstant.RESPONSE_CHAT_MESSAGE_DELETED);
    }

    /**
     * Purpose:
     * Adds the caller's reaction with an emoji; reacting twice changes nothing.
     *
     * Bigger picture:
     * The answer holds all the message's reactions after the change, so the client replaces its list instead of
     * counting by itself. The work is done by {@link ChatReactionService#addReaction}.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-24
     * @param user           the authenticated user
     * @param organizationId the organization of the request, from the X-Organization-ID header
     * @param messageId      the message to react to
     * @param request        the emoji
     * @return the message's reactions, as a list of {@link ChatReactionSummaryResponse}
     */
    @PostMapping("/messages/{messageId}/reactions")
    @RequiredUserAccess(OrganizationMemberRole.MEMBER)
    @Operation(summary = "Add chat reaction", description = "Returns the message's reactions after the change, in first-reaction order")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Successful operation"),
            @ApiResponse(responseCode = "400", description = "Missing X-Organization-ID header or malformed body"),
            @ApiResponse(responseCode = "403", description = "GUEST role, membership or organization disabled"),
            @ApiResponse(responseCode = "404", description = "Message (KAZ_NOT_013) or its channel (KAZ_NOT_015) not found"),
            @ApiResponse(responseCode = "422", description = "Blank emoji, not one emoji, or 20 distinct emoji reached (KAZ_VAL_046)"),
            @ApiResponse(responseCode = "500", description = "Internal server error")
    })
    public ResponseEntity<CustomResponse<List<ChatReactionSummaryResponse>>> addReaction(
            @Parameter(hidden = true) @GetUser User user,
            @RequestHeader(CommonConstant.HEADER_ORGANIZATION_ID) UUID organizationId,
            @PathVariable UUID messageId,
            @Valid @RequestBody ChatReactionRequest request) {
        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER, ChatControllerLogConstant.CHAT_REACTION_ADD_REQUEST);

        List<ChatReactionSummaryResponse> response =
                chatReactionService.addReaction(user, organizationId, messageId, request);

        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER, ChatControllerLogConstant.CHAT_REACTION_ADD_COMPLETED);

        return ResponseUtil.ok(ChatControllerResponseConstant.RESPONSE_CHAT_REACTION_ADDED, response);
    }

    /**
     * Purpose:
     * Removes the caller's reaction with an emoji; removing an absent one changes nothing.
     *
     * Bigger picture:
     * The answer holds all the message's reactions after the change, as for adding one. The work is done by
     * {@link ChatReactionService#removeReaction}.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-24
     * @param user           the authenticated user
     * @param organizationId the organization of the request, from the X-Organization-ID header
     * @param messageId      the message whose reaction is removed
     * @param emoji          the emoji to remove, URL-encoded
     * @return the message's reactions, as a list of {@link ChatReactionSummaryResponse}
     */
    @DeleteMapping("/messages/{messageId}/reactions")
    @RequiredUserAccess(OrganizationMemberRole.MEMBER)
    @Operation(summary = "Remove chat reaction", description = "Returns the message's reactions after the change, in first-reaction order")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Successful operation"),
            @ApiResponse(responseCode = "400", description = "Missing X-Organization-ID header or emoji"),
            @ApiResponse(responseCode = "403", description = "GUEST role, membership or organization disabled"),
            @ApiResponse(responseCode = "404", description = "Message (KAZ_NOT_013) or its channel (KAZ_NOT_015) not found"),
            @ApiResponse(responseCode = "500", description = "Internal server error")
    })
    public ResponseEntity<CustomResponse<List<ChatReactionSummaryResponse>>> removeReaction(
            @Parameter(hidden = true) @GetUser User user,
            @RequestHeader(CommonConstant.HEADER_ORGANIZATION_ID) UUID organizationId,
            @PathVariable UUID messageId,
            @Parameter(description = "The emoji to remove, URL-encoded") @RequestParam String emoji) {
        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER, ChatControllerLogConstant.CHAT_REACTION_REMOVE_REQUEST);

        List<ChatReactionSummaryResponse> response =
                chatReactionService.removeReaction(user, organizationId, messageId, emoji);

        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER, ChatControllerLogConstant.CHAT_REACTION_REMOVE_COMPLETED);

        return ResponseUtil.ok(ChatControllerResponseConstant.RESPONSE_CHAT_REACTION_REMOVED, response);
    }

    /**
     * Purpose:
     * Pins a message; pinning a pinned message changes nothing.
     *
     * Bigger picture:
     * Pins keep the messages a channel refers back to within reach. The author and the organization's owners and
     * admins may pin, at most 50 per channel. The work is done by {@link ChatMessageService#setPinned}.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-24
     * @param user           the authenticated user
     * @param organizationId the organization of the request, from the X-Organization-ID header
     * @param messageId      the message to pin
     * @return the pinned message, as a {@link ChatMessageResponse}
     */
    @PutMapping("/messages/{messageId}/pin")
    @RequiredUserAccess(OrganizationMemberRole.MEMBER)
    @Operation(summary = "Pin chat message", description = "The author and the organization's OWNERs and ADMINs may pin; at most 50 pins per channel")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Successful operation"),
            @ApiResponse(responseCode = "400", description = "Missing X-Organization-ID header"),
            @ApiResponse(responseCode = "403", description = "Not the author, OWNER or ADMIN (KAZ_SEC_006), GUEST role, membership or organization disabled"),
            @ApiResponse(responseCode = "404", description = "Message (KAZ_NOT_013) or its channel (KAZ_NOT_015) not found"),
            @ApiResponse(responseCode = "422", description = "50 pins reached (KAZ_VAL_048)"),
            @ApiResponse(responseCode = "500", description = "Internal server error")
    })
    public ResponseEntity<CustomResponse<ChatMessageResponse>> pinMessage(
            @Parameter(hidden = true) @GetUser User user,
            @RequestHeader(CommonConstant.HEADER_ORGANIZATION_ID) UUID organizationId,
            @PathVariable UUID messageId) {
        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER, ChatControllerLogConstant.CHAT_MESSAGE_PIN_REQUEST);

        ChatMessageResponse response = chatMessageService.setPinned(user, organizationId, messageId, true);

        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER, ChatControllerLogConstant.CHAT_MESSAGE_PIN_COMPLETED);

        return ResponseUtil.ok(ChatControllerResponseConstant.RESPONSE_CHAT_MESSAGE_PINNED, response);
    }

    /**
     * Purpose:
     * Unpins a message; unpinning an unpinned message changes nothing.
     *
     * Bigger picture:
     * The counterpart of pinning, with the same rule on who may do it. The work is done by
     * {@link ChatMessageService#setPinned}.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-24
     * @param user           the authenticated user
     * @param organizationId the organization of the request, from the X-Organization-ID header
     * @param messageId      the message to unpin
     * @return the unpinned message, as a {@link ChatMessageResponse}
     */
    @DeleteMapping("/messages/{messageId}/pin")
    @RequiredUserAccess(OrganizationMemberRole.MEMBER)
    @Operation(summary = "Unpin chat message", description = "The author and the organization's OWNERs and ADMINs may unpin")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Successful operation"),
            @ApiResponse(responseCode = "400", description = "Missing X-Organization-ID header"),
            @ApiResponse(responseCode = "403", description = "Not the author, OWNER or ADMIN (KAZ_SEC_006), GUEST role, membership or organization disabled"),
            @ApiResponse(responseCode = "404", description = "Message (KAZ_NOT_013) or its channel (KAZ_NOT_015) not found"),
            @ApiResponse(responseCode = "500", description = "Internal server error")
    })
    public ResponseEntity<CustomResponse<ChatMessageResponse>> unpinMessage(
            @Parameter(hidden = true) @GetUser User user,
            @RequestHeader(CommonConstant.HEADER_ORGANIZATION_ID) UUID organizationId,
            @PathVariable UUID messageId) {
        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER, ChatControllerLogConstant.CHAT_MESSAGE_UNPIN_REQUEST);

        ChatMessageResponse response = chatMessageService.setPinned(user, organizationId, messageId, false);

        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER, ChatControllerLogConstant.CHAT_MESSAGE_UNPIN_COMPLETED);

        return ResponseUtil.ok(ChatControllerResponseConstant.RESPONSE_CHAT_MESSAGE_UNPINNED, response);
    }

    /**
     * Purpose:
     * Lists the organization's pinned messages, channel and threads, most recently pinned first.
     *
     * Bigger picture:
     * The pins panel of a channel shows its pins and those of its threads in one list. The work is done by
     * {@link ChatMessageQueryService#listPinnedMessages}.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-24
     * @param user           the authenticated user
     * @param organizationId the organization of the request, from the X-Organization-ID header
     * @param channelId      the channel whose pins are listed, its threads included
     * @param before         the last pinned message of the previous page, or null for the first page
     * @param limit          the page size, 1 to 50, default 50
     * @return the page of pinned messages, as a {@link ChatMessagePageResponse}
     */
    @GetMapping("/pins")
    @RequiredUserAccess(OrganizationMemberRole.GUEST)
    @Operation(summary = "List pinned chat messages",
            description = "Newest pin first; before is the last pinned message of the previous page; hasOlder tells whether more pins follow")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Successful operation"),
            @ApiResponse(responseCode = "400", description = "Missing X-Organization-ID header or malformed parameter"),
            @ApiResponse(responseCode = "403", description = "Membership or organization disabled"),
            @ApiResponse(responseCode = "404", description = "Channel not found or not readable (KAZ_NOT_015), or cursor not a pinned message of it (KAZ_NOT_013)"),
            @ApiResponse(responseCode = "422", description = "Limit outside 1 to 50"),
            @ApiResponse(responseCode = "500", description = "Internal server error")
    })
    public ResponseEntity<CustomResponse<ChatMessagePageResponse>> listPinnedMessages(
            @Parameter(hidden = true) @GetUser User user,
            @RequestHeader(CommonConstant.HEADER_ORGANIZATION_ID) UUID organizationId,
            @Parameter(description = "Channel whose pins are listed, its threads included")
            @RequestParam UUID channelId,
            @Parameter(description = "Last pinned message of the previous page")
            @RequestParam(required = false) UUID before,
            @Parameter(description = "Page size, 1 to 50, default 50")
            @RequestParam(required = false) @Min(ChatConstant.MIN_PAGE_SIZE) @Max(ChatConstant.MAX_PAGE_SIZE) Integer limit) {
        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER, ChatControllerLogConstant.CHAT_PINS_LIST_REQUEST);

        ChatMessagePageResponse response =
                chatMessageQueryService.listPinnedMessages(user, organizationId, channelId, before, limit);

        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER, ChatControllerLogConstant.CHAT_PINS_LIST_COMPLETED);

        return ResponseUtil.ok(ChatControllerResponseConstant.RESPONSE_CHAT_PINS_RETRIEVED, response);
    }

    /**
     * Purpose:
     * Searches the live messages of the organization's channel and threads.
     *
     * Bigger picture:
     * Search covers only the conversations the caller may read, and a daily update entry matches through its daily
     * update's text. The work is done by {@link ChatMessageQueryService#searchMessages}.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-24
     * @param user           the authenticated user
     * @param organizationId the organization of the request, from the X-Organization-ID header
     * @param query          the search text, the optional channel, the cursor and the page size
     * @return the page of matches, as a {@link ChatMessagePageResponse}
     */
    @GetMapping("/search")
    @RequiredUserAccess(OrganizationMemberRole.GUEST)
    @Operation(summary = "Search chat messages",
            description = "Case-insensitive substring match, newest first; a daily update entry matches through its "
                    + "daily update's text; hasOlder tells whether more matches follow")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Successful operation"),
            @ApiResponse(responseCode = "400", description = "Missing X-Organization-ID header or malformed parameter"),
            @ApiResponse(responseCode = "403", description = "Membership or organization disabled"),
            @ApiResponse(responseCode = "404", description = "Named channel not readable (KAZ_NOT_015), or cursor message not found (KAZ_NOT_013)"),
            @ApiResponse(responseCode = "422", description = "q outside 2 to 100 characters or limit outside 1 to 50"),
            @ApiResponse(responseCode = "500", description = "Internal server error")
    })
    public ResponseEntity<CustomResponse<ChatMessagePageResponse>> searchMessages(
            @Parameter(hidden = true) @GetUser User user,
            @RequestHeader(CommonConstant.HEADER_ORGANIZATION_ID) UUID organizationId,
            @Valid @ModelAttribute @ParameterObject ChatSearchRequest query) {
        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER, ChatControllerLogConstant.CHAT_SEARCH_REQUEST);

        ChatMessagePageResponse response = chatMessageQueryService.searchMessages(user, organizationId, query);

        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER, ChatControllerLogConstant.CHAT_SEARCH_COMPLETED);

        return ResponseUtil.ok(ChatControllerResponseConstant.RESPONSE_CHAT_SEARCH_COMPLETED, response);
    }

    /**
     * Purpose:
     * Lists the organization's active members for the mention list and the member popover. Only the mention list asks
     * for the agents as well, so a person can call on an agent in its thread; every other list shows people only.
     *
     * Bigger picture:
     * Each member carries two access flags. The first tells whether the member may open the app of the named channel
     * (Kazan for a purpose channel or without a channel, Chat for any other channel), which decides whether they can be
     * mentioned there, so the client can grey out a person who cannot. The second tells whether the member may open
     * Chat, whatever channel is named. The work is done by {@link ChatMemberQueryService#listMembers}.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-24
     * @param user           the authenticated user
     * @param organizationId the organization of the request, from the X-Organization-ID header
     * @param search         the text matched against the name and the email, or null
     * @param channelId      the channel whose readers are listed, or null for the organization
     * @param authorsOnly    true to list only the authors of live messages in the channel
     * @param includeAgents  true to list the organization's active agents as well
     * @return the members, as a list of {@link ChatMemberResponse}
     */
    @GetMapping("/members")
    @RequiredUserAccess(OrganizationMemberRole.GUEST)
    @Operation(summary = "List chat members",
            description = "ACTIVE members with an ACTIVE account, online first, then by first name, last name and "
                    + "email; search matches the name or the email, case-insensitive. kazanAccess false marks a "
                    + "member who may not open the channel's app (Kazan for a purpose channel and without channelId, "
                    + "Chat for any other channel) and cannot be mentioned there (KAZ_VAL_044). chatAccess false marks a "
                    + "member without the Chat app, whatever channelId is, who cannot join a channel or a direct "
                    + "conversation. Agents are listed only with includeAgents")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Successful operation"),
            @ApiResponse(responseCode = "400", description = "Missing X-Organization-ID header"),
            @ApiResponse(responseCode = "403", description = "Membership or organization disabled"),
            @ApiResponse(responseCode = "404", description = "Not a member, or named channel not readable (KAZ_NOT_015)"),
            @ApiResponse(responseCode = "500", description = "Internal server error")
    })
    public ResponseEntity<CustomResponse<List<ChatMemberResponse>>> listMembers(
            @Parameter(hidden = true) @GetUser User user,
            @RequestHeader(CommonConstant.HEADER_ORGANIZATION_ID) UUID organizationId,
            @Parameter(description = "Text matched against the first name, last name, full name and email")
            @RequestParam(required = false) String search,
            @Parameter(description = "Channel whose readers are listed; none lists the organization")
            @RequestParam(required = false) UUID channelId,
            @Parameter(description = "True to list only the distinct authors of live messages in the channel")
            @RequestParam(defaultValue = "false") boolean authorsOnly,
            @Parameter(description = "True to list the organization's active agents as well, for the mention list")
            @RequestParam(defaultValue = "false") boolean includeAgents) {
        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER, ChatControllerLogConstant.CHAT_MEMBERS_LIST_REQUEST);

        // Kazan's channels have no space, so its member list never narrows to one.
        List<ChatMemberResponse> response = chatMemberQueryService.listMembers(user, organizationId, search,
                channelId, null, authorsOnly, includeAgents);

        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER, ChatControllerLogConstant.CHAT_MEMBERS_LIST_COMPLETED);

        return ResponseUtil.ok(ChatControllerResponseConstant.RESPONSE_CHAT_MEMBERS_RETRIEVED, response);
    }

    /**
     * Purpose:
     * Reads the caller's unread counts for the sidebar badge.
     *
     * Bigger picture:
     * The Kazan sidebar shows how much is unread in the channel and in the caller's active threads without loading
     * any message. The work is done by {@link ChatReadStateQueryService#getUnread}.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-24
     * @param user           the authenticated user
     * @param organizationId the organization of the request, from the X-Organization-ID header
     * @return the unread counts, as a {@link ChatUnreadResponse}
     */
    @GetMapping("/unread")
    @RequiredUserAccess(OrganizationMemberRole.GUEST)
    @Operation(summary = "Get chat unread counts",
            description = "Channel count and read position, counts of the caller's active threads (not closed, not archived) above zero, "
                    + "and their total; each count stops at 100")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Successful operation"),
            @ApiResponse(responseCode = "400", description = "Missing X-Organization-ID header"),
            @ApiResponse(responseCode = "403", description = "Membership or organization disabled"),
            @ApiResponse(responseCode = "404", description = "Not a member"),
            @ApiResponse(responseCode = "500", description = "Internal server error")
    })
    public ResponseEntity<CustomResponse<ChatUnreadResponse>> getUnread(
            @Parameter(hidden = true) @GetUser User user,
            @RequestHeader(CommonConstant.HEADER_ORGANIZATION_ID) UUID organizationId) {
        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER, ChatControllerLogConstant.CHAT_UNREAD_GET_REQUEST);

        ChatUnreadResponse response = chatReadStateQueryService.getUnread(user, organizationId);

        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER, ChatControllerLogConstant.CHAT_UNREAD_GET_COMPLETED);

        return ResponseUtil.ok(ChatControllerResponseConstant.RESPONSE_CHAT_UNREAD_RETRIEVED, response);
    }

    /**
     * Purpose:
     * Reads every reader's position in the channel, or in a thread, so the client draws the read receipts of all its
     * messages from one request.
     *
     * Bigger picture:
     * Later moves arrive as realtime signals, so the client reads the positions once per conversation. The work is
     * done by {@link ChatReadStateQueryService#getReadReceipts}.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-24
     * @param user           the authenticated user
     * @param organizationId the organization of the request, from the X-Organization-ID header
     * @param channelId      the channel, or the channel of the thread
     * @param threadId       the thread, or null for the channel itself
     * @return the readers and their positions, as a {@link ChatReadReceiptsResponse}
     */
    @GetMapping("/read-receipts")
    @RequiredUserAccess(OrganizationMemberRole.GUEST)
    @Operation(summary = "Get chat read receipts",
            description = "Every reader of the channel (threadId omitted) or of the thread, with memberSince and the "
                    + "read position: ACTIVE people of the organization who read the channel, or the thread's members "
                    + "who still read its channel; agents are left out. A reader has read a message when "
                    + "(lastReadAt, lastReadMessageId) is at or after the message's (createdAt, id), and counts for it "
                    + "only when memberSince is at or before its createdAt. READ_RECEIPT signals on the topic "
                    + "/topic/organizations/{organizationId}/chat/channels/{channelId}/read-receipts "
                    + "carry later moves")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Successful operation"),
            @ApiResponse(responseCode = "400", description = "Missing X-Organization-ID header or malformed parameter"),
            @ApiResponse(responseCode = "403", description = "Membership or organization disabled"),
            @ApiResponse(responseCode = "404", description = "Channel not found or not readable (KAZ_NOT_015), or thread of the channel not found (KAZ_NOT_014)"),
            @ApiResponse(responseCode = "500", description = "Internal server error")
    })
    public ResponseEntity<CustomResponse<ChatReadReceiptsResponse>> getReadReceipts(
            @Parameter(hidden = true) @GetUser User user,
            @RequestHeader(CommonConstant.HEADER_ORGANIZATION_ID) UUID organizationId,
            @Parameter(description = "The channel, or the channel of the thread", required = true)
            @RequestParam UUID channelId,
            @Parameter(description = "The thread; omitted for the channel itself")
            @RequestParam(required = false) UUID threadId) {
        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER, ChatControllerLogConstant.CHAT_READ_RECEIPTS_GET_REQUEST);

        ChatReadReceiptsResponse response = chatReadStateQueryService.getReadReceipts(user, organizationId, channelId, threadId);

        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER, ChatControllerLogConstant.CHAT_READ_RECEIPTS_GET_COMPLETED);

        return ResponseUtil.ok(ChatControllerResponseConstant.RESPONSE_CHAT_READ_RECEIPTS_RETRIEVED, response);
    }

    /**
     * Purpose:
     * Marks the channel, or a thread, read up to a message, forward only.
     *
     * Bigger picture:
     * The position only moves forward, so a late request from another device never brings back messages already
     * read. The answer holds the new unread counts for the badge. The work is done by
     * {@link ChatReadStateService#markRead}.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-24
     * @param user           the authenticated user
     * @param organizationId the organization of the request, from the X-Organization-ID header
     * @param request        the channel, the optional thread and the last message read
     * @return the caller's unread counts after the change, as a {@link ChatUnreadResponse}
     */
    @PutMapping("/read-state")
    @RequiredUserAccess(OrganizationMemberRole.GUEST)
    @Operation(summary = "Mark chat read",
            description = "threadId null marks the channel; an older message than the stored position changes nothing. "
                    + "Returns the caller's unread counts after the change")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Successful operation"),
            @ApiResponse(responseCode = "400", description = "Missing X-Organization-ID header or malformed body"),
            @ApiResponse(responseCode = "403", description = "Membership or organization disabled"),
            @ApiResponse(responseCode = "404", description = "Channel (KAZ_NOT_015), thread of the channel (KAZ_NOT_014) or message of that conversation (KAZ_NOT_013) not found"),
            @ApiResponse(responseCode = "500", description = "Internal server error")
    })
    public ResponseEntity<CustomResponse<ChatUnreadResponse>> markRead(
            @Parameter(hidden = true) @GetUser User user,
            @RequestHeader(CommonConstant.HEADER_ORGANIZATION_ID) UUID organizationId,
            @Valid @RequestBody ChatReadStateRequest request) {
        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER, ChatControllerLogConstant.CHAT_READ_STATE_UPDATE_REQUEST);

        ChatUnreadResponse response = chatReadStateService.markRead(user, organizationId, request);

        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER, ChatControllerLogConstant.CHAT_READ_STATE_UPDATE_COMPLETED);

        return ResponseUtil.ok(ChatControllerResponseConstant.RESPONSE_CHAT_READ_STATE_UPDATED, response);
    }
}
