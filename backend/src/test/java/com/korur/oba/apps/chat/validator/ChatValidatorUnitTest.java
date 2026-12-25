package com.korur.oba.apps.chat.validator;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.catchThrowable;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

// 3. Java SDK
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.chat.constant.ChatConstant;
import com.korur.oba.apps.chat.constant.ChatExceptionLogConstant;
import com.korur.oba.apps.chat.dto.request.ChatMessageQueryRequest;
import com.korur.oba.apps.chat.entity.ChatChannel;
import com.korur.oba.apps.chat.entity.ChatMessage;
import com.korur.oba.apps.chat.entity.ChatSpaceGroup;
import com.korur.oba.apps.chat.entity.ChatThread;
import com.korur.oba.apps.chat.enums.ChatChannelPurpose;
import com.korur.oba.apps.chat.enums.ChatChannelType;
import com.korur.oba.apps.chat.enums.ChatChannelVisibility;
import com.korur.oba.apps.chat.mock_data.ChatMocks;
import com.korur.oba.apps.chat.repository.ChatMessageRepository;
import com.korur.oba.apps.chat.repository.ChatThreadRepository;
import com.korur.oba.apps.kazan.dailyupdate.entity.DailyUpdate;
import com.korur.oba.apps.kazan.dailyupdate.service.DailyUpdateQueryService;
import com.korur.oba.apps.kazan.exception.ExceptionDomainKazanError;
import com.korur.oba.apps.kazan.ticket.entity.Ticket;
import com.korur.oba.connect.livekit.properties.LiveKitProperties;
import com.korur.oba.dojo.exception.enums.ExceptionValidationError;
import com.korur.oba.dojo.exception.internal.auth.ForbiddenException;
import com.korur.oba.dojo.exception.internal.business.ConflictException;
import com.korur.oba.dojo.exception.internal.business.NotFoundException;
import com.korur.oba.dojo.exception.internal.business.ValidationException;
import com.korur.oba.dojo.exception.internal.infrastructure.ServiceUnavailableException;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.access.exception.ExceptionDomainAccessError;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.mention.dto.internal.MentionToken;
import com.korur.oba.shrine.mention.dto.internal.ParsedMentions;
import com.korur.oba.shrine.mention.enums.MentionEntityType;
import com.korur.oba.shrine.organization.enums.OrganizationMemberRole;
import com.korur.oba.shrine.organization.enums.OrganizationMemberStatus;

@ExtendWith(MockitoExtension.class)
class ChatValidatorUnitTest {

    @Mock
    private ChatMessageRepository chatMessageRepository;

    @Mock
    private ChatThreadRepository chatThreadRepository;

    @Mock
    private DailyUpdateQueryService dailyUpdateQueryService;

    private ChatValidator validator;

    private final UUID organizationId = UUID.randomUUID();
    private final User author = ChatMocks.user("Ada", "Lovelace");
    private final User other = ChatMocks.user("Alan", "Turing");

    @BeforeEach
    void setUp() {
        validator = new ChatValidator(chatMessageRepository, chatThreadRepository,
                dailyUpdateQueryService, null, new LoggingService());
    }

    private static ParsedMentions tokens(int users, int tickets) {
        List<UUID> userIds = new ArrayList<>();
        for (int index = 0; index < users; index++) {
            userIds.add(UUID.randomUUID());
        }
        List<MentionToken> ticketMentions = new ArrayList<>();
        for (int index = 0; index < tickets; index++) {
            ticketMentions.add(new MentionToken(MentionEntityType.TICKET, UUID.randomUUID()));
        }
        return new ParsedMentions(userIds, false, false, ticketMentions);
    }

    private static void assertInvalidMessage(Throwable thrown) {
        assertThat(thrown).isInstanceOf(ValidationException.class)
                .extracting("errorCode").isEqualTo(ExceptionDomainKazanError.VAL_CHAT_MESSAGE_INVALID.getCode());
    }

    @Nested
    class EnsureWithinLimits {

        @Test
        void allLimitsAtBoundary_passes() {
            assertThatCode(() -> validator.ensureWithinLimits(author.getId(), "a".repeat(2000), 10, tokens(20, 10),
                    null, null))
                    .doesNotThrowAnyException();
        }

        @Test
        void blankTextWithoutFiles_throwsValidationException() {
            assertInvalidMessage(catchThrowable(
                    () -> validator.ensureWithinLimits(author.getId(), "  \n ", 0, tokens(0, 0), null, null)));
        }

        @Test
        void nullTextWithoutFiles_throwsValidationException() {
            assertInvalidMessage(catchThrowable(
                    () -> validator.ensureWithinLimits(author.getId(), null, 0, tokens(0, 0), null, null)));
        }

        @Test
        void blankTextWithOneFile_passes() {
            assertThatCode(() -> validator.ensureWithinLimits(author.getId(), "", 1, tokens(0, 0), null, null))
                    .doesNotThrowAnyException();
        }

        @Test
        void textOf2001Characters_throwsValidationException() {
            assertInvalidMessage(catchThrowable(
                    () -> validator.ensureWithinLimits(author.getId(), "a".repeat(2001), 0, tokens(0, 0), null, null)));
        }

        @Test
        void elevenFiles_throwsValidationException() {
            assertInvalidMessage(catchThrowable(
                    () -> validator.ensureWithinLimits(author.getId(), "hi", 11, tokens(0, 0), null, null)));
        }

        @Test
        void twentyOneMentions_throwsValidationException() {
            assertInvalidMessage(catchThrowable(
                    () -> validator.ensureWithinLimits(author.getId(), "hi", 0, tokens(21, 0), null, null)));
        }

        @Test
        void elevenTicketRefs_throwsValidationException() {
            assertInvalidMessage(catchThrowable(
                    () -> validator.ensureWithinLimits(author.getId(), "hi", 0, tokens(0, 11), null, null)));
        }

        @Test
        @DisplayName("Tickets and pages count together: ten are accepted, eleven are refused")
        void mixedEntities_shareOneLimit() {
            // Arrange: a message names nine tickets and a page.
            List<MentionToken> entities = new ArrayList<>(tokens(0, 9).entities());
            entities.add(new MentionToken(MentionEntityType.KALKAN_PAGE, UUID.randomUUID()));
            ParsedMentions mentions = new ParsedMentions(List.of(), false, false, entities);

            // Act: it is checked as it is, and once more with a second page.
            Throwable ten = catchThrowable(
                    () -> validator.ensureWithinLimits(author.getId(), "hi", 0, mentions, null, null));
            entities.add(new MentionToken(MentionEntityType.KALKAN_PAGE, UUID.randomUUID()));
            Throwable eleven = catchThrowable(
                    () -> validator.ensureWithinLimits(author.getId(), "hi", 0, mentions, null, null));

            // Assert: only eleven are refused, and the refusal names the limit on references.
            assertThat(ten).isNull();
            assertInvalidMessage(eleven);
            assertThat(eleven).extracting("errorValues").isEqualTo(Map.of(ChatConstant.FIELD_TICKET_REFS, 10));
        }
    }

    @Nested
    class Lookups {

