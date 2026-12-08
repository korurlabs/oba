package com.korur.oba.apps.kazan.comment.service.impl;

// 1. Framework-level
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.board.enums.BoardMemberRole;
import com.korur.oba.apps.kazan.board.service.BoardAccessService;
import com.korur.oba.apps.kazan.comment.dto.request.CommentCreateRequest;
import com.korur.oba.apps.kazan.comment.dto.request.CommentUpdateRequest;
import com.korur.oba.apps.kazan.comment.dto.response.CommentDetailResponse;
import com.korur.oba.apps.kazan.comment.entity.Comment;
import com.korur.oba.apps.kazan.comment.mapper.CommentMapper;
import com.korur.oba.apps.kazan.comment.repository.CommentRepository;
import com.korur.oba.apps.kazan.comment.service.CommentService;
import com.korur.oba.apps.kazan.comment.validator.CommentValidator;
import com.korur.oba.apps.kazan.ticket.entity.Ticket;
import com.korur.oba.apps.kazan.ticket.validator.TicketValidator;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.agent.helper.AgentHelper;
import com.korur.oba.shrine.agent.validator.AgentValidator;
import com.korur.oba.shrine.identity.entity.User;

import static com.korur.oba.apps.kazan.comment.constant.service.CommentServiceLogConstant.*;

@Service
@RequiredArgsConstructor
@Transactional
public class CommentServiceImpl implements CommentService {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(CommentServiceImpl.class);

    private final CommentRepository commentRepository;
    private final CommentMapper commentMapper;
    private final CommentValidator commentValidator;
    private final TicketValidator ticketValidator;
    private final BoardAccessService boardAccessService;
    private final AgentHelper agentHelper;
    private final LoggingService loggingService;

    @Override
    public CommentDetailResponse createComment(
            User user,
            UUID organizationId,
            UUID boardId,
            UUID ticketId,
            CommentCreateRequest request) {
        // Record who comments on which ticket, so a comment that went missing can be traced to its request.
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, COMMENT_CREATING, boardId, ticketId);

        // Only a board member who may contribute writes on the board's tickets.
        boardAccessService.verifyBoardAccess(organizationId, boardId, user.getId(), BoardMemberRole.MEMBER);

        // The comment belongs to a ticket of this board, so that ticket must exist there.
        Ticket ticket = ticketValidator.ensureTicketExists(boardId, ticketId);

        // Take the text the user wrote, on this ticket and in the user's name.
        Comment comment = commentMapper.toEntity(request);
        comment.setTicket(ticket);
        comment.setAuthor(user);

        // Store the comment so the ticket shows it.
        comment = commentRepository.save(comment);

        // An agent's comment reaches nobody by itself, so its owner gets it in a direct message after the commit.
        notifyTheOwnerWhenAnAgentWrote(organizationId, ticket.getId(), user, comment.getContent());

        // Record the stored comment.
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, COMMENT_CREATED, comment.getId());

        // Show the user the comment as it was stored.
        return commentMapper.toDetailResponse(comment);
    }

    @Override
    public void createAgentComment(User agent, Ticket ticket, String content) {
        Comment comment = Comment.builder()
                .content(content)
                .ticket(ticket)
                .author(agent)
                .build();
        comment = commentRepository.save(comment);

        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, AGENT_COMMENT_CREATED, comment.getId(), ticket.getId(),
                agent.getId());
    }

    @Override
    public CommentDetailResponse updateComment(
            User user,
            UUID organizationId,
            UUID boardId,
            UUID ticketId,
            UUID commentId,
            CommentUpdateRequest request) {
        // Validate board membership (contribute permission).
        boardAccessService.verifyBoardAccess(organizationId, boardId, user.getId(), BoardMemberRole.MEMBER);

        // Validate comment exists on this board and ticket.
        Comment comment = commentValidator.ensureCommentExists(boardId, ticketId, commentId);
        commentValidator.ensureCommentHasCorrectAuthor(comment, user);

        // Update content.
        comment.setContent(request.content());
        comment = commentRepository.save(comment);

        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, COMMENT_UPDATED, comment.getId());

        return commentMapper.toDetailResponse(comment);
    }

    @Override
    public void deleteComment(
            User user,
            UUID organizationId,
            UUID boardId,
            UUID ticketId,
            UUID commentId) {
        // Validate board membership (contribute permission).
        boardAccessService.verifyBoardAccess(organizationId, boardId, user.getId(), BoardMemberRole.MEMBER);

        // Validate comment exists on this board and ticket.
        Comment comment = commentValidator.ensureCommentExists(boardId, ticketId, commentId);
        commentValidator.ensureCommentHasCorrectAuthor(comment, user);

        commentRepository.delete(comment);

        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, COMMENT_DELETED, commentId);
    }

    /**
     * Tells the owner of the agent that wrote the comment through {@link AgentHelper#notifyOwnerAboutTicket},
     * because the owner answers for the agent's work and the comment alone reaches nobody. A person's comment,
     * which the people who follow the ticket read there, tells nobody, and its author is never looked up.
     */
    private void notifyTheOwnerWhenAnAgentWrote(UUID organizationId, UUID ticketId, User author, String text) {
        // Only an agent's comment is passed on; a person's author is not looked up as an agent.
        if (AgentValidator.isAgent(author)) {
            agentHelper.notifyOwnerAboutTicket(organizationId, author.getId(), ticketId, text);
        }
    }
}
