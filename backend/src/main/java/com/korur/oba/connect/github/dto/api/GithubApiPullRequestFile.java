package com.korur.oba.connect.github.dto.api;

// 1. Framework-level

// 2. Third-party
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;

// 3. Java SDK

// 4. Internal

/**
 * A file a pull request changes, as GET /repos/{owner}/{repo}/pulls/{number}/files returns it.
 *
 * @param filename         the path of the file after the change
 * @param previousFilename the path before a rename, null otherwise
 * @param status           for example "added", "modified", "removed" or "renamed"
 * @param contentsUrl      the API link to the file's contents, whose ref names the commit GitHub read
 *                         the entry from: the head for a file the pull request adds or changes, the base
 *                         for a file it removes; null when GitHub leaves it out
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record GithubApiPullRequestFile(
        @JsonProperty("filename") String filename,
        @JsonProperty("previous_filename") String previousFilename,
        @JsonProperty("status") String status,
        @JsonProperty("contents_url") String contentsUrl
) {
}