        @Test
        void messageOfAnotherOrganization_throwsNotFound() {
            UUID messageId = UUID.randomUUID();
            when(chatMessageRepository.findByIdAndOrganizationId(messageId, organizationId))
                    .thenReturn(Optional.empty());

            assertThatThrownBy(() -> validator.ensureMessageExists(organizationId, messageId))
                    .isInstanceOf(NotFoundException.class)
                    .extracting("errorCode").isEqualTo(ExceptionDomainKazanError.NOT_CHAT_MESSAGE_FOUND.getCode());
        }

        @Test
        void threadOfAnotherOrganization_throwsNotFound() {
            UUID threadId = UUID.randomUUID();
            when(chatThreadRepository.findByIdAndOrganizationId(threadId, organizationId))
                    .thenReturn(Optional.empty());

            assertThatThrownBy(() -> validator.ensureThreadExists(organizationId, threadId))
                    .isInstanceOf(NotFoundException.class)
                    .extracting("errorCode").isEqualTo(ExceptionDomainKazanError.NOT_CHAT_THREAD_FOUND.getCode());
        }

        @Test
        void mentionOfNonMember_throwsValidationException() {
            UUID member = UUID.randomUUID();
            UUID stranger = UUID.randomUUID();

            assertThatThrownBy(() -> validator.ensureMentionsAreMembers(organizationId, List.of(member, stranger),
                    List.of(member)))
                    .isInstanceOf(ValidationException.class)
                    .extracting("errorCode")
                    .isEqualTo(ExceptionDomainKazanError.VAL_CHAT_MENTION_NOT_MEMBER.getCode());
        }

        @Test
        @DisplayName("Mentioning users who can read the conversation is accepted")
        void mentionOfReaders_passes() {
            UUID reader = UUID.randomUUID();

            assertThatCode(() -> validator.ensureMentionsAreMembers(organizationId, List.of(reader),
                    List.of(reader))).doesNotThrowAnyException();
        }

        @Test
        void ticketNotAccessible_throwsNotFound() {
            Ticket found = ChatMocks.ticket("ACME-1", "Found");

            assertThatThrownBy(() -> validator.ensureTicketsAccessible(List.of(found.getId(), UUID.randomUUID()),
                    List.of(found)))
                    .isInstanceOf(NotFoundException.class)
                    .extracting("errorCode").isEqualTo(ExceptionDomainKazanError.NOT_TICKET_FOUND.getCode());
        }

        @Test
        void allTicketsAccessible_passes() {
            Ticket found = ChatMocks.ticket("ACME-1", "Found");

            assertThatCode(() -> validator.ensureTicketsAccessible(List.of(found.getId()), List.of(found)))
                    .doesNotThrowAnyException();
        }
    }

    @Nested
    class MessageRules {

        @Test
        void replyToThreadMessageFromChannel_throwsValidationException() {
            ChatMessage target = ChatMocks.message(author, organizationId, "in thread");
            target.setThread(ChatMocks.thread(organizationId, UUID.randomUUID(), author.getId()));

            assertThatThrownBy(() -> validator.ensureReplyInConversation(target, null))
                    .isInstanceOf(ValidationException.class)
                    .extracting("errorCode")
                    .isEqualTo(ExceptionDomainKazanError.VAL_CHAT_REPLY_OUTSIDE_CONVERSATION.getCode());
        }

        @Test
        void replyInSameThread_passes() {
            ChatThread thread = ChatMocks.thread(organizationId, UUID.randomUUID(), author.getId());
            ChatMessage target = ChatMocks.message(author, organizationId, "in thread");
            target.setThread(thread);

            assertThatCode(() -> validator.ensureReplyInConversation(target, thread.getId()))
                    .doesNotThrowAnyException();
        }

        @Test
        void editByNonAuthor_throwsForbidden() {
            ChatMessage message = ChatMocks.message(author, organizationId, "hi");

            assertThatThrownBy(() -> validator.ensureAuthor(message, other))
                    .isInstanceOf(ForbiddenException.class)
                    .extracting("errorCode")
                    .isEqualTo(ExceptionDomainKazanError.SEC_CANNOT_MODIFY_OTHERS_MESSAGE.getCode());
        }

        @Test
        void dailyUpdateMessage_throwsValidationException() {
            ChatMessage message = ChatMocks.dailyUpdateMessage(author, organizationId, UUID.randomUUID());

            assertThatThrownBy(() -> validator.ensureNotDailyUpdate(message))
                    .isInstanceOf(ValidationException.class)
                    .extracting("errorCode")
                    .isEqualTo(ExceptionDomainKazanError.VAL_CHAT_DAILY_UPDATE_MESSAGE_READ_ONLY.getCode());
        }

        @Test
        void cursorConflict_throwsValidationException() {
            ChatMessageQueryRequest request = new ChatMessageQueryRequest();
            request.setBefore(UUID.randomUUID());
            request.setAround(UUID.randomUUID());

            assertThatThrownBy(() -> validator.ensureSingleCursor(request))
                    .isInstanceOf(ValidationException.class)
                    .extracting("errorCode").isEqualTo(ExceptionDomainKazanError.VAL_CHAT_CURSOR_CONFLICT.getCode());
        }

        @Test
        void singleCursor_passes() {
            ChatMessageQueryRequest request = new ChatMessageQueryRequest();
            request.setAfter(UUID.randomUUID());

            assertThatCode(() -> validator.ensureSingleCursor(request)).doesNotThrowAnyException();
        }
    }

    @Nested
    class PageSize {

        @Test
        void noLimit_takesTheDefault() {
            // Act
            int pageSize = validator.ensurePageSize(null, ChatConstant.DEFAULT_SEARCH_PAGE_SIZE);

            // Assert
            assertThat(pageSize).isEqualTo(ChatConstant.DEFAULT_SEARCH_PAGE_SIZE);
        }

        @ParameterizedTest
        @ValueSource(ints = {ChatConstant.MIN_PAGE_SIZE, ChatConstant.MAX_PAGE_SIZE})
        void limitAtABound_isReturned(int limit) {
            // Act
            int pageSize = validator.ensurePageSize(limit, ChatConstant.DEFAULT_PAGE_SIZE);

            // Assert
            assertThat(pageSize).isEqualTo(limit);
        }

        @ParameterizedTest
        @ValueSource(ints = {Integer.MIN_VALUE, -1, 0, ChatConstant.MAX_PAGE_SIZE + 1, Integer.MAX_VALUE})
        void limitOutsideTheRange_isRefusedNamingTheLargestLimit(int limit) {
            // Act
            Throwable thrown = catchThrowable(() -> validator.ensurePageSize(limit, ChatConstant.DEFAULT_PAGE_SIZE));

            // Assert
            assertThat(thrown).isInstanceOf(ValidationException.class)
                    .extracting("errorCode").isEqualTo(ExceptionValidationError.VALIDATION.getCode());
            assertThat(thrown).extracting("errorValues")
                    .isEqualTo(Map.of(ChatConstant.FIELD_LIMIT, ChatConstant.MAX_PAGE_SIZE));
        }

        @Test
        void refusal_isLoggedAtWarnNeverAtError() {
            // Arrange
            LoggingService loggingService = mock(LoggingService.class);
            ChatValidator observed = new ChatValidator(chatMessageRepository, chatThreadRepository,
                    dailyUpdateQueryService, null, loggingService);

            // Act
            catchThrowable(() -> observed.ensurePageSize(0, ChatConstant.DEFAULT_PAGE_SIZE));

            // Assert
            verify(loggingService).warn(any(), eq(LogLayer.VALIDATOR),
                    eq(ChatExceptionLogConstant.CHAT_PAGE_SIZE_OUT_OF_RANGE), eq(0),
                    eq(ChatConstant.MIN_PAGE_SIZE), eq(ChatConstant.MAX_PAGE_SIZE));
            verify(loggingService, never()).error(any(), any(), any(), any(Object[].class));
        }
    }

