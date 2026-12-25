package com.korur.oba.shrine.organization.service.impl;

// 1. Framework-level
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

// 4. Internal
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.identity.enums.UserKind;
import com.korur.oba.shrine.organization.dto.projection.OrganizationMemberKindSummaryProjection;
import com.korur.oba.shrine.organization.dto.projection.OrganizationMemberPositionProjection;
import com.korur.oba.shrine.organization.dto.projection.OrganizationMemberStatusProjection;
import com.korur.oba.shrine.organization.dto.projection.OrganizationMemberSummaryProjection;
import com.korur.oba.shrine.organization.dto.response.OrganizationMemberResponse;
import com.korur.oba.shrine.organization.entity.OrganizationMember;
import com.korur.oba.shrine.organization.enums.OrganizationMemberPosition;
import com.korur.oba.shrine.organization.enums.OrganizationMemberRole;
import com.korur.oba.shrine.organization.enums.OrganizationMemberStatus;
import com.korur.oba.shrine.organization.enums.OrganizationStatus;
import com.korur.oba.shrine.organization.mapper.OrganizationMemberMapper;
import com.korur.oba.shrine.organization.repository.OrganizationMemberRepository;
import com.korur.oba.shrine.organization.service.OrganizationMemberQueryService;
import com.korur.oba.shrine.organization.validator.OrganizationValidator;

