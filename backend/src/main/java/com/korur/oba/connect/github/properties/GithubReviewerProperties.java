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
 *
 * The token is this class's only setting, which is why {@link #isTokenSet} is its only method besides the Lombok
 * getter and setter.
 */
@Getter
@Setter
public class GithubReviewerProperties {

    // The reviewer account's classic personal access token. Never logged; class has no toString on purpose.
    private String token;

    /**
     * Tells whether the reviewer account's token is set: the classic personal access token of the GitHub user that
     * posts agent reviews, with scope public_repo. While it is blank (empty or only spaces), every agent review is
     * refused with GHB_INT_001
     * ({@link com.korur.oba.connect.github.exception.ExceptionDomainGithubError#INT_GITHUB_NOT_CONFIGURED}), so the
     * feature stays off until the token is set.
     *
     * @return true when the token holds text and the reviewer account can post reviews
     */
    public boolean isTokenSet() {
        return StringUtils.hasText(token);
    }
}
