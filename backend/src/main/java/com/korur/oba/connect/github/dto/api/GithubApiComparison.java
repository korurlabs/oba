package com.korur.oba.connect.github.dto.api;

// 1. Framework-level

// 2. Third-party
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;

// 3. Java SDK
import java.util.List;

// 4. Internal

/**
 * Two commits compared, as GET /repos/{owner}/{repo}/compare/{base}...{head} returns them.
 *
 * @param status how the head relates to the base: "ahead", "behind", "diverged" or "identical"
 * @param files  the files the head changes since the merge base of the two, at most 300
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record GithubApiComparison(
        @JsonProperty("status") String status,
        @JsonProperty("files") List<GithubApiPullRequestFile> files
) {
}
