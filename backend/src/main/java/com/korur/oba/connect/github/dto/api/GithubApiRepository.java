package com.korur.oba.connect.github.dto.api;

// 1. Framework-level

// 2. Third-party
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;

// 3. Java SDK
import java.util.List;

// 4. Internal

/**
 * One repository as GitHub returns it in the installation's repository list, as the repository of a
 * pull request's branch, and as the repository and head repository of a delivery or a workflow run.
 *
 * @param id                GitHub's numeric repository ID, stable across renames
 * @param fullName          "owner/name"
 * @param privateRepository whether the repository is private
 * @param archived          whether the repository is archived, null when GitHub sends no flag
 * @param topics            the repository's topics, null when GitHub sends none
 * @param owner             the account that owns the repository, null when GitHub sends none
 * @param defaultBranch     the repository's default branch, such as "main"; GitHub's pull request webhook
 *                          schema requires it on the base repository of a pull request, and the pull request
 *                          read returns it there too
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record GithubApiRepository(
        @JsonProperty("id") long id,
        @JsonProperty("full_name") String fullName,
        @JsonProperty("private") boolean privateRepository,
        @JsonProperty("archived") Boolean archived,
        @JsonProperty("topics") List<String> topics,
        @JsonProperty("owner") GithubApiRepositoryOwner owner,
        @JsonProperty("default_branch") String defaultBranch
) {
}
