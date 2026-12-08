package com.korur.oba.apps.kazan.comment.service.impl;

// 1. Framework-level
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.invocation.InvocationOnMock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

// 3. Java SDK
import java.util.Map;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.board.entity.Board;
import com.korur.oba.apps.kazan.board.enums.BoardMemberRole;
import com.korur.oba.apps.kazan.board.service.BoardAccessService;
import com.korur.oba.apps.kazan.comment.dto.request.CommentCreateRequest;
import com.korur.oba.apps.kazan.comment.dto.request.CommentUpdateRequest;
import com.korur.oba.apps.kazan.comment.dto.response.CommentDetailResponse;
import com.korur.oba.apps.kazan.comment.entity.Comment;
import com.korur.oba.apps.kazan.comment.mapper.CommentMapper;
import com.korur.oba.apps.kazan.comment.repository.CommentRepository;
import com.korur.oba.apps.kazan.comment.validator.CommentValidator;
import com.korur.oba.apps.kazan.exception.ExceptionDomainKazanError;
import com.korur.oba.apps.kazan.ticket.entity.Ticket;
import com.korur.oba.apps.kazan.ticket.validator.TicketValidator;
import com.korur.oba.dojo.exception.internal.auth.ForbiddenException;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.agent.helper.AgentHelper;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.identity.enums.UserKind;

@ExtendWith(MockitoExtension.class)
class CommentServiceImplUnitTest {

    private final UUID organizationId = UUID.randomUUID();

    @Mock
    private CommentRepository commentRepository;

    @Mock
    private CommentMapper commentMapper;

    @Mock
    private CommentValidator commentValidator;

    @Mock
    private TicketValidator ticketValidator;

    @Mock
    private BoardAccessService boardAccessService;

    @Mock
    private AgentHelper agentHelper;

    @Mock
    private LoggingService loggingService;

    @InjectMocks
    private CommentServiceImpl commentServiceImpl;

    @Nested
    class CreateCommentAuthorization {

        @Test
        void viewerMember_throwsForbiddenException() {
            // Arrange
            UUID boardId = UUID.randomUUID();
            UUID ticketId = UUID.randomUUID();
            User user = User.builder().build();
            user.setId(UUID.randomUUID());

            CommentCreateRequest request = new CommentCreateRequest("This is a comment.");

            doThrow(new ForbiddenException(
                    ExceptionDomainKazanError.SEC_INSUFFICIENT_BOARD_PERMISSIONS,
                    Map.of("boardId", boardId)))
                    .when(boardAccessService).verifyBoardAccess(organizationId, boardId, user.getId(), BoardMemberRole.MEMBER);

            // Act & Assert
            assertThrows(ForbiddenException.class, () ->
                    commentServiceImpl.createComment(user, organizationId, boardId, ticketId, request));
            verify(commentRepository, never()).save(any());
        }

        @Test
        void contributingMember_createsCommentSuccessfully() {
            // Arrange
            UUID boardId = UUID.randomUUID();
            UUID ticketId = UUID.randomUUID();
            UUID commentId = UUID.randomUUID();
            User user = User.builder().build();
            user.setId(UUID.randomUUID());

            Board board = Board.builder().name("Board").prefix("B").build();
            board.setId(boardId);

            Ticket ticket = Ticket.builder().key("B-1").title("Fix bug").build();
            ticket.setId(ticketId);

            Comment comment = Comment.builder().content("This is a comment.").build();
            comment.setId(commentId);

            CommentCreateRequest request = new CommentCreateRequest("This is a comment.");
            CommentDetailResponse expectedResponse = new CommentDetailResponse(
                    commentId, null, null, "This is a comment.", ticketId,
                    user.getId(), "test@example.com", "John", "Doe");

            when(boardAccessService.verifyBoardAccess(organizationId, boardId, user.getId(), BoardMemberRole.MEMBER)).thenReturn(board);
            when(ticketValidator.ensureTicketExists(boardId, ticketId)).thenReturn(ticket);
            when(commentMapper.toEntity(request)).thenReturn(comment);
            when(commentRepository.save(comment)).thenReturn(comment);
            when(commentMapper.toDetailResponse(comment)).thenReturn(expectedResponse);

            // Act
            CommentDetailResponse result = commentServiceImpl.createComment(user, organizationId, boardId, ticketId, request);

            // Assert
            assertNotNull(result);
            verify(boardAccessService).verifyBoardAccess(organizationId, boardId, user.getId(), BoardMemberRole.MEMBER);
            verify(commentRepository).save(comment);
        }
    }

    @Nested
    class UpdateCommentAuthorization {

        @Test
        void viewerMember_throwsForbiddenException() {
            // Arrange
            UUID boardId = UUID.randomUUID();
            UUID ticketId = UUID.randomUUID();
            UUID commentId = UUID.randomUUID();
            User user = User.builder().build();
            user.setId(UUID.randomUUID());

            CommentUpdateRequest request = new CommentUpdateRequest("Updated comment.");

            doThrow(new ForbiddenException(
                    ExceptionDomainKazanError.SEC_INSUFFICIENT_BOARD_PERMISSIONS,
                    Map.of("boardId", boardId)))
                    .when(boardAccessService).verifyBoardAccess(organizationId, boardId, user.getId(), BoardMemberRole.MEMBER);

            // Act & Assert
            assertThrows(ForbiddenException.class, () ->
                    commentServiceImpl.updateComment(user, organizationId, boardId, ticketId, commentId, request));
            verify(commentRepository, never()).save(any());
        }
    }