/**
 * Implements read operations for organization membership.
 *
 * All methods run within a read-only transaction for optimal database
 * performance.
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class OrganizationMemberQueryServiceImpl implements OrganizationMemberQueryService {

    // Members by membership id, so the list keeps the same order on every call.
    private static final Comparator<OrganizationMember> MEMBER_ID_ORDER =
            Comparator.comparing(OrganizationMember::getId);

    private final OrganizationMemberRepository organizationMemberRepository;
    private final OrganizationMemberMapper organizationMemberMapper;
    private final OrganizationValidator organizationValidator;

    @Override
    public List<OrganizationMemberResponse> listOrganizationMembers(User user, UUID organizationId) {
        // Agents are listed through the agents of the organization, so the people list leaves them out.
        List<OrganizationMember> people = new ArrayList<>();
        for (OrganizationMember member : organizationMemberRepository.findByOrganization_Id(organizationId)) {
            if (member.getUser().getKind() == UserKind.AGENT) {
                continue;
            }
            people.add(member);
        }
        people.sort(MEMBER_ID_ORDER);

        List<OrganizationMemberResponse> responses = new ArrayList<>();
        for (OrganizationMember member : people) {
            responses.add(organizationMemberMapper.toResponse(member));
        }
        return responses;
    }

    @Override
    public Optional<OrganizationMember> findMember(UUID organizationId, UUID userId) {
        return organizationMemberRepository.findByOrganization_IdAndUser_Id(organizationId, userId);
    }

    @Override
    public Optional<OrganizationMember> findMemberByGithubLogin(UUID organizationId, String githubLogin) {
        return organizationMemberRepository.findByOrganizationIdAndGithubLogin(organizationId, githubLogin);
    }

    @Override
    public Set<UUID> getColleagueUserIds(UUID userId) {
        Set<UUID> colleagueIds = new HashSet<>();
        colleagueIds.add(userId);

        // A disabled membership or a disabled organization grants no access, so neither
        // makes anyone a colleague.
        List<OrganizationMember> memberships = organizationMemberRepository
                .findByUser_IdAndStatus(userId, OrganizationMemberStatus.ACTIVE);
        for (OrganizationMember membership : memberships) {
            if (membership.getOrganization().getStatus() != OrganizationStatus.ACTIVE) {
                continue;
            }
            List<OrganizationMember> organizationMembers = organizationMemberRepository
                    .findByOrganization_IdAndStatus(membership.getOrganization().getId(),
                            OrganizationMemberStatus.ACTIVE);
            for (OrganizationMember organizationMember : organizationMembers) {
                colleagueIds.add(organizationMember.getUser().getId());
            }
        }
        return colleagueIds;
    }

    @Override
    public Map<UUID, List<OrganizationMemberPosition>> findPositionsByUserIds(UUID organizationId,
                                                                            Collection<UUID> userIds) {
        // Each user appears once, so the IN list stays as short as the distinct users.
        Set<UUID> distinctUserIds = new HashSet<>(userIds);
        // Read every position of these users in one statement, or none when there are no users.
        List<OrganizationMemberPositionProjection> rows = findPositionRows(organizationId, distinctUserIds);
        // List each user's positions in the order the position list declares them.
        return buildPositionsInOrder(rows);
    }

    @Override
    public Map<UUID, OrganizationMemberStatus> findStatusesByUserIds(UUID organizationId, Collection<UUID> userIds) {
        // Read the membership status of every given user in one statement and note it per user.
        return findStatusPerUser(organizationId, new HashSet<>(userIds));
    }

    /** The membership status of each user in one statement; no users means no query, since nobody can match. */
    private Map<UUID, OrganizationMemberStatus> findStatusPerUser(UUID organizationId, Set<UUID> userIds) {
        Map<UUID, OrganizationMemberStatus> statusPerUser = new HashMap<>();
        // An empty IN list would be invalid SQL and could match nobody anyway.
        if (userIds.isEmpty()) {
            return statusPerUser;
        }
        // Note the status of every live membership; a removed member stays out.
        for (OrganizationMemberStatusProjection row : organizationMemberRepository.findStatusesByUserIds(organizationId, userIds)) {
            statusPerUser.put(row.getUserId(), row.getStatus());
        }
        return statusPerUser;
    }

    /**
     * Reads the position rows of the given users in one statement. No users means no positions, so no query runs.
     */
    private List<OrganizationMemberPositionProjection> findPositionRows(UUID organizationId, Set<UUID> userIds) {
        // An empty IN list would be invalid SQL and could match nobody anyway.
        if (userIds.isEmpty()) {
            return new ArrayList<>();
        }
        return organizationMemberRepository.findPositionsByUserIds(organizationId, userIds);
    }

    /**
     * Groups position rows per user, each user's positions in the order the position list declares them, so every
     * response shows them the same way whatever order the database returned them in.
     */
    private static Map<UUID, List<OrganizationMemberPosition>> buildPositionsInOrder(
            List<OrganizationMemberPositionProjection> rows) {
        Map<UUID, EnumSet<OrganizationMemberPosition>> positionsPerUser = new HashMap<>();
        // Collect the positions of each user in a set that keeps the declaration order.
        for (OrganizationMemberPositionProjection row : rows) {
            EnumSet<OrganizationMemberPosition> userPositions = positionsPerUser.get(row.getUserId());
            if (userPositions == null) {
                userPositions = EnumSet.noneOf(OrganizationMemberPosition.class);
                positionsPerUser.put(row.getUserId(), userPositions);
            }
            userPositions.add(row.getPosition());
        }
        Map<UUID, List<OrganizationMemberPosition>> positions = new HashMap<>();
        // Hand each user's positions out as a list in that order.
        for (Map.Entry<UUID, EnumSet<OrganizationMemberPosition>> entry : positionsPerUser.entrySet()) {
            positions.put(entry.getKey(), new ArrayList<>(entry.getValue()));
        }
        return positions;
    }

    @Override
    public List<UUID> listActiveMemberUserIds(UUID organizationId) {
        return organizationMemberRepository.findUserIdsByStatus(organizationId, OrganizationMemberStatus.ACTIVE);
    }

    @Override
    public List<OrganizationMemberSummaryProjection> listActiveMemberSummaries(UUID organizationId,
                                                                               Instant joinedBefore) {
        return new ArrayList<>(organizationMemberRepository.findActiveMemberSummaries(organizationId, joinedBefore));
    }

    @Override
    public List<OrganizationMemberKindSummaryProjection> listActiveMemberKindSummaries(UUID organizationId,
                                                                                      Instant joinedBefore) {
        return organizationMemberRepository.findActiveMemberSummaries(organizationId, joinedBefore);
    }

    @Override
    public Optional<UUID> findPrimaryActiveOrganizationId(UUID userId) {
        return organizationMemberRepository.findPrimaryActiveOrganizationId(userId);
    }

    @Override
    public long countActiveMembers(UUID organizationId) {
        return organizationMemberRepository.countActiveMembers(organizationId);
    }

    @Override
    public Set<UUID> findActiveUserIdsByRoles(UUID organizationId, Set<OrganizationMemberRole> roles) {
        if (roles.isEmpty()) {
            return Set.of();
        }
        List<String> roleNames = roles.stream()
                .map(OrganizationMemberRole::name)
                .toList();
        return new HashSet<>(organizationMemberRepository.findActiveUserIdsByRoles(organizationId, roleNames));
    }

    @Override
    public Set<UUID> findActiveHumanUserIdsByRoles(UUID organizationId, Set<OrganizationMemberRole> roles) {
        if (roles.isEmpty()) {
            return Set.of();
        }
        List<String> roleNames = new ArrayList<>();
        for (OrganizationMemberRole role : roles) {
            roleNames.add(role.name());
        }
        return new HashSet<>(organizationMemberRepository.findActiveHumanUserIdsByRoles(organizationId, roleNames));
    }

    @Override
    public void ensureNotSoleOwnerOfAnyOrganization(UUID userId) {
        // Only an ACTIVE membership counts towards the active owners of an organization,
        // so a disabled membership cannot make its holder the sole owner.
        List<OrganizationMember> memberships = organizationMemberRepository
                .findByUser_IdAndStatus(userId, OrganizationMemberStatus.ACTIVE);
        for (OrganizationMember membership : memberships) {
            organizationValidator.ensureNotSoleOwner(membership.getOrganization().getId(), membership);
        }
    }
}