    @Nested
    class Deletes {

        @Test
        void authorMemberMayDeleteOwnMessage() {
            ChatMessage message = ChatMocks.message(author, organizationId, "hi");

            assertThatCode(() -> validator.ensureCanDelete(message, author, OrganizationMemberRole.MEMBER))
                    .doesNotThrowAnyException();
        }

        @Test
        void adminAndOwnerMayDeleteOthersMessage() {
            ChatMessage message = ChatMocks.message(author, organizationId, "hi");

            assertThatCode(() -> validator.ensureCanDelete(message, other, OrganizationMemberRole.ADMIN))
                    .doesNotThrowAnyException();
            assertThatCode(() -> validator.ensureCanDelete(message, other, OrganizationMemberRole.OWNER))
                    .doesNotThrowAnyException();
        }

        @Test
        void memberGuestOrNonMemberDeletingOthersMessage_throwsForbidden() {
            ChatMessage message = ChatMocks.message(author, organizationId, "hi");

            OrganizationMemberRole[] refusedRoles = {OrganizationMemberRole.MEMBER, OrganizationMemberRole.GUEST, null};
            for (OrganizationMemberRole role : refusedRoles) {
                assertThatThrownBy(() -> validator.ensureCanDelete(message, other, role))
                        .isInstanceOf(ForbiddenException.class)
                        .extracting("errorCode")
                        .isEqualTo(ExceptionDomainKazanError.SEC_CANNOT_DELETE_OTHERS_MESSAGE.getCode());
            }
        }

        @Test
        void refusal_isLoggedAtWarnNeverAtError() {
            // Arrange
            LoggingService loggingService = mock(LoggingService.class);
            ChatValidator observed = new ChatValidator(chatMessageRepository, chatThreadRepository,
                    dailyUpdateQueryService, null, loggingService);
            ChatMessage message = ChatMocks.message(author, organizationId, "hi");

            // Act
            catchThrowable(() -> observed.ensureCanDelete(message, other, OrganizationMemberRole.MEMBER));

            // Assert
            verify(loggingService).warn(any(), eq(LogLayer.VALIDATOR),
                    eq(ChatExceptionLogConstant.CHAT_DELETE_NOT_ALLOWED), eq(message.getId()), eq(other.getId()),
                    eq(OrganizationMemberRole.MEMBER));
            verify(loggingService, never()).error(any(), any(), any(), any(Object[].class));
        }
    }

    @Nested
    class Pins {

        @Test
        void authorMayPin() {
            ChatMessage message = ChatMocks.message(author, organizationId, "hi");

            assertThatCode(() -> validator.ensureCanPin(message, author, OrganizationMemberRole.MEMBER))
                    .doesNotThrowAnyException();
        }

        @Test
        void adminMayPinOthersMessage() {
            ChatMessage message = ChatMocks.message(author, organizationId, "hi");

            assertThatCode(() -> validator.ensureCanPin(message, other, OrganizationMemberRole.ADMIN))
                    .doesNotThrowAnyException();
        }

        @Test
        void memberPinningOthersMessage_throwsForbidden() {
            ChatMessage message = ChatMocks.message(author, organizationId, "hi");

            assertThatThrownBy(() -> validator.ensureCanPin(message, other, OrganizationMemberRole.MEMBER))
                    .isInstanceOf(ForbiddenException.class)
                    .extracting("errorCode").isEqualTo(ExceptionDomainKazanError.SEC_CANNOT_PIN_MESSAGE.getCode());
        }

        @Test
        void fortyNinePins_passes() {
            when(chatMessageRepository.countPinnedMessages(organizationId)).thenReturn(49L);

            assertThatCode(() -> validator.ensurePinLimitNotReached(organizationId)).doesNotThrowAnyException();
        }

        @Test
        void fiftyPins_throwsValidationException() {
            when(chatMessageRepository.countPinnedMessages(organizationId)).thenReturn(50L);

            assertThatThrownBy(() -> validator.ensurePinLimitNotReached(organizationId))
                    .isInstanceOf(ValidationException.class)
                    .extracting("errorCode")
                    .isEqualTo(ExceptionDomainKazanError.VAL_CHAT_PIN_LIMIT_REACHED.getCode());
        }
    }

    @Nested
    class Reactions {

        @Test
        void singleEmoji_passes() {
            assertThatCode(() -> validator.ensureEmojiValid(UUID.randomUUID(), "👍"))
                    .doesNotThrowAnyException();
        }

        @Test
        void familyEmojiOfSeveralCodePoints_passes() {
            String family = "👨‍👩‍👧";

            assertThatCode(() -> validator.ensureEmojiValid(UUID.randomUUID(), family)).doesNotThrowAnyException();
        }

        @Test
        void twoEmoji_throwsValidationException() {
            assertThatThrownBy(() -> validator.ensureEmojiValid(UUID.randomUUID(), "👍👍"))
                    .isInstanceOf(ValidationException.class)
                    .extracting("errorCode").isEqualTo(ExceptionDomainKazanError.VAL_CHAT_REACTION_INVALID.getCode());
        }

        @Test
        void emptyEmoji_throwsValidationException() {
            assertThatThrownBy(() -> validator.ensureEmojiValid(UUID.randomUUID(), ""))
                    .isInstanceOf(ValidationException.class);
        }

        @Test
        void sixtyFiveUnits_throwsValidationException() {
            assertThatThrownBy(() -> validator.ensureEmojiValid(UUID.randomUUID(), "a".repeat(65)))
                    .isInstanceOf(ValidationException.class);
        }

        @Test
        void twentiethDistinctEmoji_passes() {
            assertThatCode(() -> validator.ensureReactionLimitNotReached(UUID.randomUUID(), false, 19))
                    .doesNotThrowAnyException();
        }

        @Test
        void twentyFirstDistinctEmoji_throwsValidationException() {
            assertThatThrownBy(() -> validator.ensureReactionLimitNotReached(UUID.randomUUID(), false, 20))
                    .isInstanceOf(ValidationException.class)
                    .extracting("errorCode").isEqualTo(ExceptionDomainKazanError.VAL_CHAT_REACTION_INVALID.getCode());
        }

        @Test
        void presentEmojiAtLimit_passes() {
            assertThatCode(() -> validator.ensureReactionLimitNotReached(UUID.randomUUID(), true, 20))
                    .doesNotThrowAnyException();
        }
    }

    @Nested
    class Threads {

        @Test
        void threadMessageAsRoot_throwsValidationException() {
            ChatMessage root = ChatMocks.message(author, organizationId, "in thread");
            root.setThread(ChatMocks.thread(organizationId, UUID.randomUUID(), author.getId()));

            assertThatThrownBy(() -> validator.ensureThreadRoot(root))
                    .isInstanceOf(ValidationException.class)
                    .extracting("errorCode").isEqualTo(ExceptionDomainKazanError.VAL_CHAT_THREAD_INVALID.getCode());
        }

