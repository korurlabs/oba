package com.korur.oba.apps.kazan.comment.service.impl;

// 1. Framework-level
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

// 2. Third-party
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

// 3. Java SDK
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.board.enums.BoardMemberRole;
import com.korur.oba.apps.kazan.board.service.BoardAccessService;
import com.korur.oba.apps.kazan.comment.constant.CommentConstant;
import com.korur.oba.apps.kazan.comment.dto.request.CommentCreateRequest;
import com.korur.oba.apps.kazan.comment.dto.request.CommentUpdateRequest;
import com.korur.oba.apps.kazan.comment.dto.response.CommentDetailResponse;
import com.korur.oba.apps.kazan.comment.dto.response.CommentSummaryResponse;
import com.korur.oba.apps.kazan.comment.entity.Comment;
import com.korur.oba.apps.kazan.comment.mapper.CommentMapper;
import com.korur.oba.apps.kazan.comment.repository.CommentRepository;
import com.korur.oba.apps.kazan.comment.service.CommentService;
import com.korur.oba.apps.kazan.comment.validator.CommentValidator;
import com.korur.oba.apps.kazan.exception.ExceptionDomainKazanError;
import com.korur.oba.apps.kazan.ticket.entity.Ticket;
import com.korur.oba.apps.kazan.ticket.repository.TicketRepository;
import com.korur.oba.apps.kazan.ticket.validator.TicketValidator;
import com.korur.oba.dojo.exception.internal.business.NotFoundException;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.identity.entity.User;

import static com.korur.oba.apps.kazan.comment.constant.service.CommentServiceLogConstant.*;

@Slf4j
@Service
@RequiredArgsConstructor
@Transactional
public class CommentServiceImpl implements CommentService {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(CommentServiceImpl.class);
    private static final int LATEST_COMMENT_COUNT = 3;

    private final CommentRepository commentRepository;
    private final CommentMapper commentMapper;
    private final CommentValidator commentValidator;
    private final TicketValidator ticketValidator;
    private final BoardAccessService boardAccessService;
    private final TicketRepository ticketRepository;
    private final LoggingService loggingService;

    @Override
    public CommentDetailResponse createComment(
            User user,
            UUID organizationId,
            UUID boardId,
            UUID ticketId,
            CommentCreateRequest request) {
        // Validate board membership (contribute permission).
        boardAccessService.verifyBoardAccess(organizationId, boardId, user.getId(), BoardMemberRole.MEMBER);

        // Validate ticket exists.
        Ticket ticket = ticketValidator.ensureTicketExists(boardId, ticketId);

        // Map request to entity and set relations.
        Comment comment = commentMapper.toEntity(request);
        comment.setTicket(ticket);
        comment.setAuthor(user);

        comment = commentRepository.save(comment);

        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, COMMENT_CREATED, comment.getId());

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

    @Override
    public CommentSummaryResponse getCommentSummary(
            User user,
            UUID organizationId,
            UUID boardId,
            UUID ticketId,
            int days) {
        log.info("Building comment summary: boardId={}, ticketId={}, days={}", boardId, ticketId, days);
        // Anyone who may view the board may read the summary of its tickets' comments.
        boardAccessService.verifyBoardAccess(organizationId, boardId, user.getId(), BoardMemberRole.VIEWER);
        // Read the ticket the summary is about.
        Ticket ticket = ticketRepository.findById(ticketId)
                .orElseThrow(() -> new NotFoundException(
                        ExceptionDomainKazanError.NOT_TICKET_FOUND,
                        Map.of(CommentConstant.FIELD_TICKET_ID, ticketId)));
        // Read every comment on the ticket, oldest first.
        var comments = commentRepository.findByTicket_IdOrderByCreatedAtAsc(ticketId);
        // Count the comments written in the last days.
        long recentComments = countRecentComments(ticketId, days);
        // Keep the newest comments for the preview.
        List<Comment> latestComments = selectLatestComments(comments);
        // Put the summary together.
        CommentSummaryResponse summary = new CommentSummaryResponse(
                ticket.getId(),
                ticket.getKey(),
                comments.size(),
                recentComments,
                days,
                latestComments);
        log.info("Comment summary built: ticketId={}, total={}, recent={}", ticketId, comments.size(),
                recentComments);
        return summary;
    }

    /**
     * How many comments on the ticket were written since the start of the day the given number of
     * days ago.
     */
    private long countRecentComments(UUID ticketId, int days) {
        try {
            Instant since = LocalDate.now().minusDays(days).atStartOfDay(ZoneId.systemDefault()).toInstant();
            return commentRepository.countByTicket_IdAndCreatedAtAfter(ticketId, since);
        } catch (Exception e) {
            log.warn("Could not count recent comments for ticket {}", ticketId);
            return 0;
        }
    }

    /**
     * The newest comments on the ticket, kept in the order they were written.
     */
    private List<Comment> selectLatestComments(List<Comment> comments) {
        return new ArrayList<>(comments.subList(comments.size() - LATEST_COMMENT_COUNT, comments.size()));
    }
}
