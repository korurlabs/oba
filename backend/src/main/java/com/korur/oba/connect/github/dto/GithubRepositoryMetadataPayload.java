package com.korur.oba.connect.github.dto;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.List;

// 4. Internal

/**
 * Purpose:
 * Describes a repository of the installation with the metadata an inventory needs.
 *
 * Bigger picture:
 * Built by the GitHub client from repositories with an owner only; the GitHub discovery collector turns
 * each one into a repository find and its owner into an organization find.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-06
 * @updated 2026-12-07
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

        // GitHub's numeric repository ID, stable across renames.
        long githubRepositoryId,

        // The full name, as "owner/name".
        String fullName,

        // Whether the repository is private.
        boolean privateRepository,

        // Whether the repository is archived.
        boolean archived,

        // The repository's topics, empty when it has none.
        List<String> topics,

        // GitHub's numeric ID of the owner.
        long ownerId,

        // The owner's login.
        String ownerLogin,

        // The account type, "User" or "Organization".
        String ownerType
) {
}
