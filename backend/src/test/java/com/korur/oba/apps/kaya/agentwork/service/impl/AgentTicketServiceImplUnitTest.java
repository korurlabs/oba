package com.korur.oba.apps.kaya.agentwork.service.impl;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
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
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kaya.agentwork.entity.AgentTicket;
import com.korur.oba.apps.kaya.agentwork.entity.AgentTicketAssignee;
import com.korur.oba.apps.kaya.agentwork.repository.AgentTicketAssigneeRepository;
import com.korur.oba.apps.kaya.agentwork.repository.AgentTicketRepository;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.agent.enums.AgentTicketClosure;
import com.korur.oba.shrine.agent.enums.AgentTicketStage;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.identity.enums.UserKind;
import com.korur.oba.shrine.identity.service.UserQueryService;

@ExtendWith(MockitoExtension.class)
class AgentTicketServiceImplUnitTest {

    private static final Instant NOW = Instant.parse("2026-12-01T10:15:30Z");
    private static final Instant EARLIER = Instant.parse("2026-11-30T08:00:00Z");

    @Mock
    private AgentTicketRepository agentTicketRepository;

    @Mock
    private AgentTicketAssigneeRepository agentTicketAssigneeRepository;

    @Mock
    private UserQueryService userQueryService;

    private AgentTicketServiceImpl service;

    private final UUID organizationId = UUID.randomUUID();
    private final UUID boardId = UUID.randomUUID();
    private final UUID ticketId = UUID.randomUUID();
    private final UUID agentId = UUID.randomUUID();

    @BeforeEach
    void setUp() {
        service = new AgentTicketServiceImpl(agentTicketRepository, agentTicketAssigneeRepository, userQueryService,
                new LoggingService(), Clock.fixed(NOW, ZoneOffset.UTC));
    }

    /**
     * A ticket without a copy is inserted with its board, key, title, description and stage, and the row read back
     * after the insert holds those values and no delete time.
     */
    @Test
    void recordTicket_noCopyYet_insertsTheCopyAndFillsIt() {
        AgentTicket inserted = AgentTicket.builder().id(ticketId).organizationId(organizationId).build();
        when(agentTicketRepository.findById(ticketId)).thenReturn(Optional.empty(), Optional.of(inserted));
        when(agentTicketRepository.insertIfAbsent(ticketId, organizationId, boardId, "KZN-311",
                "Export the invoices", "As CSV", "TODO")).thenReturn(1);

        service.recordTicket(organizationId, boardId, ticketId, "KZN-311", "Export the invoices", "As CSV",
                AgentTicketStage.TODO);

        verify(agentTicketRepository).insertIfAbsent(ticketId, organizationId, boardId, "KZN-311",
                "Export the invoices", "As CSV", "TODO");
        assertCopy(inserted, boardId, "KZN-311", "Export the invoices", "As CSV", AgentTicketStage.TODO);
    }

    // Two agents assigned at once both find no copy; the second keeps the row the first stored and writes
    // the ticket as it knows it, instead of failing on the primary key.
    /**
     * When the insert finds a copy that another transaction stored after the first read, the service reads that copy
     * back and writes the ticket's values into it, without saving a second entity.
     */
    @Test
    void recordTicket_copyStoredMeanwhile_updatesThatCopy() {
        AgentTicket storedByOther = AgentTicket.builder().id(ticketId).organizationId(organizationId)
                .boardId(boardId).key("KZN-311").title("Export the invoices").stage(AgentTicketStage.TODO).build();
        when(agentTicketRepository.findById(ticketId)).thenReturn(Optional.empty(), Optional.of(storedByOther));
        when(agentTicketRepository.insertIfAbsent(ticketId, organizationId, boardId, "KZN-311",
                "Export the invoices", "As CSV", "TODO")).thenReturn(0);

        service.recordTicket(organizationId, boardId, ticketId, "KZN-311", "Export the invoices", "As CSV",
                AgentTicketStage.TODO);

        assertCopy(storedByOther, boardId, "KZN-311", "Export the invoices", "As CSV", AgentTicketStage.TODO);
        verify(agentTicketRepository, never()).save(any(AgentTicket.class));
    }

