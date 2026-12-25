package com.korur.oba.apps.chat.listener;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;

// 2. Third-party

// 3. Java SDK
import java.util.Set;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.chat.service.ChatSpaceService;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.access.event.OrganizationGroupMembersChangedEvent;

@ExtendWith(MockitoExtension.class)
class ChatSpaceGroupMembersListenerUnitTest {

    @Mock
    private ChatSpaceService chatSpaceService;

    private final OrganizationGroupMembersChangedEvent event = new OrganizationGroupMembersChangedEvent(
            UUID.randomUUID(), UUID.randomUUID(), Set.of(), Set.of(UUID.randomUUID()));
    private ChatSpaceGroupMembersListener listener;

    @BeforeEach
    void setUp() {
        listener = new ChatSpaceGroupMembersListener(chatSpaceService, new LoggingService());
    }

    @Nested
    @DisplayName("onOrganizationGroupMembersChanged: carrying a committed group member change over to chat spaces")
    class OnOrganizationGroupMembersChanged {

        @Test
        @DisplayName("The committed change is applied to the group's chat spaces")
        void committedChange_isApplied() {
            // Act: the listener receives a member change of a group after it committed.
            listener.onOrganizationGroupMembersChanged(event);

            // Assert: the change is handed to the chat space service, which applies it to the group's spaces.
            verify(chatSpaceService).applyOrganizationGroupMembersChange(event);
        }

        @Test
        @DisplayName("A failure in Chat is logged and does not reach the committed group change")
        void failingChat_staysInTheListener() {
            // Arrange: applying the change in Chat fails.
            doThrow(new IllegalStateException("chat down")).when(chatSpaceService)
                    .applyOrganizationGroupMembersChange(event);

            // Act and Assert: the listener logs the failure and throws nothing back to the committed group change.
            assertThatCode(() -> listener.onOrganizationGroupMembersChanged(event)).doesNotThrowAnyException();
        }
    }
}
