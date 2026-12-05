package com.korur.oba.connect.github.dto;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.List;

// 4. Internal

/**
 * A repository of the installation with the metadata an inventory needs.
 *
 * @param githubRepositoryId GitHub's numeric repository ID, stable across renames
 * @param fullName           "owner/name"
 * @param privateRepository  whether the repository is private
 * @param archived           whether the repository is archived
 * @param topics             the repository's topics, empty when it has none
 * @param ownerId            GitHub's numeric ID of the owner
 * @param ownerLogin         the owner's login
 * @param ownerType          "User" or "Organization"
 */
public record GithubRepositoryMetadataPayload(
        long githubRepositoryId,
        String fullName,
        boolean privateRepository,
        boolean archived,
        List<String> topics,
        long ownerId,
        String ownerLogin,
        String ownerType
) {
}