        @Test
        void existingThread_throwsConflictNamingIt() {
            UUID rootId = UUID.randomUUID();
            ChatThread existing = ChatMocks.thread(organizationId, rootId, author.getId());
            when(chatThreadRepository.findByRootMessageId(rootId)).thenReturn(Optional.of(existing));

            assertThatThrownBy(() -> validator.ensureNoThreadOn(rootId))
                    .isInstanceOf(ConflictException.class)
                    .extracting("errorValues")
                    .isEqualTo(Map.of(ChatConstant.FIELD_THREAD_ID, existing.getId()));
        }

        @Test
        void allowedAutoArchiveWindows_pass() {
            for (int minutes : List.of(60, 1440, 4320, 10080)) {
                assertThatCode(() -> validator.ensureAutoArchiveMinutesValid(null, minutes))
                        .doesNotThrowAnyException();
            }
        }

        @Test
        void otherAutoArchiveWindow_throwsValidationException() {
            assertThatThrownBy(() -> validator.ensureAutoArchiveMinutesValid(UUID.randomUUID(), 61))
                    .isInstanceOf(ValidationException.class)
                    .extracting("errorCode").isEqualTo(ExceptionDomainKazanError.VAL_CHAT_THREAD_INVALID.getCode());
        }

        @Test
        void nullAutoArchiveWindow_throwsValidationException() {
            assertThatThrownBy(() -> validator.ensureAutoArchiveMinutesValid(UUID.randomUUID(), null))
                    .isInstanceOf(ValidationException.class);
        }

        @Test
        void creatorOwnerAndAdmin_canManage_memberCannot() {
            ChatThread thread = ChatMocks.thread(organizationId, UUID.randomUUID(), author.getId());

            assertThat(validator.canManageThread(thread, author.getId(), OrganizationMemberRole.MEMBER)).isTrue();
            assertThat(validator.canManageThread(thread, other.getId(), OrganizationMemberRole.OWNER)).isTrue();
            assertThat(validator.canManageThread(thread, other.getId(), OrganizationMemberRole.ADMIN)).isTrue();
            assertThat(validator.canManageThread(thread, other.getId(), OrganizationMemberRole.MEMBER)).isFalse();
            assertThat(validator.canManageThread(thread, other.getId(), null)).isFalse();
        }

        @Test
        void memberManagingOthersThread_throwsForbidden() {
            ChatThread thread = ChatMocks.thread(organizationId, UUID.randomUUID(), author.getId());

            assertThatThrownBy(() -> validator.ensureCanManageThread(thread, other, OrganizationMemberRole.MEMBER))
                    .isInstanceOf(ForbiddenException.class)
                    .extracting("errorCode").isEqualTo(ExceptionDomainKazanError.SEC_CANNOT_MANAGE_THREAD.getCode());
        }
    }

    private ChatChannel channel(ChatChannelVisibility visibility, ChatChannelPurpose purpose) {
        ChatChannel channel = ChatChannel.builder()
                .name("General")
                .organizationId(organizationId)
                .visibility(visibility)
                .purpose(purpose)
                .build();
        channel.setId(UUID.randomUUID());
        return channel;
    }

    @Nested
    class EnsureWithinLimitsWithDailyUpdate {

        @Test
        void emptyTextWithDailyUpdate_passes() {
            // Act and Assert
            assertThatCode(() -> validator.ensureWithinLimits(author.getId(), null, 0, tokens(0, 0),
                    UUID.randomUUID(), null)).doesNotThrowAnyException();
        }

        @Test
        void emptyTextWithoutDailyUpdateOrFiles_isRefused() {
            // Act and Assert
            assertInvalidMessage(catchThrowable(
                    () -> validator.ensureWithinLimits(author.getId(), " ", 0, tokens(0, 0), null, null)));
        }
    }

    @Nested
    class EnsureThreadInChannel {

        @Test
        void threadOfTheChannel_passes() {
            // Arrange
            ChatThread thread = ChatMocks.thread(organizationId, UUID.randomUUID(), author.getId());

            // Act and Assert
            assertThatCode(() -> validator.ensureThreadInChannel(thread, thread.getChannelId()))
                    .doesNotThrowAnyException();
        }

        @Test
        void threadOfAnotherChannel_isNotFound() {
            // Arrange
            ChatThread thread = ChatMocks.thread(organizationId, UUID.randomUUID(), author.getId());

            // Act and Assert
            assertThatThrownBy(() -> validator.ensureThreadInChannel(thread, UUID.randomUUID()))
                    .isInstanceOf(NotFoundException.class)
                    .extracting("errorCode").isEqualTo(ExceptionDomainKazanError.NOT_CHAT_THREAD_FOUND.getCode());
        }
    }

    @Nested
    @DisplayName("Keep a voice channel on the General purpose")
    class EnsureVoiceChannelGeneral {

        @Test
        @DisplayName("A voice channel with the General purpose passes")
        void voiceGeneral_passes() {
            // Act and Assert
            assertThatCode(() -> validator.ensureVoiceChannelGeneral(null, ChatChannelType.VOICE,
                    ChatChannelPurpose.GENERAL)).doesNotThrowAnyException();
        }

        @ParameterizedTest
        @ValueSource(strings = {"DAILY_UPDATES", "PULL_REQUESTS"})
        @DisplayName("A voice channel with a purpose that posts messages is refused")
        void voiceWithPostingPurpose_isRefused(String purpose) {
            // Act and Assert
            assertThatThrownBy(() -> validator.ensureVoiceChannelGeneral(UUID.randomUUID(), ChatChannelType.VOICE,
                    ChatChannelPurpose.valueOf(purpose)))
                    .isInstanceOf(ValidationException.class)
                    .extracting("errorCode").isEqualTo(ExceptionDomainKazanError.VAL_CHAT_VOICE_PURPOSE.getCode());
        }

        @Test
        @DisplayName("A text channel keeps every purpose")
        void textWithDailyUpdates_passes() {
            // Act and Assert
            assertThatCode(() -> validator.ensureVoiceChannelGeneral(null, ChatChannelType.TEXT,
                    ChatChannelPurpose.DAILY_UPDATES)).doesNotThrowAnyException();
        }
    }

    @Nested
    @DisplayName("Put only a General channel into a space of its organization")
    class EnsureChannelSpace {

        @Test
        @DisplayName("A request that names no space passes")
        void noSpace_passes() {
            // Act and Assert
            assertThatCode(() -> validator.ensureChannelSpace(UUID.randomUUID(), ChatChannelPurpose.DAILY_UPDATES,
                    null, false)).doesNotThrowAnyException();
        }

        @Test
        @DisplayName("A General channel naming a live space of its organization passes")
        void generalInSpaceOfOrganization_passes() {
            // Act and Assert
            assertThatCode(() -> validator.ensureChannelSpace(UUID.randomUUID(), ChatChannelPurpose.GENERAL,
                    UUID.randomUUID(), true)).doesNotThrowAnyException();
        }

        @Test
        @DisplayName("A space that is not a live space of the organization is refused")
        void spaceNotOfOrganization_isRefused() {
            // Act and Assert
            assertThatThrownBy(() -> validator.ensureChannelSpace(UUID.randomUUID(), ChatChannelPurpose.GENERAL,
                    UUID.randomUUID(), false))
                    .isInstanceOf(ValidationException.class)
                    .extracting("errorCode")
                    .isEqualTo(ExceptionDomainKazanError.VAL_CHAT_CHANNEL_SPACE_MISMATCH.getCode());
        }

