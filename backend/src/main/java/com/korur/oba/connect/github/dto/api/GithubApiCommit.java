package com.korur.oba.connect.github.dto.api;

// 1. Framework-level

// 2. Third-party
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;

// 3. Java SDK

// 4. Internal

/**
 * A commit of a pull request, as GET /repos/{owner}/{repo}/pulls/{number}/commits returns it.
 *
 * @param sha    the commit id
 * @param commit the git part, with the message
 * @param author the GitHub account of the commit's author, null when its email belongs to no account
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record GithubApiCommit(
        @JsonProperty("sha") String sha,
        @JsonProperty("commit") GithubApiCommitDetail commit,
        @JsonProperty("author") GithubApiUser author
) {
}
