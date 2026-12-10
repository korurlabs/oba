package com.korur.oba.connect.github.dto.api;

// 1. Framework-level

// 2. Third-party
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;

// 3. Java SDK

// 4. Internal

/**
 * One error of {@link com.korur.oba.connect.github.dto.api.GithubApiGraphqlAnswer}, kept for the log so a refusal
 * can be explained.
 *
 * @param type    GitHub's kind of error, such as "UNPROCESSABLE" or "NOT_FOUND"; null when it named none
 * @param message GitHub's explanation
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record GithubApiGraphqlError(
        @JsonProperty("type") String type,
        @JsonProperty("message") String message
) {
}
