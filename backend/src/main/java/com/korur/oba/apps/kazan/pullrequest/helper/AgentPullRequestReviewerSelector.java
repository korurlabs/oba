package com.korur.oba.apps.kazan.pullrequest.helper;

// 1. Framework-level
import org.springframework.stereotype.Component;

// 2. Third-party

// 3. Java SDK
import java.util.ArrayList;
import java.util.Collection;
import java.util.EnumSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.board.enums.BoardMemberSpecialtyType;
import com.korur.oba.apps.kazan.pullrequest.constant.PullRequestShareConstant;

/**
 * Chooses the reviewers of the share Kazan makes for an agent's pull request, in
 * {@link com.korur.oba.apps.kazan.pullrequest.listener.AgentPullRequestShareListener}. No person picks them, so
 * the ticket says who should look first, and the kind of work decides otherwise:
 *
 * 1. the ticket's own reviewers, when at least one may review;
 * 2. else the board members whose specialty matches the kinds of work the ticket's labels name ("backend",
 *    "frontend", "infra", in any case), or, without such a label, the kinds of the files the approved plan
 *    expected to change: a path with a "frontend" or "mobile" segment is client-side work; a path with a
 *    ".github", "kubernetes" or "storm" segment, a ".tf" file or a Dockerfile is infrastructure, wherever it
 *    lives; any other path is server-side work;
 * 3. else every board member with any of the three specialties.
 *
 * Only users who may review the share count, so one ineligible user never refuses the whole share, and the
 * list is cut at the share's reviewer limit. It has no state and reads nothing, so every rule is tested on
 * plain values.
 */
@Component
public class AgentPullRequestReviewerSelector {

    /**
     * Chooses the reviewers.
     *
     * @param ticketReviewers    the ticket's reviewers, in the order they were added
     * @param labelNames         the names of the ticket's labels
     * @param fileScope          the paths the approved plan expected to change
     * @param membersBySpecialty the board's members of each of the three review specialties, in the order they
     *                           joined; a specialty without members may be absent
     * @param eligibleUsers      the users who may review the share, from
     *                           {@link com.korur.oba.apps.kazan.pullrequest.validator.PullRequestShareValidator#findEligibleReviewers}
     * @return the reviewer IDs, each once, at most the share's reviewer limit; empty when nobody fits
     */
    public List<UUID> selectReviewers(List<UUID> ticketReviewers, Collection<String> labelNames,
                                      List<String> fileScope,
                                      Map<BoardMemberSpecialtyType, List<UUID>> membersBySpecialty,
                                      Set<UUID> eligibleUsers) {
        // The ticket's own reviewers come first, then the board's members of the kinds of work the ticket names,
        // then every board member of a review specialty; only users who may review the share count.
        Set<UUID> chosenReviewers = selectReviewersByPreference(ticketReviewers, labelNames, fileScope,
                membersBySpecialty, eligibleUsers);
        // A share names at most the reviewer limit, so the first ones in that order are asked.
        return selectFirstReviewersUpToTheLimit(chosenReviewers);
    }

    /**
     * The reviewers by the rules of the class comment: the first rule that leaves at least one user who may
     * review decides.
     */
    private static Set<UUID> selectReviewersByPreference(List<UUID> ticketReviewers, Collection<String> labelNames,
                                                         List<String> fileScope,
                                                         Map<BoardMemberSpecialtyType, List<UUID>> membersBySpecialty,
                                                         Set<UUID> eligibleUsers) {
        Set<UUID> ticketReviewersWhoMayReview = selectEligibleUsers(ticketReviewers, eligibleUsers);
        // The ticket says who should look first, so its reviewers decide when one of them may review.
        if (!ticketReviewersWhoMayReview.isEmpty()) {
            return ticketReviewersWhoMayReview;
        }
        Set<BoardMemberSpecialtyType> specialtiesTheTicketCallsFor = selectSpecialtiesTheTicketCallsFor(labelNames,
                fileScope);
        Set<UUID> specialistsWhoMayReview = selectEligibleMembersInTheSpecialties(specialtiesTheTicketCallsFor,
                membersBySpecialty, eligibleUsers);
        // Otherwise the board's members of those kinds of work decide, when one of them may review.
        if (!specialistsWhoMayReview.isEmpty()) {
            return specialistsWhoMayReview;
        }
        // As a last resort, every board member of a review specialty who may review.
        return selectEligibleMembersInTheSpecialties(PullRequestShareConstant.AGENT_REVIEW_SPECIALTIES,
                membersBySpecialty, eligibleUsers);
    }

    /**
     * The kinds of work the ticket's labels name or, without such a label, the kinds of the files the plan
     * expected to change.
     */
    private static Set<BoardMemberSpecialtyType> selectSpecialtiesTheTicketCallsFor(Collection<String> labelNames,
                                                                                    List<String> fileScope) {
        Set<BoardMemberSpecialtyType> specialtiesTheLabelsName = selectSpecialtiesTheLabelsName(labelNames);
        // A label names the kind of work for sure, so it outweighs the files, which only point at it.
        if (!specialtiesTheLabelsName.isEmpty()) {
            return specialtiesTheLabelsName;
        }
        return selectSpecialtiesForTheFiles(fileScope);
    }

