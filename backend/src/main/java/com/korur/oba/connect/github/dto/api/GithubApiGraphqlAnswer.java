package com.korur.oba.connect.github.dto.api;

// 1. Framework-level

// 2. Third-party
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;

// 3. Java SDK
import java.util.List;

// 4. Internal

/**
 * GitHub's answer to a GraphQL request, read only for its errors. GitHub answers a mutation it refused with
 * status 200 and an errors list, so the list, not the status, tells whether the mutation took effect.
 *
 * @param errors what GitHub refused, null or empty when the mutation took effect
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record GithubApiGraphqlAnswer(
        @JsonProperty("errors") List<GithubApiGraphqlError> errors
) {
}
