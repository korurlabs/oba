package com.korur.oba.apps.kazan.comment.service;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.comment.dto.request.CommentCreateRequest;
import com.korur.oba.apps.kazan.comment.dto.request.CommentUpdateRequest;
import com.korur.oba.apps.kazan.comment.dto.response.CommentDetailResponse;
import com.korur.oba.apps.kazan.comment.dto.response.CommentSummaryResponse;
import com.korur.oba.apps.kazan.ticket.entity.Ticket;
import com.korur.oba.shrine.identity.entity.User;

/**
 * Write service interface for comment operations.
 * <p>
 * Handles comment creation, updates, and deletion on tickets.
 */
public interface CommentService {

    /**
     * Creates a new comment on a ticket.
     *
     * @param user           the authenticated user creating the comment
     * @param organizationId the organization of the request, already checked by the interceptor
     * @param ticketId       the ticket identifier
     * @param request        the comment creation payload
     * @return the created comment detail
     */
    CommentDetailResponse createComment(
            User user,
            UUID organizationId,
            UUID boardId,
            UUID ticketId,
            CommentCreateRequest request);

    /**
     * Updates an existing comment's content.
     *
     * @param user           the authenticated user performing the update
     * @param organizationId the organization of the request, already checked by the interceptor
     * @param commentId      the comment identifier
     * @param request        the comment update payload
     * @return the updated comment detail
     */
    CommentDetailResponse updateComment(
            User user,
            UUID organizationId,
            UUID boardId,
            UUID ticketId,
            UUID commentId,
            CommentUpdateRequest request);

    /**
     * Deletes an existing comment.
     *
     * @param user           the authenticated user performing the deletion
     * @param organizationId the organization of the request, already checked by the interceptor
     * @param commentId      the comment identifier
     */
    void deleteComment(
            User user,
            UUID organizationId,
            UUID boardId,
            UUID ticketId,
            UUID commentId);

    /**
     * Writes a comment on a ticket in an agent's name, for what oba itself reports about the agent's run:
     * a failure, a cap that was reached. A comment needs a user as its author, and the run belongs to
     * the agent. Performs no access check: the caller is the run service, acting for an agent assigned
     * to the ticket.
     *
     * @param agent   the agent the comment is written for
     * @param ticket  the ticket
     * @param content the text
     */
    void createAgentComment(User agent, Ticket ticket, String content);

    /**
     * Builds a summary of the comments on a ticket: how many there are, how many were written
     * in the last days, and the newest few.
     *
     * @param user           the authenticated user
     * @param organizationId the organization of the request, already checked by the interceptor
     * @param boardId        the board identifier
     * @param ticketId       the ticket identifier
     * @param days           how many days count as recent
     * @return the comment summary
     */
    CommentSummaryResponse getCommentSummary(
            User user,
            UUID organizationId,
            UUID boardId,
            UUID ticketId,
            int days);
}
