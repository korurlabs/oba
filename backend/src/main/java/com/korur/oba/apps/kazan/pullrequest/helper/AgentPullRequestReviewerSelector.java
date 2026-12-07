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
     * @param ticketReviewerIds  the ticket's reviewers, in the order they were added
     * @param labelNames         the names of the ticket's labels
     * @param fileScope          the paths the approved plan expected to change
     * @param membersBySpecialty the board's members of each of the three review specialties, in the order they
     *                           joined; a specialty without members may be absent
     * @param eligibleIds        the users who may review the share, from
     *                           {@link com.korur.oba.apps.kazan.pullrequest.validator.PullRequestShareValidator#findEligibleReviewerIds}
     * @return the reviewer IDs, each once, at most the share's reviewer limit; empty when nobody fits
     */
    public List<UUID> select(List<UUID> ticketReviewerIds, Collection<String> labelNames, List<String> fileScope,
                             Map<BoardMemberSpecialtyType, List<UUID>> membersBySpecialty, Set<UUID> eligibleIds) {
        Set<UUID> chosen = eligible(ticketReviewerIds, eligibleIds);
        if (chosen.isEmpty()) {
            Set<BoardMemberSpecialtyType> specialties = specialtiesOfLabels(labelNames);
            if (specialties.isEmpty()) {
                specialties = specialtiesOfFiles(fileScope);
            }
            chosen = membersOf(specialties, membersBySpecialty, eligibleIds);
        }
        if (chosen.isEmpty()) {
            chosen = membersOf(PullRequestShareConstant.AGENT_REVIEW_SPECIALTIES, membersBySpecialty, eligibleIds);
        }
        return chosen.stream().limit(PullRequestShareConstant.MAX_REVIEWERS).toList();
    }

    /**
     * The review specialties the labels name, matched on the whole name in any case.
     *
     * @param labelNames the names of the ticket's labels
     * @return the specialties; empty when no label names a kind of work
     */
    public Set<BoardMemberSpecialtyType> specialtiesOfLabels(Collection<String> labelNames) {
        Set<BoardMemberSpecialtyType> specialties = EnumSet.noneOf(BoardMemberSpecialtyType.class);
        for (String name : labelNames) {
            BoardMemberSpecialtyType specialty = PullRequestShareConstant.AGENT_REVIEW_SPECIALTIES_BY_LABEL
                    .get(name.strip().toLowerCase(Locale.ROOT));
            if (specialty != null) {
                specialties.add(specialty);
            }
        }
        return specialties;
    }

    /**
     * The review specialties of the files a plan expected to change; see the class comment for the rule of
     * each path. A blank path counts for nothing.
     *
     * @param fileScope the paths, files or directories
     * @return the specialties; empty only when there is no path
     */
    public Set<BoardMemberSpecialtyType> specialtiesOfFiles(List<String> fileScope) {
        Set<BoardMemberSpecialtyType> specialties = EnumSet.noneOf(BoardMemberSpecialtyType.class);
        for (String path : fileScope) {
            if (!path.isBlank()) {
                specialties.add(specialtyOfPath(path.strip()));
            }
        }
        return specialties;
    }

    /**
     * The specialty of one path. Infrastructure is checked first, so a Dockerfile in a client app is still
     * infrastructure work.
     */
    private static BoardMemberSpecialtyType specialtyOfPath(String path) {
        // A negative limit keeps trailing empty segments, so even a path of "/" has a last segment.
        List<String> segments = List.of(path.split(PullRequestShareConstant.PATH_SEPARATOR, -1));
        String name = segments.getLast();
        if (segments.stream().anyMatch(PullRequestShareConstant.INFRA_PATH_SEGMENTS::contains)
                || name.endsWith(PullRequestShareConstant.INFRA_FILE_SUFFIX)
                || name.equals(PullRequestShareConstant.INFRA_FILE_NAME)) {
            return BoardMemberSpecialtyType.DEVOPS_ENGINEER;
        }
        if (segments.stream().anyMatch(PullRequestShareConstant.FRONTEND_PATH_SEGMENTS::contains)) {
            return BoardMemberSpecialtyType.FRONTEND_DEVELOPER;
        }
        return BoardMemberSpecialtyType.BACKEND_DEVELOPER;
    }

    /**
     * The eligible members of the specialties, in the fixed order of the review specialties and each
     * specialty's own order.
     */
    private static Set<UUID> membersOf(Collection<BoardMemberSpecialtyType> specialties,
                                       Map<BoardMemberSpecialtyType, List<UUID>> membersBySpecialty,
                                       Set<UUID> eligibleIds) {
        List<UUID> members = new ArrayList<>();
        for (BoardMemberSpecialtyType specialty : PullRequestShareConstant.AGENT_REVIEW_SPECIALTIES) {
            if (specialties.contains(specialty)) {
                members.addAll(membersBySpecialty.getOrDefault(specialty, List.of()));
            }
        }
        return eligible(members, eligibleIds);
    }

    private static Set<UUID> eligible(List<UUID> userIds, Set<UUID> eligibleIds) {
        Set<UUID> kept = new LinkedHashSet<>();
        for (UUID userId : userIds) {
            if (eligibleIds.contains(userId)) {
                kept.add(userId);
            }
        }
        return kept;
    }
}