        @Test
        @DisplayName("A purpose channel naming any space is refused")
        void purposeChannelWithSpace_isRefused() {
            // Act and Assert
            assertThatThrownBy(() -> validator.ensureChannelSpace(UUID.randomUUID(), ChatChannelPurpose.PULL_REQUESTS,
                    UUID.randomUUID(), true))
                    .isInstanceOf(ValidationException.class)
                    .extracting("errorCode")
                    .isEqualTo(ExceptionDomainKazanError.VAL_CHAT_CHANNEL_SPACE_MISMATCH.getCode());
        }
    }

    @Nested
    @DisplayName("Put a channel only into a group of its own space")
    class EnsureChannelSpaceGroup {

        @Test
        @DisplayName("A group of the channel's space passes")
        void groupOfTheChannelSpace_passes() {
            // Arrange
            UUID spaceId = UUID.randomUUID();
            ChatSpaceGroup group = ChatSpaceGroup.builder().name("Projects").spaceId(spaceId).build();

            // Act and Assert
            assertThatCode(() -> validator.ensureChannelSpaceGroup(spaceId, group)).doesNotThrowAnyException();
        }

        @Test
        @DisplayName("A group of another space is refused")
        void groupOfAnotherSpace_isRefused() {
            // Arrange
            ChatSpaceGroup group = ChatSpaceGroup.builder().name("Projects").spaceId(UUID.randomUUID()).build();

            // Act and Assert
            assertThatThrownBy(() -> validator.ensureChannelSpaceGroup(UUID.randomUUID(), group))
                    .isInstanceOf(ValidationException.class)
                    .extracting("errorCode")
                    .isEqualTo(ExceptionDomainKazanError.VAL_CHAT_CHANNEL_SPACE_MISMATCH.getCode());
        }

        @Test
        @DisplayName("A channel without a space, a purpose channel, goes into no group")
        void channelWithoutSpace_isRefused() {
            // Arrange
            ChatSpaceGroup group = ChatSpaceGroup.builder().name("Projects").spaceId(UUID.randomUUID()).build();

            // Act and Assert
            assertThatThrownBy(() -> validator.ensureChannelSpaceGroup(null, group))
                    .isInstanceOf(ValidationException.class)
                    .extracting("errorCode")
                    .isEqualTo(ExceptionDomainKazanError.VAL_CHAT_CHANNEL_SPACE_MISMATCH.getCode());
        }
    }

    @Nested
    @DisplayName("Keep a channel on its side of General when its purpose changes")
    class EnsurePurposeChangeKeepsSpace {

        @Test
        @DisplayName("A General channel that stays General passes")
        void generalStaysGeneral_passes() {
            // Act and Assert
            assertThatCode(() -> validator.ensurePurposeChangeKeepsSpace(UUID.randomUUID(),
                    ChatChannelPurpose.GENERAL, ChatChannelPurpose.GENERAL)).doesNotThrowAnyException();
        }

        @Test
        @DisplayName("A change between two purposes other than General passes")
        void purposeToOtherPurpose_passes() {
            // Act and Assert
            assertThatCode(() -> validator.ensurePurposeChangeKeepsSpace(UUID.randomUUID(),
                    ChatChannelPurpose.DAILY_UPDATES, ChatChannelPurpose.PULL_REQUESTS)).doesNotThrowAnyException();
        }

        @Test
        @DisplayName("A General channel taking another purpose is refused")
        void generalToPurpose_isRefused() {
            // Act and Assert
            assertThatThrownBy(() -> validator.ensurePurposeChangeKeepsSpace(UUID.randomUUID(),
                    ChatChannelPurpose.GENERAL, ChatChannelPurpose.DAILY_UPDATES))
                    .isInstanceOf(ValidationException.class)
                    .extracting("errorCode")
                    .isEqualTo(ExceptionDomainKazanError.VAL_CHAT_CHANNEL_SPACE_MISMATCH.getCode());
        }

        @Test
        @DisplayName("A purpose channel becoming General is refused")
        void purposeToGeneral_isRefused() {
            // Act and Assert
            assertThatThrownBy(() -> validator.ensurePurposeChangeKeepsSpace(UUID.randomUUID(),
                    ChatChannelPurpose.PULL_REQUESTS, ChatChannelPurpose.GENERAL))
                    .isInstanceOf(ValidationException.class)
                    .extracting("errorCode")
                    .isEqualTo(ExceptionDomainKazanError.VAL_CHAT_CHANNEL_SPACE_MISMATCH.getCode());
        }
    }

    @Nested
    @DisplayName("Allow messages only in a text channel")
    class EnsureTextChannel {

        @Test
        @DisplayName("A text channel passes")
        void textChannel_passes() {
            // Arrange
            ChatChannel channel = channel(ChatChannelVisibility.PUBLIC, ChatChannelPurpose.GENERAL);

            // Act and Assert
            assertThatCode(() -> validator.ensureTextChannel(channel)).doesNotThrowAnyException();
        }

        @Test
        @DisplayName("A voice channel holds no messages and is refused")
        void voiceChannel_isRefused() {
            // Arrange
            ChatChannel channel = channel(ChatChannelVisibility.PUBLIC, ChatChannelPurpose.GENERAL);
            channel.setType(ChatChannelType.VOICE);

            // Act and Assert
            assertThatThrownBy(() -> validator.ensureTextChannel(channel))
                    .isInstanceOf(ValidationException.class)
                    .extracting("errorCode").isEqualTo(ExceptionDomainKazanError.VAL_CHAT_CHANNEL_NOT_TEXT.getCode());
        }
    }

    @Nested
    @DisplayName("Ensuring a channel is a voice channel before anyone joins it")
    class EnsureVoiceChannel {

        @Test
        @DisplayName("A voice channel passes")
        void voiceChannel_passes() {
            // Arrange
            ChatChannel channel = channel(ChatChannelVisibility.PUBLIC, ChatChannelPurpose.GENERAL);
            channel.setType(ChatChannelType.VOICE);

            // Act and Assert
            assertThatCode(() -> validator.ensureVoiceChannel(channel)).doesNotThrowAnyException();
        }

        @Test
        @DisplayName("A text channel has no room to join and is refused")
        void textChannel_isRefused() {
            // Arrange
            ChatChannel channel = channel(ChatChannelVisibility.PUBLIC, ChatChannelPurpose.GENERAL);

            // Act and Assert
            assertThatThrownBy(() -> validator.ensureVoiceChannel(channel))
                    .isInstanceOf(ValidationException.class)
                    .extracting("errorCode").isEqualTo(ExceptionDomainKazanError.VAL_CHAT_CHANNEL_NOT_VOICE.getCode());
        }
    }

    @Nested
    @DisplayName("Ensuring the media server is configured before a voice token is signed")
    class EnsureVoiceConfigured {