    @Nested
    class DeleteCommentAuthorization {

        @Test
        void viewerMember_throwsForbiddenException() {
            // Arrange
            UUID boardId = UUID.randomUUID();
            UUID ticketId = UUID.randomUUID();
            UUID commentId = UUID.randomUUID();
            User user = User.builder().build();
            user.setId(UUID.randomUUID());

            doThrow(new ForbiddenException(
                    ExceptionDomainKazanError.SEC_INSUFFICIENT_BOARD_PERMISSIONS,
                    Map.of("boardId", boardId)))
                    .when(boardAccessService).verifyBoardAccess(organizationId, boardId, user.getId(), BoardMemberRole.MEMBER);

            // Act & Assert
            assertThrows(ForbiddenException.class, () ->
                    commentServiceImpl.deleteComment(user, organizationId, boardId, ticketId, commentId));
            verify(commentRepository, never()).delete(any());
        }
    }

    @Nested
    class CreateAgentComment {

        // The comment reports an agent run's failure, so it is written in the agent's name without the board
        // access check a person's comment goes through.
        @Test
        void agentAndTicket_savesTheCommentInTheAgentsNameWithoutAnAccessCheck() {
            // Arrange
            User agent = User.builder().id(UUID.randomUUID()).build();
            Ticket ticket = Ticket.builder().id(UUID.randomUUID()).build();
            when(commentRepository.save(any(Comment.class))).thenAnswer((InvocationOnMock invocation) -> invocation.getArgument(0));

            // Act
            commentServiceImpl.createAgentComment(agent, ticket, "The PLAN run failed.");

            // Assert
            ArgumentCaptor<Comment> saved = ArgumentCaptor.forClass(Comment.class);
            verify(commentRepository).save(saved.capture());
            assertThat(saved.getValue().getAuthor()).isSameAs(agent);
            assertThat(saved.getValue().getTicket()).isSameAs(ticket);
            assertThat(saved.getValue().getContent()).isEqualTo("The PLAN run failed.");
            verifyNoInteractions(boardAccessService, ticketValidator, commentValidator);
        }
    }

    @Nested
    @DisplayName("Telling the agent's owner about a comment the agent wrote")
    class CreateCommentNotice {

        private static final String COMMENT_TEXT = "Plan v2 is ready";

        private final UUID boardId = UUID.randomUUID();
        private final UUID ticketId = UUID.randomUUID();

        /**
         * A comment an agent writes is passed, with the ticket and the stored text, to
         * AgentHelper.notifyOwnerAboutTicket, which tells the agent's owner in a direct message.
         */
        @Test
        @DisplayName("A comment an agent writes is sent on to the agent's owner")
        void agentComment_tellsItsOwner() {
            // Arrange
            // An agent comments on a ticket of the board, and the comment is stored.
            User agent = User.builder().kind(UserKind.AGENT).build();
            agent.setId(UUID.randomUUID());
            aCommentStoredOnTheTicket();

            // Act: the agent writes its comment.
            commentServiceImpl.createComment(agent, organizationId, boardId, ticketId,
                    new CommentCreateRequest(COMMENT_TEXT));

            // Assert: the agent's owner is told about the ticket with the comment's text.
            verify(agentHelper).notifyOwnerAboutTicket(organizationId, agent.getId(), ticketId, COMMENT_TEXT);
        }

        /**
         * A comment a person writes never reaches AgentHelper, so the person is never looked up as an agent and no
         * notice event is published.
         */
        @Test
        @DisplayName("A comment a person writes tells nobody, and the person is not looked up as an agent")
        void personComment_tellsNobodyAndReadsNoAgent() {
            // Arrange
            // A person comments on a ticket of the board, and the comment is stored.
            User person = User.builder().kind(UserKind.HUMAN).build();
            person.setId(UUID.randomUUID());
            aCommentStoredOnTheTicket();

            // Act: the person writes the comment.
            commentServiceImpl.createComment(person, organizationId, boardId, ticketId,
                    new CommentCreateRequest(COMMENT_TEXT));

            // Assert: nobody is looked up or told.
            verifyNoInteractions(agentHelper);
        }

        /** The board's ticket exists, and the comment written on it is stored as it came in. */
        private void aCommentStoredOnTheTicket() {
            Ticket ticket = Ticket.builder().key("B-1").title("Fix bug").build();
            ticket.setId(ticketId);
            Comment comment = Comment.builder().content(COMMENT_TEXT).build();
            comment.setId(UUID.randomUUID());
            when(ticketValidator.ensureTicketExists(boardId, ticketId)).thenReturn(ticket);
            when(commentMapper.toEntity(any(CommentCreateRequest.class))).thenReturn(comment);
            when(commentRepository.save(comment)).thenReturn(comment);
        }
    }
}
