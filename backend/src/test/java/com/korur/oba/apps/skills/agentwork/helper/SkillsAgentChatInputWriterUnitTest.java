package com.korur.oba.apps.skills.agentwork.helper;

// 1. Framework-level

// 2. Third-party
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

// 3. Java SDK
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.skills.agentwork.entity.AgentChatInput;
import com.korur.oba.apps.skills.agentwork.mapper.AgentRunMapper;
import com.korur.oba.apps.skills.agentwork.properties.AgentPullRequestProperties;
import com.korur.oba.apps.skills.agentwork.repository.AgentChatInputRepository;
import com.korur.oba.apps.skills.identity.service.SkillsUserQueryService;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.agent.service.AgentTicketReader;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.identity.entity.embedded.UserProfile;
import com.korur.oba.shrine.identity.service.UserQueryService;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

/**
 * What Kazan's call to keep or remove a person's chat input stores in Skills, through {@link SkillsAgentChatInputWriter}.
 */
@ExtendWith(MockitoExtension.class)
class SkillsAgentChatInputWriterUnitTest {

    @Mock
    private AgentChatInputRepository agentChatInputRepository;
    @Mock
    private LoggingService loggingService;

    private SkillsAgentChatInputWriter writer;

    private final UUID organizationId = UUID.randomUUID();
    private final UUID ticketId = UUID.randomUUID();
    private final UUID chatMessageId = UUID.randomUUID();

    @BeforeEach
    void setUp() {
        AgentRunMapper agentRunMapper = new AgentRunMapper(mock(SkillsUserQueryService.class),
                mock(UserQueryService.class), mock(AgentTicketReader.class), mock(AgentRunSessionLinker.class),
                new AgentPullRequestProperties());
        writer = new SkillsAgentChatInputWriter(agentChatInputRepository, agentRunMapper, loggingService);
    }

    /** A person with a first and a last name, as their profile holds them. */
    private static User aPersonNamed(String firstName, String lastName) {
        UserProfile profile = new UserProfile();
        profile.setFirstName(firstName);
        profile.setLastName(lastName);
        return User.builder().id(UUID.randomUUID()).email("ada@example.com").profile(profile).build();
    }

    @Nested
    @DisplayName("Keeping a person's reply as input for the ticket's next plans")
    class Keep {

        /** The plan run reads the reply for the right ticket, with the name a run's comments show for its author. */
        @Test
        @DisplayName("The reply is stored for its ticket and message with its author and the author's display name")
        void reply_isStoredForItsTicketWithItsAuthorsDisplayName() {
            // Arrange: Ada Lovelace replied in the agent's thread about the ticket.
            User person = aPersonNamed("Ada", "Lovelace");

            // Act: Kazan keeps the reply.
            writer.keep(person, organizationId, ticketId, chatMessageId, "Use the existing helper.");

            // Assert: one input holds the organization, ticket, message, author, name and words.
            ArgumentCaptor<AgentChatInput> stored = ArgumentCaptor.forClass(AgentChatInput.class);
            verify(agentChatInputRepository).save(stored.capture());
            assertThat(stored.getValue().getOrganizationId()).isEqualTo(organizationId);
            assertThat(stored.getValue().getTicketId()).isEqualTo(ticketId);
            assertThat(stored.getValue().getChatMessageId()).isEqualTo(chatMessageId);
            assertThat(stored.getValue().getAuthorUserId()).isEqualTo(person.getId());
            assertThat(stored.getValue().getAuthorName()).isEqualTo("Ada Lovelace");
            assertThat(stored.getValue().getText()).isEqualTo("Use the existing helper.");
        }

        /** The name reaches plans and comments on public repositories, so it is never the author's email address. */
        @Test
        @DisplayName("An author without a name is stored under the generic label, never the email address")
        void authorWithoutAName_isStoredUnderTheGenericLabel() {
            // Arrange: the person has no first or last name, only an email address.
            User person = aPersonNamed(null, null);

            // Act: Kazan keeps the reply.
            writer.keep(person, organizationId, ticketId, chatMessageId, "Split the change.");

            // Assert: the stored name is not the email address.
            ArgumentCaptor<AgentChatInput> stored = ArgumentCaptor.forClass(AgentChatInput.class);
            verify(agentChatInputRepository).save(stored.capture());
            assertThat(stored.getValue().getAuthorName()).isNotBlank().doesNotContain("@");
        }
    }

    @Nested
    @DisplayName("Removing the input of a chat message that was edited or deleted")
    class Forget {

        /** A plan never reads words the thread no longer shows. */
        @Test
        @DisplayName("The input kept from the changed message is deleted")
        void changedMessage_deletesItsInput() {
            // Arrange: an input was kept from the message.
            when(agentChatInputRepository.deleteByChatMessageId(chatMessageId)).thenReturn(1L);

            // Act: Kazan reports that the message was edited or deleted.
            writer.forget(chatMessageId);

            // Assert: the input of that message is deleted.
            verify(agentChatInputRepository).deleteByChatMessageId(chatMessageId);
        }

        /** Kazan may report every changed message, so one that never gave input changes nothing and does not fail. */
        @Test
        @DisplayName("A message that never gave input is accepted without a change")
        void messageWithoutInput_changesNothing() {
            // Arrange: no input was kept from the message.
            when(agentChatInputRepository.deleteByChatMessageId(chatMessageId)).thenReturn(0L);

            // Act: Kazan reports that the message was edited or deleted.
            writer.forget(chatMessageId);

            // Assert: only the delete of that message was asked, and nothing was stored instead.
            verify(agentChatInputRepository).deleteByChatMessageId(chatMessageId);
            verifyNoMoreInteractions(agentChatInputRepository);
        }
    }
}
