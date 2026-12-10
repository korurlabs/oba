package com.korur.oba.connect.github.constant.config;

/**
 * Log messages of the GitHub integration's configuration.
 * Kept final with a private constructor to prevent instantiation or extension.
 */
public final class GithubConfigLogConstant {

    private GithubConfigLogConstant() {
        throw new UnsupportedOperationException("Constant class should not be instantiated");
    }

    public static final String INTEGRATION_ENABLED = "GitHub integration enabled for organization {}";
    public static final String INTEGRATION_DISABLED =
            "GitHub integration disabled: one of the oba.integrations.github keys is blank";

    public static final String APPROVALS_APP_ENABLED = "GitHub approvals App enabled: pull request approvals can post "
            + "their check";
    public static final String APPROVALS_APP_DISABLED =
            "GitHub approvals App disabled: one of the oba.integrations.github-approvals keys is blank, so every "
                    + "pull request approval is refused and no head of an agent's pull request moves, because its "
                    + "files cannot be read";

    public static final String REVIEWER_ENABLED = "GitHub reviewer account enabled: the reviewer agent can post "
            + "pull request reviews";
    public static final String REVIEWER_DISABLED =
            "GitHub reviewer account disabled: the oba.integrations.github-reviewer.token key is blank, so every "
                    + "agent review is refused";
}
