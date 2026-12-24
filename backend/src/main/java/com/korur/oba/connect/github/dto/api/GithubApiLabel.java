package com.korur.oba.connect.github.dto.api;

// 1. Framework-level

// 2. Third-party
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;

// 3. Java SDK

// 4. Internal

/**
 * A label on a pull request, as the labels list of GET /repos/{owner}/{repo}/pulls/{number} returns it.
 *
 * @param name the label's name, for example "size/override"
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record GithubApiLabel(
        @JsonProperty("name") String name
) {
}
