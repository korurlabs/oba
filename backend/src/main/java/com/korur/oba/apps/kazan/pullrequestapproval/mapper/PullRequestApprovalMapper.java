package com.korur.oba.apps.kazan.pullrequestapproval.mapper;

// 1. Framework-level

// 2. Third-party
import org.mapstruct.InjectionStrategy;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

// 3. Java SDK
import java.time.Instant;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.pullrequestapproval.dto.PullRequestApprovalReview;
import com.korur.oba.apps.kazan.pullrequestapproval.dto.response.PullRequestApprovalResponse;
import com.korur.oba.apps.kazan.pullrequestapproval.dto.response.PullRequestApprovalViewResponse;
import com.korur.oba.apps.kazan.pullrequestapproval.entity.PullRequestApproval;
import com.korur.oba.apps.kazan.pullrequestapproval.enums.PullRequestApprovalRefusal;

/**
 * MapStruct mapper for pull request approvals. The approver relation is set
 * by the service, which holds the approving user.
 */
@Mapper(componentModel = "spring", injectionStrategy = InjectionStrategy.CONSTRUCTOR)
public interface PullRequestApprovalMapper {

    // -------------Entities-----------//

    /**
     * Maps the reviewed pull request to a new approval of its head commit,
     * without approver and check run.
     *
     * @param review         the pull request as read for the approval
     * @param organizationId the organization that owns the GitHub integration
     * @param approvedAt     the time of the approval
     */
    @Mapping(target = "id", ignore = true)
    @Mapping(target = "createdAt", ignore = true)
    @Mapping(target = "updatedAt", ignore = true)
    @Mapping(target = "checkRunId", ignore = true)
    @Mapping(target = "approvedBy", ignore = true)
    @Mapping(target = "organizationId", source = "organizationId")
    @Mapping(target = "repositoryFullName", source = "review.repositoryFullName")
    @Mapping(target = "number", source = "review.pullRequest.number")
    @Mapping(target = "headSha", source = "review.pullRequest.headSha")
    @Mapping(target = "warnings", source = "review.warnings")
    @Mapping(target = "approvedAt", source = "approvedAt")
    @Mapping(target = "linkedTicketId", source = "review.runLink.ticketId")
    PullRequestApproval toEntity(PullRequestApprovalReview review, UUID organizationId, Instant approvedAt);

    // -------------Responses-----------//

    /**
     * Maps a stored approval with its approver.
     *
     * @param approval the approval
     */
    @Mapping(target = "id", source = "id")
    @Mapping(target = "repositoryFullName", source = "repositoryFullName")
    @Mapping(target = "number", source = "number")
    @Mapping(target = "headSha", source = "headSha")
    @Mapping(target = "checkRunId", source = "checkRunId")
    @Mapping(target = "warnings", source = "warnings")
    @Mapping(target = "approvedAt", source = "approvedAt")
    @Mapping(target = "approvedById", source = "approvedBy.id")
    @Mapping(target = "approvedByFirstName", source = "approvedBy.profile.firstName")
    @Mapping(target = "approvedByLastName", source = "approvedBy.profile.lastName")
    PullRequestApprovalResponse toResponse(PullRequestApproval approval);

    /**
     * Maps the approval view of a pull request for one reader.
     *
     * @param review     the pull request as read now
     * @param canApprove whether the reader may approve the current head
     * @param reason     why the reader may not approve, null when they may
     */
    @Mapping(target = "repositoryFullName", source = "review.repositoryFullName")
    @Mapping(target = "number", source = "review.pullRequest.number")
    @Mapping(target = "headSha", source = "review.pullRequest.headSha")
    @Mapping(target = "authorLogin", source = "review.pullRequest.authorLogin")
    @Mapping(target = "pusherLogins", source = "review.pusherLogins")
    @Mapping(target = "commitAuthorLogins", source = "review.commitAuthorLogins")
    @Mapping(target = "warnings", source = "review.warnings")
    @Mapping(target = "changedFilesComplete", source = "review.changedFilesComplete")
    @Mapping(target = "linkedTicketKey", source = "review.runLink.ticketKey")
    @Mapping(target = "approval", source = "review.approval")
    @Mapping(target = "canApprove", source = "canApprove")
    @Mapping(target = "reason", source = "reason")
    PullRequestApprovalViewResponse toViewResponse(PullRequestApprovalReview review, boolean canApprove,
                                                   PullRequestApprovalRefusal reason);
}
