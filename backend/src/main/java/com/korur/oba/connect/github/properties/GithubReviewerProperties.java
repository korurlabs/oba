package com.korur.oba.connect.github.properties;

// 1. Framework-level
import org.springframework.util.StringUtils;

// 2. Third-party
import lombok.Getter;
import lombok.Setter;

// 3. Java SDK

// 4. Internal

/**
 * Configuration of the reviewer account, bound from the prefix "oba.integrations.github-reviewer" and used by
 * {@link com.korur.oba.connect.github.client.GithubReviewerClient}.
 *
 * The reviewer account is a GitHub user with write access to the repositories agents review, because GitHub
 * counts an approval toward the merge rule only from such a user. Its token is a classic personal access token
 * with scope public_repo: a fine-grained token cannot write to a repository where its user is an outside
 * collaborator. The token defaults to empty, and while it is blank every agent review is refused.
 */
@Getter
@Setter
public class GithubReviewerProperties {

    // The reviewer account's classic personal access token. Never logged; class has no toString on purpose.
    private String token;

    /**
     * Tells whether the token is set.
     *
     * @return true when the reviewer account can post reviews
     */
    public boolean isConfigured() {
        return StringUtils.hasText(token);
    }
}