    // A restored ticket's next change finds its old copy, which then counts as live again.
    /**
     * An existing copy, here one marked deleted on another board, is updated in place with the new board, key, title,
     * description and stage, its delete time is cleared, and no insert is tried.
     */
    @Test
    void recordTicket_existingCopy_updatesItInPlaceAndClearsTheDelete() {
        UUID oldBoardId = UUID.randomUUID();
        AgentTicket copy = AgentTicket.builder().id(ticketId).organizationId(organizationId).boardId(oldBoardId)
                .key("OLD-7").title("Old title").description(null).stage(AgentTicketStage.TODO).deletedAt(EARLIER)
                .build();
        when(agentTicketRepository.findById(ticketId)).thenReturn(Optional.of(copy));

        service.recordTicket(organizationId, boardId, ticketId, "KZN-311", "Export the invoices", "As CSV",
                AgentTicketStage.IN_REVIEW);

        verify(agentTicketRepository, never()).insertIfAbsent(any(), any(), any(), any(), any(), any(), any());
        assertCopy(copy, boardId, "KZN-311", "Export the invoices", "As CSV", AgentTicketStage.IN_REVIEW);
    }

    /**
     * Assigning an agent of the organization records the ticket in a new copy and saves an assignee row for that agent,
     * and the call reports the assignment as recorded.
     */
    @Test
    void recordAssigned_agent_recordsTheTicketAndTheAssignee() {
        when(userQueryService.findAgent(organizationId, agentId)).thenReturn(Optional.of(agent()));
        AgentTicket inserted = AgentTicket.builder().id(ticketId).organizationId(organizationId).build();
        when(agentTicketRepository.findById(ticketId)).thenReturn(Optional.empty(), Optional.of(inserted));
        when(agentTicketAssigneeRepository.existsByTicketIdAndAgentUserId(ticketId, agentId)).thenReturn(false);

        boolean recorded = service.recordAssigned(organizationId, boardId, ticketId, "KZN-311",
                "Export the invoices", null, AgentTicketStage.TODO, agentId);

        assertThat(recorded).isTrue();
        verify(agentTicketRepository).insertIfAbsent(ticketId, organizationId, boardId, "KZN-311",
                "Export the invoices", null, "TODO");
        assertCopy(inserted, boardId, "KZN-311", "Export the invoices", null, AgentTicketStage.TODO);
        ArgumentCaptor<AgentTicketAssignee> saved = ArgumentCaptor.forClass(AgentTicketAssignee.class);
        verify(agentTicketAssigneeRepository).save(saved.capture());
        assertThat(saved.getValue().getTicketId()).isEqualTo(ticketId);
        assertThat(saved.getValue().getAgentUserId()).isEqualTo(agentId);
    }

    /**
     * Assigning an agent that the copy already lists as an assignee reports the assignment as recorded but saves no
     * second assignee row.
     */
    @Test
    void recordAssigned_agentAlreadyRecorded_addsNoSecondAssigneeRow() {
        when(userQueryService.findAgent(organizationId, agentId)).thenReturn(Optional.of(agent()));
        when(agentTicketRepository.findById(ticketId)).thenReturn(Optional.of(copy(AgentTicketStage.TODO, null)));
        when(agentTicketAssigneeRepository.existsByTicketIdAndAgentUserId(ticketId, agentId)).thenReturn(true);

        boolean recorded = service.recordAssigned(organizationId, boardId, ticketId, "KZN-311",
                "Export the invoices", null, AgentTicketStage.TODO, agentId);

        assertThat(recorded).isTrue();
        verify(agentTicketAssigneeRepository, never()).save(any(AgentTicketAssignee.class));
    }

    /**
     * Assigning a person, whom the user lookup does not find as an agent, returns false and touches neither the copy
     * nor the assignee rows, because agent work keeps no copy of people's tickets.
     */
    @Test
    void recordAssigned_person_recordsNothing() {
        UUID personId = UUID.randomUUID();
        when(userQueryService.findAgent(organizationId, personId)).thenReturn(Optional.empty());

        boolean recorded = service.recordAssigned(organizationId, boardId, ticketId, "KZN-311",
                "Export the invoices", null, AgentTicketStage.TODO, personId);

        assertThat(recorded).isFalse();
        verifyNoInteractions(agentTicketRepository, agentTicketAssigneeRepository);
    }