    /**
     * The review specialties the labels name, matched on the whole name in any case; empty when no label names a
     * kind of work.
     */
    private static Set<BoardMemberSpecialtyType> selectSpecialtiesTheLabelsName(Collection<String> labelNames) {
        Set<BoardMemberSpecialtyType> specialties = EnumSet.noneOf(BoardMemberSpecialtyType.class);
        // Look at every label of the ticket.
        for (String name : labelNames) {
            BoardMemberSpecialtyType specialty = PullRequestShareConstant.AGENT_REVIEW_SPECIALTIES_BY_LABEL
                    .get(name.strip().toLowerCase(Locale.ROOT));
            // Note the kind of work a label names; any other label, such as "bug", says nothing about it.
            if (specialty != null) {
                specialties.add(specialty);
            }
        }
        return specialties;
    }

    /**
     * The review specialties of the files a plan expected to change; see the class comment for the rule of each
     * path. Empty only when there is no path.
     */
    private static Set<BoardMemberSpecialtyType> selectSpecialtiesForTheFiles(List<String> fileScope) {
        Set<BoardMemberSpecialtyType> specialties = EnumSet.noneOf(BoardMemberSpecialtyType.class);
        // Look at every path of the plan.
        for (String path : fileScope) {
            // A blank path names no file, so it counts for nothing.
            if (!path.isBlank()) {
                specialties.add(selectSpecialtyForThePath(path.strip()));
            }
        }
        return specialties;
    }

    /**
     * The specialty of one path. Infrastructure is checked first, so a Dockerfile in a client app is still
     * infrastructure work.
     */
    private static BoardMemberSpecialtyType selectSpecialtyForThePath(String path) {
        // A negative limit keeps trailing empty segments, so even a path of "/" has a last segment.
        List<String> segments = List.of(path.split(PullRequestShareConstant.PATH_SEPARATOR, -1));
        String name = segments.getLast();
        // Pipelines, cluster manifests, infrastructure code and container builds are infrastructure work.
        if (isMarkedByASegment(segments, PullRequestShareConstant.INFRA_PATH_SEGMENTS)
                || name.endsWith(PullRequestShareConstant.INFRA_FILE_SUFFIX)
                || name.equals(PullRequestShareConstant.INFRA_FILE_NAME)) {
            return BoardMemberSpecialtyType.DEVOPS_ENGINEER;
        }
        // Web and mobile apps are client-side work.
        if (isMarkedByASegment(segments, PullRequestShareConstant.FRONTEND_PATH_SEGMENTS)) {
            return BoardMemberSpecialtyType.FRONTEND_DEVELOPER;
        }
        return BoardMemberSpecialtyType.BACKEND_DEVELOPER;
    }

    /**
     * Whether a segment of the path is one of the segments that mark a kind of work.
     */
    private static boolean isMarkedByASegment(List<String> segments, Set<String> markingSegments) {
        // Look at every segment of the path.
        for (String segment : segments) {
            // A marking segment anywhere in the path decides the kind of work.
            if (markingSegments.contains(segment)) {
                return true;
            }
        }
        return false;
    }

    /**
     * The members of the specialties who may review, in the fixed order of the review specialties and each
     * specialty's own order.
     */
    private static Set<UUID> selectEligibleMembersInTheSpecialties(Collection<BoardMemberSpecialtyType> specialties,
                                                                   Map<BoardMemberSpecialtyType, List<UUID>> membersBySpecialty,
                                                                   Set<UUID> eligibleUsers) {
        List<UUID> specialists = new ArrayList<>();
        // Walk the review specialties in their fixed order, so the same board always gives the same order.
        for (BoardMemberSpecialtyType specialty : PullRequestShareConstant.AGENT_REVIEW_SPECIALTIES) {
            // Add the members of a specialty the work calls for; the other specialties stay out.
            if (specialties.contains(specialty)) {
                specialists.addAll(membersBySpecialty.getOrDefault(specialty, List.of()));
            }
        }
        return selectEligibleUsers(specialists, eligibleUsers);
    }

    /**
     * The users who may review the share, each once, in the order given.
     */
    private static Set<UUID> selectEligibleUsers(List<UUID> users, Set<UUID> eligibleUsers) {
        Set<UUID> usersWhoMayReview = new LinkedHashSet<>();
        // Look at every user in order.
        for (UUID user : users) {
            // Take a user who may review the share; one who may not would refuse the whole share.
            if (eligibleUsers.contains(user)) {
                usersWhoMayReview.add(user);
            }
        }
        return usersWhoMayReview;
    }

    /**
     * The first reviewers, in order, up to the share's reviewer limit.
     */
    private static List<UUID> selectFirstReviewersUpToTheLimit(Set<UUID> chosenReviewers) {
        List<UUID> firstReviewers = new ArrayList<>();
        // Take the reviewers in order of preference and stop at the limit.
        for (UUID reviewer : chosenReviewers) {
            // The share is full at the limit, so the later reviewers are left out.
            if (firstReviewers.size() == PullRequestShareConstant.MAX_REVIEWERS) {
                break;
            }
            firstReviewers.add(reviewer);
        }
        return firstReviewers;
    }
}
