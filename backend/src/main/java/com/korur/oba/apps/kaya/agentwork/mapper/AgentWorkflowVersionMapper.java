package com.korur.oba.apps.kaya.agentwork.mapper;

// 1. Framework-level

// 2. Third-party
import org.mapstruct.InjectionStrategy;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

// 3. Java SDK
import java.time.Instant;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kaya.agentwork.dto.request.AgentWorkflowPublishRequest;
import com.korur.oba.apps.kaya.agentwork.dto.response.AgentWorkflowVersionResponse;
import com.korur.oba.apps.kaya.agentwork.entity.AgentWorkflowVersion;
import com.korur.oba.shrine.identity.entity.User;

/**
 * MapStruct mapper for agent workflow versions. The version number, the SHA-256 and the publisher are set by
 * the service, which holds the publish lock and the publishing user.
 */
@Mapper(componentModel = "spring", injectionStrategy = InjectionStrategy.CONSTRUCTOR)
public interface AgentWorkflowVersionMapper {

    // -------------Entities-----------//

    /**
     * Maps a publish request to the new active version of its workflow.
     *
     * @param request           the workflow name, text and source commit
     * @param organizationId    the organization the version belongs to
     * @param versionNumber     the number after the workflow's highest one
     * @param contentSha256     the SHA-256 of the text
     * @param publishedByUserId the publishing person
     * @param publishedAt       the time of the publish
     */
    @Mapping(target = "id", ignore = true)
    @Mapping(target = "createdAt", ignore = true)
    @Mapping(target = "updatedAt", ignore = true)
    @Mapping(target = "organizationId", source = "organizationId")
    @Mapping(target = "name", source = "request.name")
    @Mapping(target = "versionNumber", source = "versionNumber")
    @Mapping(target = "content", source = "request.content")
    @Mapping(target = "contentSha256", source = "contentSha256")
    @Mapping(target = "sourceCommit", source = "request.sourceCommit")
    @Mapping(target = "publishedByUserId", source = "publishedByUserId")
    @Mapping(target = "publishedAt", source = "publishedAt")
    @Mapping(target = "active", constant = "true")
    AgentWorkflowVersion toEntity(AgentWorkflowPublishRequest request, UUID organizationId, Integer versionNumber,
                                  String contentSha256, UUID publishedByUserId, Instant publishedAt);

    // -------------Responses-----------//

    /**
     * Maps a version with its publisher.
     *
     * @param version   the version
     * @param publisher the user who published it, null when that user cannot be read
     */
    @Mapping(target = "id", source = "version.id")
    @Mapping(target = "name", source = "version.name")
    @Mapping(target = "versionNumber", source = "version.versionNumber")
    @Mapping(target = "sha256", source = "version.contentSha256")
    @Mapping(target = "sourceCommit", source = "version.sourceCommit")
    @Mapping(target = "active", source = "version.active")
    @Mapping(target = "publishedAt", source = "version.publishedAt")
    @Mapping(target = "publishedById", source = "version.publishedByUserId")
    @Mapping(target = "publishedByFirstName", source = "publisher.profile.firstName")
    @Mapping(target = "publishedByLastName", source = "publisher.profile.lastName")
    AgentWorkflowVersionResponse toResponse(AgentWorkflowVersion version, User publisher);
}
