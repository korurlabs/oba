package com.korur.oba.connect.github.dto.api;

// 1. Framework-level

// 2. Third-party
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;

// 3. Java SDK

// 4. Internal

/**
 * The owner of a repository as GitHub returns it.
 *
 * @param id    GitHub's numeric account ID, stable across renames
 * @param login the account's login
 * @param type  "User" or "Organization"
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record GithubApiRepositoryOwner(
        @JsonProperty("id") long id,
        @JsonProperty("login") String login,
        @JsonProperty("type") String type
) {
}