        @Test
        @DisplayName("A configured LiveKit passes")
        void configured_passes() {
            // Arrange
            LiveKitProperties properties = new LiveKitProperties();
            properties.setPublicUrl("wss://livekit.example.test");
            properties.setInternalUrl("http://livekit-service:7880");
            properties.setApiKey("kazan-test");
            properties.setApiSecret("a-livekit-api-secret-of-at-least-32-bytes");

            // Act and Assert
            assertThatCode(() -> validator.ensureVoiceConfigured(UUID.randomUUID(), properties))
                    .doesNotThrowAnyException();
        }

        @Test
        @DisplayName("Without LiveKit voice is unavailable")
        void notConfigured_isUnavailable() {
            // Arrange
            LiveKitProperties properties = new LiveKitProperties();

            // Act and Assert
            assertThatThrownBy(() -> validator.ensureVoiceConfigured(UUID.randomUUID(), properties))
                    .isInstanceOf(ServiceUnavailableException.class)
                    .extracting("errorCode").isEqualTo(ExceptionDomainKazanError.UPS_VOICE_UNAVAILABLE.getCode());
        }
    }

    @Nested
    class EnsureDailyUpdatesPurposeFree {

        @Test
        void noLiveHolder_passes() {
            // Act and Assert
            assertThatCode(() -> validator.ensurePurposeFree(UUID.randomUUID(), null, ChatChannelPurpose.DAILY_UPDATES, null))
                    .doesNotThrowAnyException();
        }

        @Test
        void channelHoldingThePurposeItself_passes() {
            // Arrange
            UUID channelId = UUID.randomUUID();

            // Act and Assert
            assertThatCode(() -> validator.ensurePurposeFree(UUID.randomUUID(), channelId, ChatChannelPurpose.DAILY_UPDATES, channelId))
                    .doesNotThrowAnyException();
        }

        @Test
        void anotherChannelHoldsThePurposeOnCreate_isRefusedWithSta016() {
            // Act and Assert
            assertThatThrownBy(() -> validator.ensurePurposeFree(UUID.randomUUID(), null, ChatChannelPurpose.DAILY_UPDATES,
                    UUID.randomUUID()))
                    .isInstanceOf(ConflictException.class)
                    .extracting("errorCode")
                    .isEqualTo(ExceptionDomainKazanError.STA_CHAT_PURPOSE_TAKEN.getCode());
        }

        @Test
        void anotherChannelHoldsThePurposeOnChange_isRefusedWithSta016() {
            // Act and Assert
            assertThatThrownBy(() -> validator.ensurePurposeFree(UUID.randomUUID(),
                    UUID.randomUUID(), ChatChannelPurpose.DAILY_UPDATES, UUID.randomUUID()))
                    .isInstanceOf(ConflictException.class)
                    .extracting("errorCode")
                    .isEqualTo(ExceptionDomainKazanError.STA_CHAT_PURPOSE_TAKEN.getCode());
        }

        @Test
        void pullRequestsNoLiveHolder_passes() {
            // Act and Assert
            assertThatCode(() -> validator.ensurePurposeFree(UUID.randomUUID(), null, ChatChannelPurpose.PULL_REQUESTS, null))
                    .doesNotThrowAnyException();
        }

        @Test
        void pullRequestsChannelHoldingThePurposeItself_passes() {
            // Arrange
            UUID channelId = UUID.randomUUID();

            // Act and Assert
            assertThatCode(() -> validator.ensurePurposeFree(UUID.randomUUID(), channelId, ChatChannelPurpose.PULL_REQUESTS, channelId))
                    .doesNotThrowAnyException();
        }

        @Test
        void pullRequestsHeldByAnotherChannel_isRefusedWithSta016() {
            // Act and Assert
            assertThatThrownBy(() -> validator.ensurePurposeFree(UUID.randomUUID(), null, ChatChannelPurpose.PULL_REQUESTS,
                    UUID.randomUUID()))
                    .isInstanceOf(ConflictException.class)
                    .extracting("errorCode")
                    .isEqualTo(ExceptionDomainKazanError.STA_CHAT_PURPOSE_TAKEN.getCode());
        }
    }

    @Nested
    @DisplayName("ensureSpaceMembersActive: only active members are named on a space")
    class EnsureSpaceMembersActive {

        @Test
        @DisplayName("Users who are all ACTIVE members pass")
        void activeMembers_pass() {
            // Act and Assert: a user who is an ACTIVE member passes.
            assertThatCode(() -> validator.ensureSpaceMembersActive(organizationId, List.of(other.getId()),
                    Map.of(other.getId(), OrganizationMemberStatus.ACTIVE))).doesNotThrowAnyException();
        }

        @Test
        @DisplayName("A user without a membership is refused")
        void userWithoutMembership_isRefused() {
            // Act and Assert: a user with no membership is refused with the space member code.
            assertThatThrownBy(() -> validator.ensureSpaceMembersActive(organizationId, List.of(other.getId()),
                    Map.of()))
                    .isInstanceOf(ValidationException.class)
                    .extracting("errorCode")
                    .isEqualTo(ExceptionDomainKazanError.VAL_CHAT_SPACE_MEMBER_INVALID.getCode());
        }

        @Test
        @DisplayName("A member who is not ACTIVE is refused")
        void disabledMember_isRefused() {
            // Act and Assert: a DISABLED member is refused with the space member code.
            assertThatThrownBy(() -> validator.ensureSpaceMembersActive(organizationId, List.of(other.getId()),
                    Map.of(other.getId(), OrganizationMemberStatus.DISABLED)))
                    .isInstanceOf(ValidationException.class)
                    .extracting("errorCode")
                    .isEqualTo(ExceptionDomainKazanError.VAL_CHAT_SPACE_MEMBER_INVALID.getCode());
        }
    }

    @Nested
    @DisplayName("ensureSpaceLimitNotReached: an organization has at most 50 spaces")
    class EnsureSpaceLimitNotReached {

        @Test
        @DisplayName("An organization below the limit may add a space")
        void belowLimit_passes() {
            // Act and Assert: one space below the limit passes.
            assertThatCode(() -> validator.ensureSpaceLimitNotReached(organizationId,
                    ChatConstant.MAX_SPACES_PER_ORGANIZATION - 1)).doesNotThrowAnyException();
        }

        @Test
        @DisplayName("An organization at the limit is refused another space")
        void atLimit_isRefused() {
            // Act and Assert: an organization at the limit is refused with the limit code.
            assertThatThrownBy(() -> validator.ensureSpaceLimitNotReached(organizationId,
                    ChatConstant.MAX_SPACES_PER_ORGANIZATION))
                    .isInstanceOf(ValidationException.class)
                    .extracting("errorCode")
                    .isEqualTo(ExceptionDomainKazanError.VAL_CHAT_SPACE_LIMIT_REACHED.getCode());
        }
    }

    @Nested
    @DisplayName("ensureSpaceEmpty: a space with channels is not deleted")
    class EnsureSpaceEmpty {

        @Test
        @DisplayName("A space without channels passes")
        void emptySpace_passes() {
            // Act and Assert: a space without a live channel passes.
            assertThatCode(() -> validator.ensureSpaceEmpty(UUID.randomUUID(), false)).doesNotThrowAnyException();
        }

        @Test
        @DisplayName("A space that holds a channel is a conflict")
        void spaceWithChannels_isConflict() {
            // Act and Assert: a space with a live channel is refused with the not-empty code.
            assertThatThrownBy(() -> validator.ensureSpaceEmpty(UUID.randomUUID(), true))
                    .isInstanceOf(ConflictException.class)
                    .extracting("errorCode").isEqualTo(ExceptionDomainKazanError.STA_CHAT_SPACE_NOT_EMPTY.getCode());
        }
    }

