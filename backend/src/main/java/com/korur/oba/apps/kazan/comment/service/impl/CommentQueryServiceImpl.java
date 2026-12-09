package com.korur.oba.apps.kazan.comment.service.impl;

// 1. Framework-level
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.board.enums.BoardMemberRole;
import com.korur.oba.apps.kazan.board.service.BoardAccessService;
import com.korur.oba.apps.kazan.comment.constant.service.CommentServiceLogConstant;
import com.korur.oba.apps.kazan.comment.dto.response.CommentDetailResponse;
import com.korur.oba.apps.kazan.comment.entity.Comment;
import com.korur.oba.apps.kazan.comment.mapper.CommentMapper;
import com.korur.oba.apps.kazan.comment.repository.CommentRepository;
import com.korur.oba.apps.kazan.comment.service.CommentQueryService;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.identity.entity.User;
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class CommentQueryServiceImpl implements CommentQueryService {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(CommentQueryServiceImpl.class);

    private final CommentRepository commentRepository;
    private final CommentMapper commentMapper;
    private final BoardAccessService boardAccessService;
    private final LoggingService loggingService;

    @Override
    public List<CommentDetailResponse> listComments(User user, UUID organizationId, UUID boardId, UUID ticketId) {
        // Record whose comments are read, so a list that looks wrong can be traced to its request.
        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, CommentServiceLogConstant.COMMENTS_LISTING, boardId,
                ticketId);
        // Anyone who may view the board may read the comments on its tickets.
        boardAccessService.verifyBoardAccess(organizationId, boardId, user.getId(), BoardMemberRole.VIEWER);
        // Read the ticket's comments oldest first, so they read as the conversation they are.
        List<Comment> ticketComments = commentRepository.findByTicket_IdAndTicket_Board_IdOrderByCreatedAtAsc(
                ticketId, boardId);
        // Put together what the screen shows for each comment, in the same order.
        List<CommentDetailResponse> commentList = buildCommentList(ticketComments);
        // Record how many comments came back, to explain a list that looks too short.
        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, CommentServiceLogConstant.COMMENTS_LISTED, ticketId,
                commentList.size());
        return commentList;
    }

    /**
     * What the screen shows for each comment, in the order the comments were read.
     */
    private List<CommentDetailResponse> buildCommentList(List<Comment> ticketComments) {
        List<CommentDetailResponse> commentList = new ArrayList<>();
        // Describe every comment, keeping the oldest first.
        for (Comment comment : ticketComments) {
            commentList.add(commentMapper.toDetailResponse(comment));
        }
        return commentList;
    }
}
