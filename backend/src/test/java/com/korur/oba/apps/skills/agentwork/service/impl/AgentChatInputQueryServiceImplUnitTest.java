package com.korur.oba.apps.skills.agentwork.service.impl;

// 1. Framework-level

// 2. Third-party
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

// 3. Java SDK
import java.time.Instant;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.skills.agentwork.dto.response.AgentChatInputRef;
import com.korur.oba.apps.skills.agentwork.entity.AgentChatInput;
import com.korur.oba.apps.skills.agentwork.helper.AgentRunSessionLinker;
import com.korur.oba.apps.skills.agentwork.mapper.AgentRunMapper;
import com.korur.oba.apps.skills.agentwork.properties.AgentPullRequestProperties;
import com.korur.oba.apps.skills.agentwork.repository.AgentChatInputRepository;
import com.korur.oba.apps.skills.identity.service.SkillsUserQueryService;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.agent.service.AgentTicketReader;
import com.korur.oba.shrine.identity.service.UserQueryService;
import com.korur.oba.shrine.organization.enums.OrganizationMemberRole;
import com.korur.oba.shrine.organization.service.OrganizationMemberQueryService;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * The chat inputs of a ticket that a plan run's brief and the ticket's plan in Skills show, read through
 * {@link AgentChatInputQueryServiceImpl}.
 */
@ExtendWith(MockitoExtension.class)
class AgentChatInputQueryServiceImplUnitTest {

    @Mock
    private AgentChatInputRepository agentChatInputRepository;
    @Mock
    private OrganizationMemberQueryService organizationMemberQueryService;
    @Mock
    private LoggingService loggingService;

    private AgentChatInputQueryServiceImpl agentChatInputQueryService;

    private final UUID organizationId = UUID.randomUUID();
    private final UUID ticketId = UUID.randomUUID();

    @BeforeEach
    void setUp() {
        agentChatInputQueryService = new AgentChatInputQueryServiceImpl(agentChatInputRepository,
                organizationMemberQueryService, new AgentRunMapper(mock(SkillsUserQueryService.class),
                        mock(UserQueryService.class), mock(AgentTicketReader.class), mock(AgentRunSessionLinker.class),
                        new AgentPullRequestProperties()), loggingService);
    }

    /** An input of the ticket by the given author, kept at the given time. */
    private AgentChatInput anInput(UUID authorUserId, String text, String keptAt) {
        return AgentChatInput.builder().id(UUID.randomUUID()).organizationId(organizationId).ticketId(ticketId)
                .authorUserId(authorUserId).authorName("Ada Lovelace").chatMessageId(UUID.randomUUID()).text(text)
                .createdAt(Instant.parse(keptAt)).build();
    }

    @Nested
    @DisplayName("Reading the newest chat inputs of a ticket")
    class FindNewestChatInputs {

        /**
         * The thread reads oldest first, so the newest 20 the repository gives newest first are served the other way
         * round, each with its author's name, its text and when it was given.
         */
        @Test
        @DisplayName("The newest inputs are served oldest first with author, text and time")
        void newestInputs_areServedOldestFirst() {
            // Arrange: an active member gave two inputs, which the repository gives newest first.
            UUID author = UUID.randomUUID();
            Set<UUID> activePeople = Set.of(author);
            when(organizationMemberQueryService.findActiveHumanUserIdsByRoles(organizationId,
                    EnumSet.allOf(OrganizationMemberRole.class))).thenReturn(activePeople);
            when(agentChatInputRepository.findTop20ByOrganizationIdAndTicketIdAndAuthorUserIdInOrderByCreatedAtDescIdDesc(
                    organizationId, ticketId, activePeople)).thenReturn(List.of(
                    anInput(author, "Split the change.", "2026-12-09T10:00:00Z"),
                    anInput(author, "Use the existing helper.", "2026-12-09T09:00:00Z")));

            // Act: the inputs of the ticket are read.
            List<AgentChatInputRef> inputs = agentChatInputQueryService.findNewestChatInputs(organizationId, ticketId);

            // Assert: the older input comes first, with its author's name, text and time.
            assertThat(inputs).containsExactly(
                    new AgentChatInputRef("Ada Lovelace", "Use the existing helper.",
                            Instant.parse("2026-12-09T09:00:00Z")),
                    new AgentChatInputRef("Ada Lovelace", "Split the change.", Instant.parse("2026-12-09T10:00:00Z")));
        }
    }
}