    @Nested
    @DisplayName("ensureCanRemoveSpaceMember: who may take a user off a space's list")
    class EnsureCanRemoveSpaceMember {

        @Test
        @DisplayName("An owner or admin removes someone else")
        void ownerOrAdmin_removesAnyone() {
            // Arrange: an owner or admin takes off another user, as passed below.

            // Act and Assert: the removal is allowed.
            assertThatCode(() -> validator.ensureCanRemoveSpaceMember(UUID.randomUUID(), author.getId(), true,
                    other.getId())).doesNotThrowAnyException();
        }

        @Test
        @DisplayName("A member leaves a space")
        void member_leaves() {
            // Arrange: a member takes themselves off, as passed below.

            // Act and Assert: leaving is allowed.
            assertThatCode(() -> validator.ensureCanRemoveSpaceMember(UUID.randomUUID(), author.getId(), false,
                    author.getId())).doesNotThrowAnyException();
        }

        @Test
        @DisplayName("A member who removes someone else is refused")
        void memberRemovesOther_isForbidden() {
            // Arrange: a member takes off another user, as passed below.

            // Act and Assert: the removal is refused with the removal code.
            assertThatThrownBy(() -> validator.ensureCanRemoveSpaceMember(UUID.randomUUID(), author.getId(), false,
                    other.getId()))
                    .isInstanceOf(ForbiddenException.class)
                    .extracting("errorCode")
                    .isEqualTo(ExceptionDomainKazanError.SEC_CHAT_SPACE_MEMBER_REMOVE_REFUSED.getCode());
        }
    }

    @Nested
    @DisplayName("ensureSpaceOrganizationGroupsLive: only live groups of the organization are assigned to a space")
    class EnsureSpaceOrganizationGroupsLive {

        @Test
        @DisplayName("Groups that are all live groups of the organization pass")
        void liveGroups_pass() {
            // Arrange: both requested groups are live groups of the organization.
            UUID firstGroupId = UUID.randomUUID();
            UUID secondGroupId = UUID.randomUUID();

            // Act and Assert: the check passes.
            assertThatCode(() -> validator.ensureSpaceOrganizationGroupsLive(UUID.randomUUID(),
                    List.of(firstGroupId, secondGroupId), List.of(secondGroupId, firstGroupId)))
                    .doesNotThrowAnyException();
        }

        @Test
        @DisplayName("A group that is missing, deleted or of another organization is not found")
        void groupNotLive_isNotFound() {
            // Arrange: the second requested group is not among the live groups.
            UUID liveGroupId = UUID.randomUUID();
            UUID otherGroupId = UUID.randomUUID();

            // Act and Assert: the check answers as a missing group.
            assertThatThrownBy(() -> validator.ensureSpaceOrganizationGroupsLive(UUID.randomUUID(),
                    List.of(liveGroupId, otherGroupId), List.of(liveGroupId)))
                    .isInstanceOf(NotFoundException.class)
                    .extracting("errorCode")
                    .isEqualTo(ExceptionDomainAccessError.NOT_GROUP_FOUND.getCode());
        }
    }

    @Nested
    @DisplayName("ensureSpaceOrganizationGroupLimitNotExceeded: how many organization groups a space carries")
    class EnsureSpaceOrganizationGroupLimitNotExceeded {

        @Test
        @DisplayName("A space with 50 groups is within its limit")
        void fiftyGroups_pass() {
            // Arrange: a space that carries exactly the most groups allowed, as passed below.

            // Act and Assert: the check passes.
            assertThatCode(() -> validator.ensureSpaceOrganizationGroupLimitNotExceeded(UUID.randomUUID(), 50))
                    .doesNotThrowAnyException();
        }

        @Test
        @DisplayName("A space with 51 groups is refused")
        void fiftyOneGroups_areRefused() {
            // Arrange: a space that carries one group more than allowed, as passed below.

            // Act and Assert: the check refuses it with the group limit code.
            assertThatThrownBy(() -> validator.ensureSpaceOrganizationGroupLimitNotExceeded(UUID.randomUUID(), 51))
                    .isInstanceOf(ValidationException.class)
                    .extracting("errorCode")
                    .isEqualTo(ExceptionDomainKazanError.VAL_CHAT_SPACE_ORGANIZATION_GROUP_LIMIT_REACHED.getCode());
        }
    }

    @Nested
    @DisplayName("ensureSpaceGroupLimitNotReached: a space has at most 50 groups")
    class EnsureSpaceGroupLimitNotReached {

        @Test
        @DisplayName("A space below the limit takes another group")
        void belowLimit_passes() {
            // Arrange: a space with 49 groups.
            long liveGroups = 49;

            // Act and Assert: the check passes.
            assertThatCode(() -> validator.ensureSpaceGroupLimitNotReached(UUID.randomUUID(), liveGroups))
                    .doesNotThrowAnyException();
        }

        @Test
        @DisplayName("A space with 50 groups takes no more")
        void atLimit_isRefused() {
            // Arrange: a space with 50 groups.
            long liveGroups = 50;

            // Act and Assert: the check refuses another group with KAZ_VAL_124.
            assertThatThrownBy(() -> validator.ensureSpaceGroupLimitNotReached(UUID.randomUUID(), liveGroups))
                    .isInstanceOf(ValidationException.class)
                    .extracting("errorCode")
                    .isEqualTo(ExceptionDomainKazanError.VAL_CHAT_SPACE_GROUP_LIMIT_REACHED.getCode());
        }
    }

    @Nested
    @DisplayName("ensureLayoutCurrent: an order names exactly the live items, each once")
    class EnsureLayoutCurrent {

        @Test
        @DisplayName("An order naming every live item once, in any order, passes")
        void everyLiveItemOnce_passes() {
            // Arrange: two live items.
            UUID first = UUID.randomUUID();
            UUID second = UUID.randomUUID();

            // Act and Assert: an order naming both once, the other way round, is accepted.
            assertThatCode(() -> validator.ensureLayoutCurrent(UUID.randomUUID(), List.of(first, second),
                    List.of(second, first))).doesNotThrowAnyException();
        }

        @Test
        @DisplayName("An order missing an item added meanwhile is stale")
        void missingItem_isStale() {
            // Arrange: a second live item the order does not know of.
            UUID first = UUID.randomUUID();

            // Act and Assert: the order is refused as stale.
            assertThatThrownBy(() -> validator.ensureLayoutCurrent(UUID.randomUUID(),
                    List.of(first, UUID.randomUUID()), List.of(first)))
                    .isInstanceOf(ConflictException.class)
                    .extracting("errorCode")
                    .isEqualTo(ExceptionDomainKazanError.STA_CHAT_SPACE_LAYOUT_STALE.getCode());
        }

        @Test
        @DisplayName("An order naming an item removed meanwhile is stale")
        void removedItem_isStale() {
            // Arrange: one live item, and an order that also names one that is gone.
            UUID first = UUID.randomUUID();

            // Act and Assert: the order is refused as stale.
            assertThatThrownBy(() -> validator.ensureLayoutCurrent(UUID.randomUUID(), List.of(first),
                    List.of(first, UUID.randomUUID())))
                    .isInstanceOf(ConflictException.class)
                    .extracting("errorCode")
                    .isEqualTo(ExceptionDomainKazanError.STA_CHAT_SPACE_LAYOUT_STALE.getCode());
        }