    /**
     * Removing users from a ticket deletes the assignee rows of exactly those users on that ticket.
     */
    @Test
    void recordUnassigned_deletesTheRemovedUsersAssigneeRows() {
        List<UUID> removed = List.of(agentId, UUID.randomUUID());
        when(agentTicketAssigneeRepository.deleteByTicketIdAndAgentUserIdIn(ticketId, removed)).thenReturn(1L);

        service.recordUnassigned(ticketId, removed);

        verify(agentTicketAssigneeRepository).deleteByTicketIdAndAgentUserIdIn(ticketId, removed);
    }

    /**
     * Closing a ticket as DONE sets its copy's stage to DONE and leaves the copy without a delete time, so the copy
     * stays live.
     */
    @Test
    void recordClosed_done_setsTheDoneStageAndKeepsTheCopyLive() {
        AgentTicket copy = copy(AgentTicketStage.IN_REVIEW, null);
        when(agentTicketRepository.findAllById(List.of(ticketId))).thenReturn(List.of(copy));

        service.recordClosed(List.of(ticketId), AgentTicketClosure.DONE);

        assertThat(copy.getStage()).isEqualTo(AgentTicketStage.DONE);
        assertThat(copy.getDeletedAt()).isNull();
    }

    /**
     * Deleting a parent ticket and its sub-ticket marks both copies deleted at the clock's current time and keeps the
     * parent's stage as it was.
     */
    @Test
    void recordClosed_deleted_marksEveryCopyDeletedNow() {
        UUID subTicketId = UUID.randomUUID();
        AgentTicket parent = copy(AgentTicketStage.IN_PROGRESS, null);
        AgentTicket sub = AgentTicket.builder().id(subTicketId).organizationId(organizationId).boardId(boardId)
                .key("KZN-312").title("Sub").stage(AgentTicketStage.TODO).build();
        when(agentTicketRepository.findAllById(List.of(ticketId, subTicketId))).thenReturn(List.of(parent, sub));

        service.recordClosed(List.of(ticketId, subTicketId), AgentTicketClosure.DELETED);

        assertThat(parent.getDeletedAt()).isEqualTo(NOW);
        assertThat(sub.getDeletedAt()).isEqualTo(NOW);
        assertThat(parent.getStage()).isEqualTo(AgentTicketStage.IN_PROGRESS);
    }

    // A second delete of a ticket deleted before keeps the first delete's time.
    /**
     * A copy that is already marked deleted keeps its earlier delete time when its ticket is deleted again.
     */
    @Test
    void recordClosed_deletedAgain_keepsTheFirstDeleteTime() {
        AgentTicket copy = copy(AgentTicketStage.TODO, EARLIER);
        when(agentTicketRepository.findAllById(List.of(ticketId))).thenReturn(List.of(copy));

        service.recordClosed(List.of(ticketId), AgentTicketClosure.DELETED);

        assertThat(copy.getDeletedAt()).isEqualTo(EARLIER);
    }

    /**
     * Closing a ticket that has no copy in Kaya saves nothing.
     */
    @Test
    void recordClosed_ticketWithoutCopy_changesNothing() {
        when(agentTicketRepository.findAllById(List.of(ticketId))).thenReturn(List.of());

        service.recordClosed(List.of(ticketId), AgentTicketClosure.DELETED);

        verify(agentTicketRepository, never()).save(any(AgentTicket.class));
    }

    private static void assertCopy(AgentTicket copy, UUID boardId, String key, String title, String description,
                                   AgentTicketStage stage) {
        assertThat(copy.getBoardId()).isEqualTo(boardId);
        assertThat(copy.getKey()).isEqualTo(key);
        assertThat(copy.getTitle()).isEqualTo(title);
        assertThat(copy.getDescription()).isEqualTo(description);
        assertThat(copy.getStage()).isEqualTo(stage);
        assertThat(copy.getDeletedAt()).isNull();
    }

    private AgentTicket copy(AgentTicketStage stage, Instant deletedAt) {
        return AgentTicket.builder().id(ticketId).organizationId(organizationId).boardId(boardId).key("KZN-311")
                .title("Export the invoices").stage(stage).deletedAt(deletedAt).build();
    }

    private User agent() {
        return User.builder().id(agentId).kind(UserKind.AGENT).build();
    }
}
