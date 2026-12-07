package com.korur.oba.connect.github.dto.api;

// 1. Framework-level

// 2. Third-party
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;

// 3. Java SDK

// 4. Internal

/**
 * Purpose:
 * Holds the owner of a repository as GitHub returns it.
 *
 * Bigger picture:
 * Read as GitHub sends it; the GitHub client leaves out a repository whose owner has no login, so an
 * organization find always has a name.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-06
 * @updated 2026-12-07
 * @param id    GitHub's numeric account ID, stable across renames
 * @param login the account's login
 * @param type  "User" or "Organization"
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record GithubApiRepositoryOwner(

        // GitHub's numeric account ID, stable across renames.
        @JsonProperty("id") long id,

        // The account's login.
        @JsonProperty("login") String login,

        // The account type, "User" or "Organization".
        @JsonProperty("type") String type
) {
}
