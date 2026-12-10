package com.korur.oba.apps.kazan.comment.service;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.comment.dto.response.CommentDetailResponse;
import com.korur.oba.shrine.identity.entity.User;

/**
 * Reads the comments on a ticket. Every read is scoped to the board in the request path, so a
 * caller who may view one board never reads the comments of a ticket on another board (KAZ-112).
 */
public interface CommentQueryService {

    /**
     * Lists the comments on a ticket, oldest first, for anyone who may view its board.
     *
     * @param user           the caller, who needs at least the viewer role on the board
     * @param organizationId the organization of the request, already checked by the interceptor
     * @param boardId        the board in the request path; a ticket on another board has no comments here
     * @param ticketId       the ticket identifier
     * @return the comments as {@link CommentDetailResponse}, in the order they were written
     */
    List<CommentDetailResponse> listComments(User user, UUID organizationId, UUID boardId, UUID ticketId);
}