        @Test
        @DisplayName("An order naming an item twice is stale even when it names every live item")
        void repeatedItem_isStale() {
            // Arrange: two live items, and an order that names the first one twice.
            UUID first = UUID.randomUUID();
            UUID second = UUID.randomUUID();

            // Act and Assert: the order is refused as stale.
            assertThatThrownBy(() -> validator.ensureLayoutCurrent(UUID.randomUUID(), List.of(first, second),
                    List.of(first, second, first)))
                    .isInstanceOf(ConflictException.class)
                    .extracting("errorCode")
                    .isEqualTo(ExceptionDomainKazanError.STA_CHAT_SPACE_LAYOUT_STALE.getCode());
        }
    }

    @Nested
    @DisplayName("ensureSpaceOrganizationGroupAssigned: only an assigned group is taken off a space")
    class EnsureSpaceOrganizationGroupAssigned {

        @Test
        @DisplayName("A group whose assignment was taken off passes")
        void assignedGroup_passes() {
            // Arrange: one assignment was taken off, as passed below.

            // Act and Assert: the check passes.
            assertThatCode(() -> validator.ensureSpaceOrganizationGroupAssigned(UUID.randomUUID(), UUID.randomUUID(),
                    1)).doesNotThrowAnyException();
        }

        @Test
        @DisplayName("A group not assigned to the space is not found")
        void unassignedGroup_isNotFound() {
            // Arrange: no assignment was taken off, as passed below.

            // Act and Assert: the check answers as a group not assigned to the space.
            assertThatThrownBy(() -> validator.ensureSpaceOrganizationGroupAssigned(UUID.randomUUID(),
                    UUID.randomUUID(), 0))
                    .isInstanceOf(NotFoundException.class)
                    .extracting("errorCode")
                    .isEqualTo(ExceptionDomainKazanError.NOT_CHAT_SPACE_ORGANIZATION_GROUP_FOUND.getCode());
        }
    }

    @Nested
    class EnsureDailyUpdateEntry {

        private final UUID dailyUpdateId = UUID.randomUUID();

        private void givenUpdateBy(User updateAuthor) {
            givenUpdate(updateAuthor, organizationId);
        }

        private void givenUpdate(User updateAuthor, UUID updateOrganizationId) {
            DailyUpdate dailyUpdate = DailyUpdate.builder()
                    .author(updateAuthor)
                    .organizationId(updateOrganizationId)
                    .focus("focus")
                    .build();
            dailyUpdate.setId(dailyUpdateId);
            when(dailyUpdateQueryService.findDailyUpdate(dailyUpdateId)).thenReturn(Optional.of(dailyUpdate));
        }

        @Test
        void ownUpdateInTheUpdatesChannel_passes() {
            // Arrange
            givenUpdateBy(author);
            when(chatMessageRepository.existsByDailyUpdateIdWithDeleted(dailyUpdateId)).thenReturn(false);

            // Act and Assert
            assertThatCode(() -> validator.ensureDailyUpdateEntry(author, organizationId,
                    channel(ChatChannelVisibility.PUBLIC, ChatChannelPurpose.DAILY_UPDATES), dailyUpdateId))
                    .doesNotThrowAnyException();
        }

        @Test
        void anotherAuthorsUpdate_isForbidden() {
            // Arrange
            givenUpdateBy(other);

            // Act and Assert
            assertThatThrownBy(() -> validator.ensureDailyUpdateEntry(author, organizationId,
                    channel(ChatChannelVisibility.PUBLIC, ChatChannelPurpose.DAILY_UPDATES), dailyUpdateId))
                    .isInstanceOf(ForbiddenException.class)
                    .extracting("errorCode")
                    .isEqualTo(ExceptionDomainKazanError.SEC_CANNOT_POST_OTHERS_UPDATE.getCode());
            verify(chatMessageRepository, never()).existsByDailyUpdateIdWithDeleted(any());
        }

        @Test
        void generalChannel_isRefused() {
            // Arrange
            givenUpdateBy(author);

            // Act and Assert
            assertThatThrownBy(() -> validator.ensureDailyUpdateEntry(author, organizationId,
                    channel(ChatChannelVisibility.PUBLIC, ChatChannelPurpose.GENERAL), dailyUpdateId))
                    .isInstanceOf(ValidationException.class)
                    .extracting("errorCode")
                    .isEqualTo(ExceptionDomainKazanError.VAL_CHAT_DAILY_UPDATE_CHANNEL.getCode());
        }

        @Test
        void secondEntry_isAConflict() {
            // Arrange
            givenUpdateBy(author);
            when(chatMessageRepository.existsByDailyUpdateIdWithDeleted(dailyUpdateId)).thenReturn(true);

            // Act and Assert
            assertThatThrownBy(() -> validator.ensureDailyUpdateEntry(author, organizationId,
                    channel(ChatChannelVisibility.PUBLIC, ChatChannelPurpose.DAILY_UPDATES), dailyUpdateId))
                    .isInstanceOf(ConflictException.class)
                    .extracting("errorCode")
                    .isEqualTo(ExceptionDomainKazanError.STA_CHAT_DAILY_UPDATE_POSTED.getCode());
        }

        @Test
        void missingUpdate_isNotFound() {
            // Arrange
            when(dailyUpdateQueryService.findDailyUpdate(dailyUpdateId)).thenReturn(Optional.empty());

            // Act and Assert
            assertThatThrownBy(() -> validator.ensureDailyUpdateEntry(author, organizationId,
                    channel(ChatChannelVisibility.PUBLIC, ChatChannelPurpose.DAILY_UPDATES), dailyUpdateId))
                    .isInstanceOf(NotFoundException.class)
                    .extracting("errorCode").isEqualTo(ExceptionDomainKazanError.NOT_DAILY_UPDATE_FOUND.getCode());
        }

        @Test
        void ownUpdateOfAnotherOrganization_isNotFound() {
            // Arrange
            givenUpdate(author, UUID.randomUUID());

            // Act and Assert
            assertThatThrownBy(() -> validator.ensureDailyUpdateEntry(author, organizationId,
                    channel(ChatChannelVisibility.PUBLIC, ChatChannelPurpose.DAILY_UPDATES), dailyUpdateId))
                    .isInstanceOf(NotFoundException.class)
                    .extracting("errorCode").isEqualTo(ExceptionDomainKazanError.NOT_DAILY_UPDATE_FOUND.getCode());
            verify(chatMessageRepository, never()).existsByDailyUpdateIdWithDeleted(any());
        }

        @Test
        void ownUpdateWithoutOrganization_isNotFound() {
            // Arrange
            givenUpdate(author, null);

            // Act and Assert
            assertThatThrownBy(() -> validator.ensureDailyUpdateEntry(author, organizationId,
                    channel(ChatChannelVisibility.PUBLIC, ChatChannelPurpose.DAILY_UPDATES), dailyUpdateId))
                    .isInstanceOf(NotFoundException.class)
                    .extracting("errorCode").isEqualTo(ExceptionDomainKazanError.NOT_DAILY_UPDATE_FOUND.getCode());
        }
    }
}
