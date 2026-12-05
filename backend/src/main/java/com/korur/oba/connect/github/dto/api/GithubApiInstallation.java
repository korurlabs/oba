package com.korur.oba.connect.github.dto.api;

// 1. Framework-level

// 2. Third-party
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;

// 3. Java SDK

// 4. Internal

/**
 * The App installation a webhook delivery reports on.
 *
 * @param id the installation id
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record GithubApiInstallation(
        @JsonProperty("id") long id
) {
}
