package com.korur.oba.connect.github.dto.api;

// 1. Framework-level

// 2. Third-party
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;

// 3. Java SDK

// 4. Internal

/**
 * The git part of a commit of a pull request.
 *
 * @param message the commit message
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record GithubApiCommitDetail(
        @JsonProperty("message") String message
) {
}
