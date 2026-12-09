package com.korur.oba.shrine.organization.mapper;

// 1. Framework-level

// 2. Third-party
import org.mapstruct.InjectionStrategy;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import org.mapstruct.MappingTarget;

// 3. Java SDK
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;

// 4. Internal
import com.korur.oba.shrine.organization.dto.request.OrganizationMemberUpdateRequest;
import com.korur.oba.shrine.organization.dto.response.OrganizationMemberResponse;
import com.korur.oba.shrine.organization.entity.OrganizationMember;
import com.korur.oba.shrine.organization.enums.OrganizationMemberPosition;

/**
 * Maps organization membership entities to response DTOs.
 */
@Mapper(componentModel = "spring", injectionStrategy = InjectionStrategy.CONSTRUCTOR)
public interface OrganizationMemberMapper {

    /**
     * Maps a membership entity into a response DTO. The agent fields stay null for a person, whose
     * agent detail is null.
     */
    @Mapping(source = "user.id", target = "userId")
    @Mapping(source = "user.email", target = "email")
    @Mapping(source = "user.profile.firstName", target = "firstName")
    @Mapping(source = "user.profile.lastName", target = "lastName")
    @Mapping(source = "user.kind", target = "kind")
    @Mapping(source = "user.agentDetail.role", target = "agentRole")
    @Mapping(source = "user.agentDetail.flow", target = "agentFlow")
    @Mapping(source = "user.agentDetail.provider", target = "agentProvider")
    OrganizationMemberResponse toResponse(OrganizationMember member);

    /**
     * Applies an update request to a membership as a full update. The positions replace the stored set in place, so
     * the managed collection stays the one Hibernate tracks; an empty list clears them, and validation never lets a
     * null list through. The organization, the person, the role, the status and the GitHub login are not part of
     * the request: the role and the GitHub login keep their own endpoints, and the status its own lifecycle.
     */
    @Mapping(target = "id", ignore = true)
    @Mapping(target = "createdAt", ignore = true)
    @Mapping(target = "updatedAt", ignore = true)
    @Mapping(target = "deleted", ignore = true)
    @Mapping(target = "organization", ignore = true)
    @Mapping(target = "user", ignore = true)
    @Mapping(target = "role", ignore = true)
    @Mapping(target = "status", ignore = true)
    @Mapping(target = "githubLogin", ignore = true)
    void updateEntity(@MappingTarget OrganizationMember member, OrganizationMemberUpdateRequest request);

    /**
     * Lists the positions a member holds in the order the position list declares them, so every response shows
     * them the same way whatever order they were stored or set in.
     *
     * @param positions the positions the member holds, may be null
     * @return the positions in declaration order; empty when there are none
     */
    default List<OrganizationMemberPosition> toPositionsInOrder(Set<OrganizationMemberPosition> positions) {
        EnumSet<OrganizationMemberPosition> ordered = EnumSet.noneOf(OrganizationMemberPosition.class);
        // A member without positions lists none.
        if (positions != null) {
            ordered.addAll(positions);
        }
        return new ArrayList<>(ordered);
    }
}
