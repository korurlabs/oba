package com.korur.oba.apps.chat.service.impl;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

// 3. Java SDK
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.chat.dto.request.ChatDirectOpenRequest;
import com.korur.oba.apps.chat.dto.request.ChatGroupCreateRequest;
import com.korur.oba.apps.chat.entity.ChatChannel;
import com.korur.oba.apps.chat.mock_data.ChatMocks;
import com.korur.oba.apps.chat.repository.ChatChannelMemberRepository;
import com.korur.oba.apps.chat.repository.ChatChannelRepository;
import com.korur.oba.apps.chat.repository.ChatMessageRepository;
import com.korur.oba.apps.chat.service.ChatDirectQueryService;
import com.korur.oba.apps.chat.validator.ChatValidator;
import com.korur.oba.dojo.exception.internal.business.ValidationException;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.access.enums.App;
import com.korur.oba.shrine.access.exception.ExceptionDomainAccessError;
import com.korur.oba.shrine.access.service.AppAccessQueryService;
import com.korur.oba.shrine.access.validator.AppAccessValidator;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.organization.dto.projection.OrganizationMemberKindSummaryProjection;
import com.korur.oba.shrine.organization.service.OrganizationMemberQueryService;

/**
 * The people put in a direct conversation must be able to open Chat. The app check runs through the real
 * {@link AppAccessValidator}, so only a stubbed Chat holder passes and a Kazan grant counts for nothing.
 */
@ExtendWith(MockitoExtension.class)
class ChatDirectServiceImplUnitTest {

    @Mock
    private ChatChannelRepository chatChannelRepository;
    @Mock
    private ChatChannelMemberRepository chatChannelMemberRepository;
    @Mock
    private ChatMessageRepository chatMessageRepository;
    @Mock
    private ChatDirectQueryService chatDirectQueryService;
    @Mock
    private ChatValidator chatValidator;
    @Mock
    private OrganizationMemberQueryService organizationMemberQueryService;
    @Mock
    private AppAccessQueryService appAccessQueryService;
    @Mock
    private ApplicationEventPublisher applicationEventPublisher;
    @Mock
    private LoggingService loggingService;

    private ChatDirectServiceImpl service;

    private final UUID organizationId = UUID.randomUUID();
    private final User caller = ChatMocks.user("Ada", "Lovelace");
    private final User grace = ChatMocks.user("Grace", "Hopper");
    private final User alan = ChatMocks.user("Alan", "Turing");

    @BeforeEach
    void setUp() {
        AppAccessValidator appAccessValidator = new AppAccessValidator(appAccessQueryService, loggingService);
        service = new ChatDirectServiceImpl(chatChannelRepository, chatChannelMemberRepository, chatMessageRepository,
                chatDirectQueryService, chatValidator, organizationMemberQueryService, appAccessValidator,
                applicationEventPublisher, loggingService, Clock.fixed(Instant.now(), ZoneOffset.UTC));
        when(organizationMemberQueryService.listActiveMemberKindSummaries(eq(organizationId), any(Instant.class)))
                .thenReturn(List.of(member(caller), member(grace), member(alan)));
    }

    @Nested
    @DisplayName("Open a direct message")
    class OpenDirect {

        @Test
        @DisplayName("A person who cannot open Chat is refused with APP_VAL_002 and no conversation is stored")
        void personWithoutChat_isRefusedWithApp002AndStoresNothing() {
            // Arrange: Grace holds no app at all
            when(appAccessQueryService.findUserIdsWithAppAccess(organizationId, App.CHAT, List.of(grace.getId())))
                    .thenReturn(Set.of());

            // Act and Assert
            assertThatThrownBy(() -> service.openDirect(caller, organizationId,
                    new ChatDirectOpenRequest(grace.getId())))
                    .isInstanceOf(ValidationException.class)
                    .extracting("errorCode")
                    .isEqualTo(ExceptionDomainAccessError.VAL_MEMBER_WITHOUT_APP_ACCESS.getCode());
            verifyNoInteractions(chatChannelRepository, chatChannelMemberRepository, applicationEventPublisher);
        }

        @Test
        @DisplayName("A person who may open Chat but not Kazan is put in the conversation")
        void personWithChatButNotKazan_isPutInTheConversation() {
            // Arrange: Grace holds Chat only, and no Kazan stub exists, so a Kazan check would refuse her
            when(appAccessQueryService.findUserIdsWithAppAccess(organizationId, App.CHAT, List.of(grace.getId())))
                    .thenReturn(Set.of(grace.getId()));
            ChatChannel stored = ChatChannel.builder().organizationId(organizationId).build();
            stored.setId(UUID.randomUUID());
            when(chatChannelRepository.findByOrganizationIdAndDirectKey(eq(organizationId), anyString()))
                    .thenReturn(Optional.empty(), Optional.of(stored));
            when(chatChannelRepository.insertDirectIfAbsent(any(UUID.class), eq(organizationId), eq(caller.getId()),
                    anyString(), anyString())).thenReturn(1);

            // Act
            service.openDirect(caller, organizationId, new ChatDirectOpenRequest(grace.getId()));

            // Assert
            verify(chatChannelMemberRepository).insertIfAbsent(any(UUID.class), eq(grace.getId()));
            verify(chatDirectQueryService).getConversation(caller, organizationId, stored.getId());
        }
    }

    @Nested
    @DisplayName("Create a group chat")
    class CreateGroup {

        @Test
        @DisplayName("A group with one person who cannot open Chat is refused with APP_VAL_002 and nothing is stored")
        void onePersonWithoutChat_isRefusedWithApp002AndStoresNothing() {
            // Arrange: Grace holds Chat, Alan does not
            when(appAccessQueryService.findUserIdsWithAppAccess(organizationId, App.CHAT,
                    Set.of(grace.getId(), alan.getId()))).thenReturn(Set.of(grace.getId()));

            // Act and Assert
            assertThatThrownBy(() -> service.createGroup(caller, organizationId,
                    new ChatGroupCreateRequest("Release crew", List.of(grace.getId(), alan.getId()))))
                    .isInstanceOf(ValidationException.class)
                    .extracting("errorCode")
                    .isEqualTo(ExceptionDomainAccessError.VAL_MEMBER_WITHOUT_APP_ACCESS.getCode());
            verify(chatChannelRepository, never()).saveAndFlush(any());
            verifyNoInteractions(chatChannelMemberRepository, chatMessageRepository, applicationEventPublisher);
        }
    }

    /** An active person of role MEMBER, as the organization's member list returns them. */
    private static OrganizationMemberKindSummaryProjection member(User user) {
        return new MemberRow(user.getId(), user.getEmail(), user.getProfile().getFirstName(),
                user.getProfile().getLastName(), "MEMBER", "HUMAN", null, null, null);
    }

    private record MemberRow(UUID getUserId, String getEmail, String getFirstName, String getLastName,
                             String getRole, String getKind, String getAgentRole, String getAgentFlow,
                             String getAgentProvider) implements OrganizationMemberKindSummaryProjection {
    }
}
