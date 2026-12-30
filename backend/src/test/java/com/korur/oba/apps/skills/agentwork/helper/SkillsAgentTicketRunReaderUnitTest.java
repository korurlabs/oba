package com.korur.oba.apps.skills.agentwork.helper;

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
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.skills.agentwork.entity.AgentRun;
import com.korur.oba.apps.skills.agentwork.repository.AgentRunRepository;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class SkillsAgentTicketRunReaderUnitTest {

    @Mock
    private AgentRunRepository agentRunRepository;

    private final UUID ticketId = UUID.randomUUID();
    private SkillsAgentTicketRunReader reader;

    @BeforeEach
    void setUp() {
        reader = new SkillsAgentTicketRunReader(agentRunRepository);
    }

    /**
     * Whether agents ever ran on a ticket, which decides whether the ticket links to its runs in Skills.
     */
    @Nested
    @DisplayName("Telling whether agents ran on a ticket")
    class HasRuns {

        /**
         * A ticket with a stored run has runs, so it links to them also after its agents are unassigned.
         */
        @Test
        @DisplayName("A ticket with a stored agent run has runs")
        void ticketWithARun_hasRuns() {
            // Arrange: the ticket's newest run is found.
            when(agentRunRepository.findFirstByTicketIdOrderByCreatedAtDesc(ticketId))
                    .thenReturn(Optional.of(AgentRun.builder().id(UUID.randomUUID()).ticketId(ticketId).build()));

            // Act: the ticket app asks whether agents ran on the ticket.
            boolean hasRuns = reader.hasRuns(ticketId);

            // Assert: the ticket has runs.
            assertThat(hasRuns).isTrue();
        }

        /**
         * A ticket no agent ever ran on has no runs to link to.
         */
        @Test
        @DisplayName("A ticket without any agent run has no runs")
        void ticketWithoutRuns_hasNoRuns() {
            // Arrange: no run of the ticket is found.
            when(agentRunRepository.findFirstByTicketIdOrderByCreatedAtDesc(ticketId)).thenReturn(Optional.empty());

            // Act: the ticket app asks whether agents ran on the ticket.
            boolean hasRuns = reader.hasRuns(ticketId);

            // Assert: the ticket has no runs.
            assertThat(hasRuns).isFalse();
        }
    }
}
